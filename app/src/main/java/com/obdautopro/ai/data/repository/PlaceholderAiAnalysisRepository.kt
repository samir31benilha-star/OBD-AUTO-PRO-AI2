package com.obdautopro.ai.data.repository

import com.obdautopro.ai.data.obd.ObdPidRegistry
import com.obdautopro.ai.domain.models.AiDiagnosticAnalysis
import com.obdautopro.ai.domain.models.AiLanguage
import com.obdautopro.ai.domain.models.EcuModuleStatus
import com.obdautopro.ai.domain.models.MonitorTestStatus
import com.obdautopro.ai.domain.models.SensorAvailability
import java.util.Locale

/**
 * Offline rule-assisted placeholder analyzer used while Firebase AI Logic is not provisioned.
 * Clearly distinguishes confirmed ECU telemetry from diagnostic hypotheses and never recommends blind parts replacement.
 */
class PlaceholderAiAnalysisRepository : AiAnalysisRepository {

    override suspend fun analyzeDiagnostics(input: DiagnosticAnalysisInput): AiDiagnosticAnalysis {
        val allDtcs = input.storedDtcs + input.pendingDtcs + input.permanentDtcs
        val codes = allDtcs.map { it.code }.toSet()
        val supportedReadings = input.liveReadings.filter { it.availability == SensorAvailability.SUPPORTED && it.value != null }
        val byCode = supportedReadings.associateBy { it.pid.code }

        // Detect live sensor abnormalities strictly from actual supported values
        val voltage = byCode[ObdPidRegistry.CONTROL_MODULE_VOLTAGE.code]?.value
        val coolant = byCode[ObdPidRegistry.COOLANT_TEMP.code]?.value
        val ltft1 = byCode[ObdPidRegistry.LTFT_B1.code]?.value
        val stft1 = byCode[ObdPidRegistry.STFT_B1.code]?.value

        val scannedModules = input.moduleResults.count { it.status == EcuModuleStatus.FOUND_AND_SCANNED }
        val failedMode06 = input.mode06Results.filter { it.status == MonitorTestStatus.FAIL }

        val abnormalities = buildList {
            if (voltage != null && voltage < 12.2) {
                add("Low ECU voltage measured: ${String.format(Locale.US, "%.2f", voltage)} V (normal running 13.5–14.8 V).")
            }
            if (coolant != null && coolant > 107.0) {
                add("Elevated coolant temperature: ${coolant.toInt()} °C.")
            } else if (coolant != null && coolant < 70.0 && (byCode[ObdPidRegistry.RUN_TIME.code]?.value ?: 0.0) > 480.0) {
                add("Coolant remains below 70 °C after 8+ minutes runtime (${coolant.toInt()} °C) — possible thermostat issue.")
            }
            if (ltft1 != null && kotlin.math.abs(ltft1) > 12.0) {
                val dir = if (ltft1 > 0) "lean correction" else "rich correction"
                add("Bank 1 Long-Term Fuel Trim is ${String.format(Locale.US, "%.1f", ltft1)}% ($dir).")
            }
            if (stft1 != null && kotlin.math.abs(stft1) > 15.0) {
                add("Bank 1 Short-Term Fuel Trim elevated at ${String.format(Locale.US, "%.1f", stft1)}%.")
            }
            failedMode06.forEach {
                add("Mode 06 monitor FAIL on ${it.testName} (${it.testId}): measured ${it.measuredValue} ${it.unit}.")
            }
        }

        val confirmedFindings = buildList {
            add("Vehicle: ${input.vehicleProfile.makeModelYear} (VIN: ${input.vehicleProfile.vin.ifBlank { "Unavailable" }})")
            add("MIL: ${if (input.checkEngineStatus.milOn) "ON" else "OFF"} | Stored: ${input.storedDtcs.size} | Pending: ${input.pendingDtcs.size} | Permanent: ${input.permanentDtcs.size}")
            add("ECU Coverage: $scannedModules of ${input.moduleResults.size.coerceAtLeast(1)} target modules scanned; ${supportedReadings.size} supported live sensors sampled.")
            if (input.freezeFrameData.available) {
                add("Freeze Frame captured for trigger DTC ${input.freezeFrameData.triggerDtc} (${input.freezeFrameData.entries.size} PIDs).")
            }
            if (input.isDemoMode) {
                add("Source Notice: Analysis was generated from Demo Simulation data, not a real vehicle.")
            }
        }

        val hasVoltageCluster = codes.any { it == "P0562" || it.startsWith("U01") } || (voltage != null && voltage < 12.0)
        val hasLeanMisfireCluster = codes.any { it in setOf("P0171", "P0174", "P0300", "P0301", "P0101") }
        val hasDpfCluster = codes.any { it in setOf("P2002", "P2463", "P2452") }
        val hasCatCluster = codes.any { it in setOf("P0420", "P0430") }

        return when (input.language) {
            AiLanguage.ARABIC -> buildArabicAnalysis(
                input, allDtcs.size, abnormalities, confirmedFindings,
                hasVoltageCluster, hasLeanMisfireCluster, hasDpfCluster, hasCatCluster
            )
            AiLanguage.FRENCH -> buildFrenchAnalysis(
                input, allDtcs.size, abnormalities, confirmedFindings,
                hasVoltageCluster, hasLeanMisfireCluster, hasDpfCluster, hasCatCluster
            )
            AiLanguage.ENGLISH -> buildEnglishAnalysis(
                input, allDtcs.size, abnormalities, confirmedFindings,
                hasVoltageCluster, hasLeanMisfireCluster, hasDpfCluster, hasCatCluster
            )
        }
    }

