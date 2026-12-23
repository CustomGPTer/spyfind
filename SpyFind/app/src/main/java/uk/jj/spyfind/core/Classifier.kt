// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.core

enum class Kind(val label: String) {
    TRACKER("Item tracker"),
    CAMERA("Camera"),
    PHONE("Phone or tablet"),
    COMPUTER("Computer"),
    AUDIO("Headphones or earbuds"),
    SPEAKER("Speaker"),
    WATCH("Watch or fitness band"),
    TV("TV or streaming box"),
    CAR("Vehicle system"),
    SMART_HOME("Smart-home device"),
    MODULE("Electronics module"),
    BEACON("Beacon"),
    ROUTER("Router"),
    PRINTER("Printer"),
    APP("App"),
    UNKNOWN("Unidentified device")
}

enum class Risk(val label: String, val rank: Int) {
    HIGH("High", 3), MEDIUM("Medium", 2), LOW("Low", 1), NONE("Clear", 0)
}

enum class TrackerNetwork(val label: String) {
    APPLE_FIND_MY("Apple Find My"),
    SAMSUNG_FIND("Samsung SmartThings Find"),
    GOOGLE_FIND_HUB("Google Find Hub"),
    TILE("Tile"),
    CHIPOLO("Chipolo"),
    GENERIC("Basic tracker")
}

/** separated: true = away from its owner, false = owner nearby, null = can't tell. */
data class TrackerInfo(
    val network: TrackerNetwork,
    val model: String,
    val separated: Boolean?,
    val canPlaySound: Boolean,
    /** True when only the device's name suggested a tracker (no tracker signal was seen). */
    val fromName: Boolean = false
)

data class Classification(
    val kind: Kind,
    val title: String,
    val brand: String?,
    val risk: Risk,
    val reasons: List<String>,
    val tracker: TrackerInfo?
)

/** Classic Bluetooth class data (null for BLE-only devices). */
data class ClassicInfo(val majorClass: Int, val deviceClass: Int)

object Classifier {

    // Bluetooth SIG company identifiers (only ones we are sure of).
    val COMPANIES: Map<Int, String> = mapOf(
        0x0006 to "Microsoft",
        0x000D to "Texas Instruments",
        0x000F to "Broadcom",
        0x001D to "Qualcomm",
        0x004C to "Apple",
        0x0057 to "Harman",
        0x0059 to "Nordic Semiconductor",
        0x0075 to "Samsung",
        0x0087 to "Garmin",
        0x009E to "Bose",
        0x00E0 to "Google",
        0x012D to "Sony",
        0x0157 to "Huami",
        0x0171 to "Amazon",
        0x02E5 to "Espressif",
        0x038F to "Xiaomi"
    )

    private const val APPLE = 0x004C
    private const val SVC_SMARTTAG = 0xFD5A
    private const val SVC_TILE_A = 0xFEED
    private const val SVC_TILE_B = 0xFEEC
    private const val SVC_CHIPOLO = 0xFE33
    private const val SVC_EDDYSTONE_FMDN = 0xFEAA
    private const val SVC_FAST_PAIR = 0xFE2C
    private const val SVC_ITAG = 0xFFE0

