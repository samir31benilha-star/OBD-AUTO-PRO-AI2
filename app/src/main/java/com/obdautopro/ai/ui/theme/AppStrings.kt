package com.obdautopro.ai.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import com.obdautopro.ai.domain.models.AiLanguage

data class LocalizedUiStrings(
    val homeLabel: String,
    val liveLabel: String,
    val ecusLabel: String,
    val dtcsLabel: String,
    val aiLabel: String,
    val settingsLabel: String,
    val ecuIoLabel: String,
    val checkEngineLabel: String,
    val freezeFrameLabel: String,
    val mode06Label: String,
    val reportsLabel: String,
    val tripLabel: String,
    val autoConnect: String,
    val autoIdentify: String,
    val autoOemProfile: String,
    val autoSensorDiscovery: String,
    val fullEcuScan: String,
    val fullDtcScan: String,
    val smartDiagnosticTitle: String,
    val runAutoScan: String,
    val cancelScan: String,
    val vehicleIdentification: String,
    val liveSensorExplorer: String,
    val adapterCapabilities: String,
    val appLanguage: String,
    val confirmManualVehicle: String
)

object AppStrings {
    fun forLanguage(language: AiLanguage): LocalizedUiStrings = when (language) {
        AiLanguage.ENGLISH -> LocalizedUiStrings(
            homeLabel = "Home",
            liveLabel = "Live",
            ecusLabel = "ECUs",
            dtcsLabel = "DTCs",
            aiLabel = "AI",
            settingsLabel = "Settings",
            ecuIoLabel = "ECU Input / Output",
            checkEngineLabel = "Check Engine",
            freezeFrameLabel = "Freeze Frame",
            mode06Label = "Mode 06 Monitors",
            reportsLabel = "Health Reports",
            tripLabel = "Trip Computer",
            autoConnect = "AUTO CONNECT",
            autoIdentify = "AUTO IDENTIFY",
            autoOemProfile = "AUTO OEM PROFILE",
            autoSensorDiscovery = "AUTO SENSOR DISCOVERY",
            fullEcuScan = "FULL ECU SCAN",
            fullDtcScan = "FULL DTC SCAN",
            smartDiagnosticTitle = "UNIVERSAL OEM AUTO DIAGNOSTIC",
            runAutoScan = "AUTO SCAN ALL",
            cancelScan = "Cancel Scan",
            vehicleIdentification = "Vehicle Identification",
            liveSensorExplorer = "Live Sensor Explorer",
            adapterCapabilities = "Adapter Compatibility",
            appLanguage = "Application Language",
            confirmManualVehicle = "Confirm Vehicle"
        )
        AiLanguage.ARABIC -> LocalizedUiStrings(
            homeLabel = "الرئيسية",
            liveLabel = "الحساسات",
            ecusLabel = "الوحدات",
            dtcsLabel = "الأعطال",
            aiLabel = "الذكاء",
            settingsLabel = "الإعدادات",
            ecuIoLabel = "مداخل ومخارج ECU",
            checkEngineLabel = "فحص المحرك MIL",
            freezeFrameLabel = "إطار التجميد",
            mode06Label = "اختبارات Mode 06",
            reportsLabel = "تقارير الحالة",
            tripLabel = "كمبيوتر الرحلة",
            autoConnect = "اتصال تلقائي",
            autoIdentify = "تعريف تلقائي",
            autoOemProfile = "ملف OEM التلقائي",
            autoSensorDiscovery = "اكتشاف الحساسات",
            fullEcuScan = "فحص كل الوحدات",
            fullDtcScan = "فحص كل الأعطال",
            smartDiagnosticTitle = "الفحص الذكي الشامل لجميع الشركات",
            runAutoScan = "فحص شامل تلقائي",
            cancelScan = "إلغاء الفحص",
            vehicleIdentification = "هوية المركبة",
            liveSensorExplorer = "مستكشف الحساسات الحية",
            adapterCapabilities = "توافق محول OBD",
            appLanguage = "لغة التطبيق",
            confirmManualVehicle = "تأكيد بيانات المركبة"
        )
        AiLanguage.FRENCH -> LocalizedUiStrings(
            homeLabel = "Accueil",
            liveLabel = "Capteurs",
            ecusLabel = "Calculateurs",
            dtcsLabel = "Défauts",
            aiLabel = "IA",
            settingsLabel = "Paramètres",
            ecuIoLabel = "Entrées / Sorties ECU",
            checkEngineLabel = "Voyant Moteur MIL",
            freezeFrameLabel = "Trame Figée",
            mode06Label = "Moniteurs Mode 06",
            reportsLabel = "Rapports Santé",
            tripLabel = "Ordinateur Trajet",
            autoConnect = "CONNEXION AUTO",
            autoIdentify = "IDENTIFICATION AUTO",
            autoOemProfile = "PROFIL OEM AUTO",
            autoSensorDiscovery = "DÉCOUVERTE CAPTEURS",
            fullEcuScan = "SCAN CALCULATEURS",
            fullDtcScan = "SCAN DÉFAUTS DTC",
            smartDiagnosticTitle = "DIAGNOSTIC UNIVERSEL MULTI-MARQUES",
            runAutoScan = "SCAN COMPLET AUTO",
            cancelScan = "Annuler",
            vehicleIdentification = "Identification Véhicule",
            liveSensorExplorer = "Explorateur Capteurs Live",
            adapterCapabilities = "Compatibilité Adaptateur",
            appLanguage = "Langue de l'application",
            confirmManualVehicle = "Confirmer Véhicule"
        )
    }
}

val LocalAppStrings = staticCompositionLocalOf { AppStrings.forLanguage(AiLanguage.ENGLISH) }