    private fun buildEnglishAnalysis(
        input: DiagnosticAnalysisInput,
        dtcCount: Int,
        abnormalities: List<String>,
        confirmedFindings: List<String>,
        hasVoltageCluster: Boolean,
        hasLeanMisfireCluster: Boolean,
        hasDpfCluster: Boolean,
        hasCatCluster: Boolean
    ): AiDiagnosticAnalysis {
        val comboSummary = when {
            dtcCount == 0 && abnormalities.isEmpty() ->
                "No confirmed or pending fault codes and no live sensor anomalies were observed in the scanned modules. Note that modules returning No Response were not verified."
            hasVoltageCluster ->
                "Low system voltage or CAN communication (U-code) faults are present. Electrical power/ground instability can cause false secondary faults across multiple modules."
            hasLeanMisfireCluster ->
                "Lean fueling / airflow faults combined with misfire codes typically point to a shared air leak, fuel delivery restriction, or skewed MAF rather than independent ignition failures."
            hasDpfCluster ->
                "Diesel Particulate Filter fault(s) detected. Verify differential pressure hoses, coolant operating temperature, and EGR operation before concluding DPF saturation."
            hasCatCluster ->
                "Catalyst efficiency fault detected. Always resolve upstream fuel trim, misfire, or exhaust leak anomalies before replacing the catalytic converter."
            else ->
                "$dtcCount fault code(s) analyzed alongside freeze frame and live telemetry."
        }

        val causes = buildList {
            if (hasVoltageCluster) add("Hypothesis: Weak 12V battery, failing alternator, or corroded ground/CAN bus wiring.")
            if (hasLeanMisfireCluster) add("Hypothesis: Unmetered intake/PCV vacuum leak, low fuel rail pressure, or contaminated MAF.")
            if (hasDpfCluster) add("Hypothesis: Split DPF pressure sensor hoses, stuck-open thermostat preventing regen, or soot accumulation.")
            if (hasCatCluster) add("Hypothesis: Exhaust leak upstream of Bank 1 Sensor 2, skewed O2 sensor, or aged catalyst substrate.")
            if (isEmpty()) {
                input.storedDtcs.plus(input.pendingDtcs).take(3).forEach { dtc ->
                    add("Hypothesis for ${dtc.code}: ${dtc.info.possibleCauses.firstOrNull() ?: "Circuit or component fault"}")
                }
            }
            if (isEmpty()) add("No fault hypotheses triggered based on current scan data.")
        }

        val priority = when {
            hasVoltageCluster -> "HIGH — Stabilize 12V battery & charging system before clearing or diagnosing module U-codes."
            input.storedDtcs.any { it.code.startsWith("P030") } -> "URGENT — Address active misfires first to prevent catalytic converter overheating."
            dtcCount > 0 -> "MODERATE — Inspect root causes in confirmed DTCs and freeze frame conditions."
            abnormalities.isNotEmpty() -> "LOW / PREVENTIVE — Monitor borderline live sensor readings."
            else -> "NORMAL — Vehicle scanned modules show no active diagnostic alerts."
        }

        val inspection = listOf(
            "1. Confirm 12V battery KOEO voltage (12.4–12.7V) and engine-running charging voltage (13.8–14.6V).",
            "2. Review Freeze Frame RPM, Load, Coolant Temp, and Fuel Trims to reproduce exact fault conditions.",
            "3. Inspect wiring harnesses, vacuum hoses, and connectors around the affected subsystem before ordering parts.",
            "4. Run targeted physical tests (smoke test, fuel pressure gauge, or coil swap) to confirm failure."
        )

        val measurements = listOf(
            "Check STFT + LTFT sum at idle vs 2500 RPM (healthy total within ±10%).",
            "Verify ECU voltage (PID 0142) under electrical load (headlights + blower ON).",
            "Compare upstream vs downstream O2 waveforms after engine reaches >80 °C."
        )

        val repair = listOf(
            "Do NOT replace expensive components (ECU, Catalytic Converter, DPF, MAF) until wiring, power, and vacuum leaks are ruled out.",
            "After verified repair, re-scan all modules and confirm Readiness Monitors complete a full drive cycle."
        )

        val warnings = buildList {
            add("Never disconnect airbag (SRS) connectors with battery connected; wait for OEM capacitor discharge interval.")
            if (input.permanentDtcs.isNotEmpty()) {
                add("Permanent (Mode 0A) DTCs cannot be erased by scan tools — the ECU clears them automatically only after passing its self-test drive cycles.")
            }
        }

        return AiDiagnosticAnalysis(
            generatedAtMs = System.currentTimeMillis(),
            language = AiLanguage.ENGLISH,
            isPlaceholder = true,
            notice = "Offline Rule-Assisted Placeholder — Connect Firebase AI Logic to unlock live Gemini diagnostic reasoning.",
            confirmedFindings = confirmedFindings,
            faultCombinationSummary = comboSummary,
            sensorAbnormalityNotes = if (abnormalities.isEmpty()) listOf("All sampled live sensors are within nominal reference ranges.") else abnormalities,
            probableCauses = causes,
            diagnosticPriority = priority,
            stepByStepInspection = inspection,
            recommendedMeasurements = measurements,
            repairGuidance = repair,
            safetyWarnings = warnings
        )
    }