    private val cameraWords = Regex(
        "(\\bcam\\b|\\bcam[-_ 0-9]|ipcam|\\bipc\\b|ipc[-_]|camera|webcam|spycam|\\bdvr\\b|\\bnvr\\b|v380|hdcam|minicam|" +
            "\\bwyze|\\barlo|\\bblink\\b|\\beufy ?cam|tapo ?c\\d|reolink|hikvision|dahua|\\bimou|ezviz|yi ?home|nest ?cam|icsee|" +
            "jooan|sricam|vstarcam|cloudedge|\\bring (doorbell|cam|stick|spotlight))"
    )
    // Whole words only: "tag" must be its own word, so names like "Maytag" don't count.
    private val trackerWords = Regex("(\\btile\\b|smart ?tag|chipolo|airtag|pebblebee|\\bitag\\b|key ?finder|\\btracker\\b|\\bnut\\b|\\btag$)")
    private val strongTrackerWords = Regex("(\\btile\\b|smart ?tag|chipolo|airtag|pebblebee|\\bitag\\b|key ?finder|\\btracker\\b)")
    private val audioWords = Regex("(buds|airpods|\\bbeats\\b|headphone|headset|earbud|\\bwh-|\\bwf-|\\bjbl\\b|\\bbose\\b|soundcore|jabra|sennheiser|skullcandy|b&o|beoplay|marshall)")
    private val speakerWords = Regex("(speaker|soundbar|\\becho\\b|sonos|\\bboom\\b|\\bflip ?\\d|\\bcharge ?\\d|homepod)")
    private val watchWords = Regex("(watch|\\bband\\b|fitbit|garmin|amazfit|whoop|\\boura\\b|forerunner|fenix|galaxy fit)")
    private val tvWords = Regex("(\\[tv]|\\btv\\b|bravia|fire ?tv|\\broku\\b|chromecast|android tv|google tv|apple tv)")
    private val carWords = Regex("(\\bcar\\b|my ?vw|\\bbmw\\b|\\baudi\\b|mercedes|\\bford\\b|toyota|nissan|\\bkia\\b|hyundai|tesla|volvo|skoda|\\bseat\\b|renault|peugeot|vauxhall|mazda|honda|uconnect|\\bmmi\\b|carplay|\\bsync\\b)")
    private val phoneWords = Regex("(iphone|\\bipad|galaxy|pixel|oneplus|redmi|\\boppo\\b|\\bvivo\\b|huawei|\\bhonor\\b|motorola|\\bmoto |phone|\\btab\\b)")
    private val computerWords = Regex("(macbook|\\bimac\\b|laptop|desktop|\\bpc\\b|thinkpad|surface|\\bdell\\b|lenovo|\\basus\\b|\\bacer\\b|-pc$)")
    private val smartHomeWords = Regex("(\\bhue\\b|govee|tuya|\\bbulb\\b|\\bplug\\b|thermostat|\\bnest\\b|alexa|switchbot|\\block\\b|doorbell|sensor)")

