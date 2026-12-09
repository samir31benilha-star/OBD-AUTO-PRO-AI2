package com.obdautopro.ai.utils

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.obdautopro.ai.domain.models.SensorReading
import com.obdautopro.ai.domain.models.SensorSample
import com.obdautopro.ai.domain.models.VehicleHealthReport
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportExporter {

    private val dateFormatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun buildHealthReportCsv(report: VehicleHealthReport): String {
        val sb = StringBuilder()
        sb.appendLine("Section,Key,Value,Extra")
        sb.appendLine("Report,Report ID,${csv(report.reportId)},${csv(report.healthStatus.label)}")
        sb.appendLine("Report,Generated At,${csv(dateFormatter.format(Date(report.generatedAtMs)))},${if (report.isDemo) "DEMO" else "REAL"}")
        sb.appendLine("Vehicle,VIN,${csv(report.vehicleProfile.vin.ifBlank { "Unavailable" })},")
        sb.appendLine("Vehicle,Manufacturer,${csv(report.vehicleProfile.manufacturer)},${csv(report.vehicleProfile.modelYear)}")
        sb.appendLine("Vehicle,Protocol,${csv(report.vehicleProfile.protocolName)},${csv(report.adapterInfo)}")
        val milVal = when {
            !report.hasCommunication || report.checkEngineStatus.lastScanMs == 0L -> "Unavailable"
            report.checkEngineStatus.milOn -> "ON"
            else -> "OFF"
        }
        val dtcsAvailable = report.hasCommunication && report.dtcScanSucceeded
        sb.appendLine("CheckEngine,MIL Status,$milVal,${csv(report.checkEngineStatus.emissionsReadyVerdict.ifBlank { "Unavailable" })}")
        sb.appendLine("FaultCounts,Stored,${if (dtcsAvailable) report.storedDtcs.size.toString() else "Unavailable"},")
        sb.appendLine("FaultCounts,Pending,${if (dtcsAvailable) report.pendingDtcs.size.toString() else "Unavailable"},")
        sb.appendLine("FaultCounts,Permanent,${if (dtcsAvailable) report.permanentDtcs.size.toString() else "Unavailable"},")
        sb.appendLine("Sensors,SupportedCount,${if (report.hasCommunication) report.totalSupportedSensors.toString() else "Unavailable"},")

        report.moduleResults.forEach { mod ->
            sb.appendLine("Module,${csv(mod.moduleType.displayName)},${csv(mod.status.label)},${csv("${mod.txAddress}/${mod.rxAddress} (${mod.protocol.displayName})")}")
        }

        (report.storedDtcs + report.pendingDtcs + report.permanentDtcs).forEach { dtc ->
            sb.appendLine("DTC,${csv(dtc.code)},${csv(dtc.statusType.label)},${csv("${dtc.ecuSource}: ${dtc.info.description}")}")
        }

        report.checkEngineStatus.monitors.forEach { monitor ->
            sb.appendLine("Readiness,${csv(monitor.name)},${csv(monitor.status.label)},${if (monitor.isContinuous) "Continuous" else "Non-Continuous"}")
        }

        report.sensorSnapshot.forEach { s ->
            val valText = s.value?.let { String.format(Locale.US, "%.2f", it) } ?: "--"
            sb.appendLine("Sensor,${csv("${s.pid.code} ${s.pid.name}")},${csv("$valText ${s.pid.unit}")},${csv(s.availability.label)}")
        }

        if (report.aiSummary.isNotBlank()) {
            sb.appendLine("AI_Summary,Diagnostic Summary,${csv(report.aiSummary)},")
        }
        return sb.toString()
    }

    fun buildLiveDataRecordingCsv(
        readings: List<SensorReading>,
        recordedSamples: Map<String, List<SensorSample>>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("Timestamp,PID,Sensor Name,Value,Unit,Availability,ECU Source,Data Source")
        readings.forEach { reading ->
            val samples = recordedSamples[reading.pid.code].orEmpty()
            if (samples.isEmpty()) {
                val valStr = reading.value?.let { String.format(Locale.US, "%.2f", it) } ?: ""
                sb.appendLine(
                    "${csv(dateFormatter.format(Date(reading.timestampMs)))},${csv(reading.pid.code)},${csv(reading.pid.name)},$valStr,${csv(reading.pid.unit)},${csv(reading.availability.label)},${csv(reading.ecuSource)},${csv(reading.dataSource.label)}"
                )
            } else {
                samples.forEach { sample ->
                    sb.appendLine(
                        "${csv(dateFormatter.format(Date(sample.timestampMs)))},${csv(reading.pid.code)},${csv(reading.pid.name)},${String.format(Locale.US, "%.2f", sample.value)},${csv(reading.pid.unit)},${csv(reading.availability.label)},${csv(reading.ecuSource)},${csv(reading.dataSource.label)}"
                    )
                }
            }
        }
        return sb.toString()
    }

    fun writeTextToUri(context: Context, uri: Uri, content: String): Result<Unit> {
        return runCatching {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                OutputStreamWriter(stream, Charsets.UTF_8).use { writer ->
                    writer.write(content)
                    writer.flush()
                }
            } ?: error("Unable to open destination file stream")
        }
    }

    fun writeHealthReportPdfToUri(context: Context, uri: Uri, report: VehicleHealthReport): Result<Unit> {
        return runCatching {
            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = document.startPage(pageInfo)
            var canvas = page.canvas
            var y = 44f

            val titlePaint = Paint().apply {
                color = Color.rgb(0, 140, 200)
                textSize = 18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val headingPaint = Paint().apply {
                color = Color.rgb(25, 35, 50)
                textSize = 13f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply {
                color = Color.rgb(40, 45, 55)
                textSize = 10f
            }

            fun newPageIfNeeded(requiredSpace: Float = 24f) {
                if (y + requiredSpace > pageHeight - 40f) {
                    document.finishPage(page)
                    pageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                    page = document.startPage(pageInfo)
                    canvas = page.canvas
                    y = 44f
                }
            }

            fun drawLineText(text: String, paint: Paint = bodyPaint, stepY: Float = 15f) {
                newPageIfNeeded(stepY)
                canvas.drawText(text.take(92), 36f, y, paint)
                y += stepY
            }

            drawLineText("OBD AUTO PRO AI — VEHICLE HEALTH REPORT", titlePaint, 24f)
            drawLineText("Report ID: ${report.reportId} | Date: ${dateFormatter.format(Date(report.generatedAtMs))}", bodyPaint, 16f)
            drawLineText("Overall Health: ${report.healthStatus.label}${if (report.isDemo) " [DEMO]" else ""}", headingPaint, 20f)

            drawLineText("VEHICLE IDENTIFICATION", headingPaint, 18f)
            drawLineText("VIN: ${report.vehicleProfile.vin.ifBlank { "Unavailable" }}", bodyPaint)
            drawLineText("Make/Year: ${report.vehicleProfile.manufacturer} (${report.vehicleProfile.modelYear})", bodyPaint)
            drawLineText("Adapter: ${report.adapterInfo} | Protocol: ${report.vehicleProfile.protocolName}", bodyPaint, 20f)

            drawLineText("DIAGNOSTIC SUMMARY", headingPaint, 18f)
            val milPdf = when {
                !report.hasCommunication || report.checkEngineStatus.lastScanMs == 0L -> "Unavailable"
                report.checkEngineStatus.milOn -> "ON"
                else -> "OFF"
            }
            val dtcsAvailablePdf = report.hasCommunication && report.dtcScanSucceeded
            val storedPdf = if (dtcsAvailablePdf) report.storedDtcs.size.toString() else "Unavailable"
            val pendingPdf = if (dtcsAvailablePdf) report.pendingDtcs.size.toString() else "Unavailable"
            val permPdf = if (dtcsAvailablePdf) report.permanentDtcs.size.toString() else "Unavailable"
            drawLineText("MIL: $milPdf | Stored: $storedPdf | Pending: $pendingPdf | Permanent: $permPdf", bodyPaint)
            drawLineText("Readiness: ${report.checkEngineStatus.emissionsReadyVerdict.ifBlank { "Unavailable" }}", bodyPaint)
            drawLineText("Modules: ${report.modulesScannedCount}/${report.totalModulesTarget} scanned | ${report.modulesUnsupportedCount} unsupported | ${report.modulesNoResponseCount} no response", bodyPaint, 20f)

            drawLineText("FAULT CODES", headingPaint, 18f)
            val allDtcs = report.storedDtcs + report.pendingDtcs + report.permanentDtcs
            if (!dtcsAvailablePdf) {
                drawLineText("Fault code data unavailable (ECU did not respond).", bodyPaint, 18f)
            } else if (allDtcs.isEmpty()) {
                drawLineText("No fault codes returned from scanned modules.", bodyPaint, 18f)
            } else {
                allDtcs.forEach { dtc ->
                    drawLineText("[${dtc.statusType.label}] ${dtc.code} (${dtc.ecuSource}): ${dtc.info.description}", bodyPaint, 14f)
                }
                y += 8f
            }

            drawLineText("ECU MODULE SCAN RESULTS", headingPaint, 18f)
            report.moduleResults.forEach { mod ->
                drawLineText("${mod.moduleType.displayName} [${mod.txAddress}->${mod.rxAddress}]: ${mod.status.label}", bodyPaint, 14f)
            }
            y += 8f

            val sensorHdr = if (report.hasCommunication) "${report.totalSupportedSensors} supported" else "Unavailable"
            drawLineText("LIVE SENSOR SNAPSHOT ($sensorHdr)", headingPaint, 18f)
            report.sensorSnapshot.take(28).forEach { s ->
                val v = s.value?.let { String.format(Locale.US, "%.2f %s", it, s.pid.unit) } ?: s.availability.label
                drawLineText("${s.pid.code} ${s.pid.name}: $v [${s.availability.label}]", bodyPaint, 13f)
            }

            if (report.aiSummary.isNotBlank()) {
                y += 8f
                drawLineText("AI DIAGNOSTIC SUMMARY", headingPaint, 18f)
                report.aiSummary.lines().forEach { line ->
                    line.chunked(88).forEach { chunk ->
                        drawLineText(chunk, bodyPaint, 13f)
                    }
                }
            }

            document.finishPage(page)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                document.writeTo(out)
            } ?: error("Unable to open PDF output stream")
            document.close()
        }
    }

    private fun csv(raw: String): String {
        val escaped = raw.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