    private fun buildArabicAnalysis(
        input: DiagnosticAnalysisInput,
        dtcCount: Int,
        abnormalities: List<String>,
        confirmedFindings: List<String>,
        hasVoltageCluster: Boolean,
        hasLeanMisfireCluster: Boolean,
        hasDpfCluster: Boolean,
        hasCatCluster: Boolean
    ): AiDiagnosticAnalysis {
        val summary = when {
            dtcCount == 0 && abnormalities.isEmpty() ->
                "لم يتم رصد أكواد أعطال مؤكدة أو معلقة في الوحدات التي تم فحصها. الوحدات التي لم تستجب لم يتم التحقق منها."
            hasVoltageCluster ->
                "يوجد انخفاض في جهد البطارية أو أعطال اتصال شبكة CAN (أكواد U). يجب فحص البطارية والشحن والتوصيلات أولاً."
            hasLeanMisfireCluster ->
                "ترافق أعطال خليط الوقود الفقير مع التقطيع يشير غالباً إلى تسريب هواء/فاكيوم أو ضعف ضغط الوقود."
            hasDpfCluster ->
                "تم رصد عطل في فلتر الجسيمات الديزل (DPF). افحص خراطيم حساس الضغط التفاضلي وحرارة المحرك قبل استبدال الفلتر."
            hasCatCluster ->
                "كفاءة المحفز البيئي (الكتاليزر) منخفضة. تحقق من تسريبات العادم وتصحيح الوقود قبل تغيير المحفز."
            else -> "تم تحليل $dtcCount كود عطل مع بيانات الإطار المجمد والقراءات الحية."
        }

        val causes = buildList {
            if (hasVoltageCluster) add("فرضية: ضعف بطارية 12 فولت أو دينامو الشحن أو تأرض غير سليم.")
            if (hasLeanMisfireCluster) add("فرضية: تسريب فاكيوم في السحب أو ضعف طرمبة الوقود أو اتساخ حساس MAF.")
            if (isEmpty()) add("راجع الأسباب المحتملة لكل كود عطل وافحص الأسلاك والحساسات قبل استبدال أي قطعة.")
        }

        return AiDiagnosticAnalysis(
            generatedAtMs = System.currentTimeMillis(),
            language = AiLanguage.ARABIC,
            isPlaceholder = true,
            notice = "تحليل محلي تجريبي (Offline Placeholder) — يتطلب تفعيل Firebase AI Logic للاتصال بنموذج Gemini المباشر.",
            confirmedFindings = confirmedFindings,
            faultCombinationSummary = summary,
            sensorAbnormalityNotes = if (abnormalities.isEmpty()) listOf("القراءات الحية المدعومة ضمن النطاق الطبيعي.") else abnormalities,
            probableCauses = causes,
            diagnosticPriority = if (dtcCount > 0) "متوسطة إلى عالية — ابدأ بفحص الجهد والبيانات المؤكدة." else "طبيعية — لا توجد أعطال نشطة.",
            stepByStepInspection = listOf(
                "1. افحص جهد البطارية (12.4–12.7 فولت مطفأ / 13.8–14.6 فولت أثناء التشغيل).",
                "2. راجع بيانات Freeze Frame لمعرفة ظروف حدوث العطل.",
                "3. افحص الضفيرة والفيش وخراطيم الهواء قبل تغيير أي قطعة."
            ),
            recommendedMeasurements = listOf(
                "راقب تصحيح الوقود STFT و LTFT عند التوقف وعند 2500 دورة/دقيقة.",
                "تحقق من ثبات فولتية كمبيوتر المحرك PID 0142."
            ),
            repairGuidance = listOf(
                "لا تستبدل القطع المكلفة عشوائياً دون قياس كهربائي أو ميكانيكي مؤكد.",
                "بعد الإصلاح، أعد الفحص وتأكد من اكتمال مراقبات الجاهزية البيئية."
            ),
            safetyWarnings = listOf(
                "افصل البطارية وانتظر المدة المحددة قبل لمس فيش الوسائد الهوائية (SRS).",
                "الأكواد الدائمة (Mode 0A) لا تُمسح بجهاز الفحص بل يزيلها الكمبيوتر ذاتياً بعد نجاح دورات القيادة."
            )
        )
    }