    fun classify(
        adv: AdvData,
        deviceName: String?,
        rssi: Int,
        classic: ClassicInfo? = null
    ): Classification {
        val name = (deviceName ?: adv.localName)?.trim()?.takeIf { it.isNotEmpty() }
        val lname = name?.lowercase() ?: ""
        val reasons = mutableListOf<String>()

        // 1. Item trackers from their advertising signatures.
        detectTracker(adv, lname)?.let { t ->
            if (t.fromName) {
                // Only the name hints at a tracker, so say so and keep the conclusion modest.
                val r = if (strongTrackerWords.containsMatchIn(lname)) Risk.MEDIUM else Risk.LOW
                return Classification(Kind.TRACKER, name ?: t.model, null, r, listOf(
                    "Its name suggests a tracker or key finder, but it didn't send a tracker signal, so this is only a guess.",
                    "If you don't recognise it, use the hot/cold finder to see what it is."), t)
            }
            val risk = when (t.separated) {
                true -> Risk.HIGH
                null -> Risk.MEDIUM
                false -> Risk.LOW
            }
            reasons += "Advertises as ${article(t.network.label)} ${t.network.label} tracker (${t.model})."
            reasons += when (t.separated) {
                true -> "It is away from its owner's phone – the state trackers are in when they travel with someone else."
                false -> "Its owner's phone appears to be nearby."
                null -> "It doesn't say whether its owner is nearby, so treat it with care."
            }
            if (t.model == "Apple device (Find My)") {
                return Classification(Kind.PHONE, name ?: "Apple device (offline Find My)", "Apple", Risk.LOW,
                    listOf("An iPhone, iPad or Mac broadcasting Find My while offline or lost.", "Phones aren't used as hidden trackers, so this is low risk."), t)
            }
            if (t.model == "AirPods (Find My)") {
                val r = if (t.separated == true) Risk.MEDIUM else Risk.LOW
                return Classification(Kind.AUDIO, name ?: "AirPods (Find My)", "Apple", r,
                    reasons + "AirPods cases can be located on Find My, so an unknown case that keeps following you is worth checking.", t)
            }
            return Classification(Kind.TRACKER, name ?: t.model, t.network.label.substringBefore(' '), risk, reasons, t)
        }

        // 2. Classic Bluetooth cameras declare themselves in their device class.
        if (classic != null) {
            val dc = classic.deviceClass
            val isImagingCamera = classic.majorClass == 0x0600 && (dc and 0x20) != 0
            val isVideoCamera = dc == 0x0434 || dc == 0x0438
            if (isImagingCamera || isVideoCamera) {
                reasons += "Its Bluetooth device class says it is a camera."
                return Classification(Kind.CAMERA, name ?: "Bluetooth camera", null, Risk.HIGH, reasons, null)
            }
        }

        // 3. Camera names and brands.
        if (cameraWords.containsMatchIn(lname)) {
            reasons += "Its name (\"$name\") matches a camera or camera brand."
            reasons += "Check where it is – cameras should never be in private spaces like bedrooms or bathrooms."
            return Classification(Kind.CAMERA, name ?: "Camera", null, Risk.HIGH, reasons, null)
        }

        val companyId = adv.manufacturer.keys.firstOrNull()
        val company = companyId?.let { COMPANIES[it] }

        // 4. Apple non-Find My frames.
        adv.manufacturer[APPLE]?.let { data ->
            val types = appleTypes(data)
            when {
                0x07 in types -> return simple(Kind.AUDIO, name ?: "AirPods or Beats", "Apple")
                0x09 in types -> return simple(Kind.TV, name ?: "AirPlay device", "Apple")
                0x02 in types -> return Classification(Kind.BEACON, name ?: "iBeacon", "Apple", Risk.LOW,
                    listOf("A location beacon (iBeacon format).", "Shops use these, but they can also be used to log when someone is nearby."), null)
                types.any { it in setOf(0x05, 0x0C, 0x0F, 0x10) } -> return simple(Kind.PHONE, name ?: "iPhone, iPad or Mac", "Apple")
                else -> {}
            }
        }

        if (SVC_FAST_PAIR in adv.serviceData16 || SVC_FAST_PAIR in adv.serviceUuids16) {
            return simple(Kind.AUDIO, name ?: "Fast Pair accessory", company ?: "Google")
        }

        // 5. Name-based identification.
        val byName = when {
            audioWords.containsMatchIn(lname) -> Kind.AUDIO
            speakerWords.containsMatchIn(lname) -> Kind.SPEAKER
            watchWords.containsMatchIn(lname) -> Kind.WATCH
            tvWords.containsMatchIn(lname) -> Kind.TV
            carWords.containsMatchIn(lname) -> Kind.CAR
            phoneWords.containsMatchIn(lname) -> Kind.PHONE
            computerWords.containsMatchIn(lname) -> Kind.COMPUTER
            smartHomeWords.containsMatchIn(lname) -> Kind.SMART_HOME
            else -> null
        }
        if (byName != null) return simple(byName, name!!, company)

        // 6. Classic device class families.
        if (classic != null) {
            val kind = when (classic.majorClass) {
                0x0100 -> Kind.COMPUTER
                0x0200 -> Kind.PHONE
                0x0400 -> if (classic.deviceClass == 0x043C || classic.deviceClass == 0x0440) Kind.TV else Kind.AUDIO
                0x0700 -> Kind.WATCH
                else -> null
            }
            if (kind != null) return simple(kind, name ?: kind.label, company)
        }

        // 7. Appearance values.
        adv.appearance?.let { ap ->
            when (ap shr 6) {
                1 -> return simple(Kind.PHONE, name ?: "Phone", company)
                2 -> return simple(Kind.COMPUTER, name ?: "Computer", company)
                3 -> return simple(Kind.WATCH, name ?: "Watch", company)
                5 -> return simple(Kind.TV, name ?: "Display", company)
                8, 9 -> return Classification(Kind.TRACKER, name ?: "Tag or key finder", company, Risk.MEDIUM,
                    listOf("It describes itself as a tag or key-ring finder.", "Basic finders like this can be hidden in bags or cars."),
                    TrackerInfo(TrackerNetwork.GENERIC, "Tag or key finder", null, false))
                else -> {}
            }
        }

        // 8. Company-based guesses.
        when (companyId) {
            0x0006 -> return simple(Kind.COMPUTER, name ?: "Windows PC", "Microsoft")
            0x0087, 0x0157 -> return simple(Kind.WATCH, name ?: "Fitness wearable", company)
            0x009E, 0x012D, 0x0057 -> return simple(Kind.AUDIO, name ?: "Audio device", company)
            0x0171 -> return simple(Kind.SMART_HOME, name ?: "Amazon device", "Amazon")
            0x0075 -> return simple(Kind.PHONE, name ?: "Samsung device", "Samsung")
            0x00E0 -> return simple(Kind.PHONE, name ?: "Google device", "Google")
            0x02E5 -> return Classification(Kind.MODULE, name ?: "Espressif Wi-Fi chip", "Espressif", Risk.MEDIUM,
                listOf("Built on an Espressif Wi-Fi chip.", "These chips power many cheap smart plugs – and many cheap hidden Wi-Fi cameras."), null)
            else -> {}
        }

        // 9. Unknown.
        val r = mutableListOf("It doesn't broadcast a name or a known type.")
        val risk = if (rssi > -60) {
            r += "It's very close to you, so it's worth finding out what it is."; Risk.LOW
        } else Risk.NONE
        return Classification(Kind.UNKNOWN, name ?: (company?.let { "$it device" } ?: "Unnamed device"), company, risk, r, null)
    }