    private fun buildFrenchAnalysis(
        input: DiagnosticAnalysisInput,
        dtcCount: Int,
        abnormalities: List<String>,
        confirmedFindings: List<String>,
        hasVoltageCluster: Boolean,
        hasLeanMisfireCluster: Boolean,
        hasDpfCluster: Boolean,
        hasCatCluster: Boolean
    ): AiDiagnosticAnalysis {
        val summary = when {
            dtcCount == 0 && abnormalities.isEmpty() ->
                "Aucun code défaut confirmé ou en attente détecté sur les calculateurs scannés. Les modules sans réponse n'ont pas pu être vérifiés."
            hasVoltageCluster ->
                "Tension système faible ou erreurs réseau CAN (codes U) détectées. Stabilisez l'alimentation 12V avant d'interpréter les défauts secondaires."
            hasLeanMisfireCluster ->
                "L'association mélange pauvre et ratés d'allumage oriente vers une prise d'air, une pression carburant faible ou un débitmètre MAF encrassé."
            hasDpfCluster ->
                "Défaut FAP (DPF) détecté. Contrôlez les durites du capteur de pression différentielle et la température moteur avant tout remplacement."
            hasCatCluster ->
                "Rendement catalyseur sous le seuil. Vérifiez l'étanchéité échappement et les corrections de richesse avant de remplacer le catalyseur."
            else -> "$dtcCount code(s) défaut analysé(s) avec les données figées et capteurs temps réel."
        }

        val causes = buildList {
            if (hasVoltageCluster) add("Hypothèse : Batterie 12V faible, alternateur défaillant ou mauvaise masse/bus CAN.")
            if (hasLeanMisfireCluster) add("Hypothèse : Fuite d'air à l'admission, pompe à carburant faible ou capteur MAF défectueux.")
            if (isEmpty()) add("Vérifiez les causes probables et le faisceau avant de remplacer un composant.")
        }

        return AiDiagnosticAnalysis(
            generatedAtMs = System.currentTimeMillis(),
            language = AiLanguage.FRENCH,
            isPlaceholder = true,
            notice = "Analyse locale hors ligne (Placeholder) — Activez Firebase AI Logic pour activer l'analyse Gemini en direct.",
            confirmedFindings = confirmedFindings,
            faultCombinationSummary = summary,
            sensorAbnormalityNotes = if (abnormalities.isEmpty()) listOf("Tous les capteurs supportés échantillonnés sont dans les plages nominales.") else abnormalities,
            probableCauses = causes,
            diagnosticPriority = if (dtcCount > 0) "MODÉRÉE À ÉLEVÉE — Traiter les causes confirmées en priorité." else "NORMALE — Aucune alerte active.",
            stepByStepInspection = listOf(
                "1. Contrôler la tension batterie (12,4–12,7 V à l'arrêt ; 13,8–14,6 V moteur tournant).",
                "2. Examiner les données Freeze Frame pour connaître régime, charge et température lors du défaut.",
                "3. Vérifier faisceaux, connecteurs et durites avant toute commande de pièces."
            ),
            recommendedMeasurements = listOf(
                "Comparer STFT + LTFT au ralenti et à 2500 tr/min (total sain < ±10%).",
                "Contrôler la tension ECU (PID 0142) sous charge électrique."
            ),
            repairGuidance = listOf(
                "Ne jamais remplacer de pièces coûteuses sans validation par mesure physique.",
                "Après réparation, relancer un scan complet et valider les moniteurs d'émissions."
            ),
            safetyWarnings = listOf(
                "Débranchez la batterie et attendez la décharge des condensateurs avant toute intervention Airbag/SRS.",
                "Les défauts permanents (Mode 0A) ne s'effacent pas via valise OBD : le calculateur les supprime après validation en roulage."
            )
        )
    }
}