    fun detectTracker(adv: AdvData, lname: String): TrackerInfo? {
        adv.manufacturer[APPLE]?.let { data ->
            findAppleTlv(data, 0x12)?.let { payload ->
                val separated = payload.size >= 0x19
                val status = payload.firstOrNull()?.toInt()?.and(0xFF) ?: 0
                val model = when ((status shr 4) and 0x03) {
                    1 -> "AirTag"
                    2 -> "Find My accessory"
                    3 -> "AirPods (Find My)"
                    else -> "Apple device (Find My)"
                }
                return TrackerInfo(TrackerNetwork.APPLE_FIND_MY, model, separated, canPlaySound = separated)
            }
        }
        adv.serviceData16[SVC_SMARTTAG]?.let { sd ->
            val state = if (sd.isNotEmpty()) ((sd[0].toInt() and 0xFF) shr 5) and 0x07 else -1
            val separated = when (state) { 1, 2, 3 -> true; 4, 5, 6 -> false; else -> null }
            return TrackerInfo(TrackerNetwork.SAMSUNG_FIND, "Galaxy SmartTag", separated, false)
        }
        if (SVC_SMARTTAG in adv.serviceUuids16) return TrackerInfo(TrackerNetwork.SAMSUNG_FIND, "Galaxy SmartTag", null, false)
        if (SVC_TILE_A in adv.serviceData16 || SVC_TILE_B in adv.serviceData16 || SVC_TILE_A in adv.serviceUuids16 || SVC_TILE_B in adv.serviceUuids16) {
            return TrackerInfo(TrackerNetwork.TILE, "Tile", null, false)
        }
        if (SVC_CHIPOLO in adv.serviceData16 || SVC_CHIPOLO in adv.serviceUuids16) {
            return TrackerInfo(TrackerNetwork.CHIPOLO, "Chipolo", null, false)
        }
        adv.serviceData16[SVC_EDDYSTONE_FMDN]?.let { sd ->
            val frame = sd.firstOrNull()?.toInt()?.and(0xFF)
            if (frame == 0x40 || frame == 0x41) {
                return TrackerInfo(TrackerNetwork.GOOGLE_FIND_HUB, "Find Hub tag", if (frame == 0x41) true else null, canPlaySound = true)
            }
        }
        if (SVC_ITAG in adv.serviceUuids16 && lname.contains("itag")) {
            return TrackerInfo(TrackerNetwork.GENERIC, "iTag key finder", null, false)
        }
        if (trackerWords.containsMatchIn(lname)) {
            val model = when {
                lname.contains("tile") -> "Tile"
                lname.contains("smart") && lname.contains("tag") -> "Galaxy SmartTag"
                lname.contains("chipolo") -> "Chipolo"
                else -> "Tracker"
            }
            return TrackerInfo(TrackerNetwork.GENERIC, model, null, false, fromName = true)
        }
        return null
    }

    /** Apple manufacturer data is a list of [type][length][payload] blocks. */
    fun findAppleTlv(data: ByteArray, wanted: Int): ByteArray? {
        var i = 0
        while (i + 1 < data.size) {
            val t = data[i].toInt() and 0xFF
            val l = data[i + 1].toInt() and 0xFF
            val end = minOf(data.size, i + 2 + l)
            if (t == wanted) return data.copyOfRange(i + 2, end)
            i += 2 + l
        }
        return null
    }

    private fun appleTypes(data: ByteArray): Set<Int> {
        val out = HashSet<Int>()
        var i = 0
        while (i + 1 < data.size) {
            out += data[i].toInt() and 0xFF
            i += 2 + (data[i + 1].toInt() and 0xFF)
        }
        return out
    }

    private fun article(w: String) = if (w.firstOrNull()?.lowercaseChar() in setOf('a', 'e', 'i', 'o', 'u')) "an" else "a"

    private fun simple(kind: Kind, title: String, brand: String?) =
        Classification(kind, title, brand, Risk.NONE, listOf("Identified as a ${kind.label.lowercase()}${brand?.let { " ($it)" } ?: ""}."), null)
}
