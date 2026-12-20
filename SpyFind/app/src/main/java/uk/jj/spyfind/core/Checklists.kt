// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.core

import org.json.JSONObject

data class CheckItem(val id: String, val title: String, val tip: String)

data class SweepTool(val label: String, val route: String)

data class RoomType(val id: String, val title: String, val blurb: String, val intro: String, val tools: List<SweepTool>, val items: List<CheckItem>)

private val SWEEP = SweepTool("Full Sweep", "sweep")
private val LENS = SweepTool("Lens finder", "camera/lens")
private val IR = SweepTool("Infrared", "camera/ir")
private val MAG = SweepTool("Magnetic", "magnet")
private val TRACKERS = SweepTool("Tracker scan", "scan?auto=true&trackers=true")

private val smoke = CheckItem("smoke", "Smoke alarm and ceiling sensors", "The most common hiding place – a clear view of the room and often a power supply. Look for a pinhole or a glint with the lens finder.")
private val clock = CheckItem("clock", "Clocks and alarm clocks", "Digital bedside clocks are sold with cameras built in. Check the dark face of the display with the lens finder.")
private val usb = CheckItem("usb", "USB chargers, plugs and adaptors", "Plug-in chargers have constant power. A charger with a small dark dot on its face, or one plugged in with nothing attached, is worth a close look.")
private val tv = CheckItem("tv", "TV, set-top box and sound bar", "Check the front edges and any small holes facing the bed or sofa.")
private val lamps = CheckItem("lamps", "Lamps and light fittings", "Look into lamp shades, bulb holders and ceiling fittings.")
private val frames = CheckItem("frames", "Pictures, frames and mirrors", "Anything hung on the wall facing the bed, shower or toilet. Lift frames and look behind them.")
private val vents = CheckItem("vents", "Air vents and grilles", "Shine the torch through the slats – a lens will glint back.")
private val ornaments = CheckItem("ornaments", "Shelves, ornaments, books and plants", "Anything that faces the bed and seems oddly placed. Check soft toys and tissue boxes too.")
private val speakers = CheckItem("speakers", "Smart speakers and gadgets", "Smart speakers and displays have microphones and sometimes cameras. Cover or unplug any you don't trust.")
private val powerbank = CheckItem("powerbank", "Power banks, pens and car keys", "Everyday objects are sold with tiny cameras inside. Check anything left lying around that isn't yours.")

object Checklists {
    val rooms: List<RoomType> = listOf(
        RoomType("bedroom", "Bedroom", "Where hidden cameras are most often found",
            "Start with a Full Sweep, then dim the lights and work round the room with the lens finder.",
            listOf(SWEEP, LENS, IR, MAG),
            listOf(smoke, clock, usb, tv, lamps, frames, vents, ornaments, speakers, powerbank,
                CheckItem("wardrobe", "Wardrobe, curtain rail and headboard", "Look along the top of the wardrobe and behind the headboard and curtain pole."))),
        RoomType("bathroom", "Bathroom", "Showers, toilets and changing areas",
            "Bathrooms must never have cameras. Check every fitting that faces the shower, bath or toilet.",
            listOf(LENS, IR, MAG),
            listOf(CheckItem("fan", "Extractor fan and ceiling", "Fans and ceiling panels have power and a view of the whole room. Shine the torch into the fan grille."),
                CheckItem("mirror", "Mirror", "Turn the room light off and press the phone torch flat against the mirror. If you can see a space behind it, it's a two-way mirror."),
                CheckItem("hooks", "Towel hooks, rails and shelves", "Robe hooks are sold with cameras built in – check for a small dark hole."),
                CheckItem("toiletries", "Toiletries, bins and toilet-roll holders", "Look for anything that seems placed to point at the shower or toilet."),
                lamps, smoke, CheckItem("shaver", "Shaver socket and plugs", "Anything plugged in near the mirror."))),
        RoomType("hotel", "Hotel room", "Bedroom, bathroom and desk in one",
            "Join the hotel Wi-Fi first so the Full Sweep can check the network too.",
            listOf(SWEEP, LENS, IR, MAG),
            listOf(smoke, clock, tv, usb, lamps, frames, vents, ornaments,
                CheckItem("desk", "Desk, kettle tray and phone dock", "Look at anything on the desk that faces the bed."),
                CheckItem("bathroom", "Bathroom fan, mirror and hooks", "Use the bathroom checks: fan, mirror test, hooks and shelves."))),
        RoomType("rental", "Airbnb or rental", "Holiday lets and short stays",
            "Airbnb and Vrbo ban all indoor cameras, so any camera inside is a breach. Outdoor cameras and noise monitors must be declared in the listing.",
            listOf(SWEEP, LENS, IR, MAG),
            listOf(CheckItem("listing", "What the listing declares", "Note any outdoor cameras, doorbells or noise monitors it lists. Indoor cameras aren't allowed at all."),
                smoke, clock, usb, tv, speakers, frames, ornaments, vents,
                CheckItem("doorbell", "Doorbell and outdoor cameras", "Outdoor cameras must be declared and must not look inside the property, into windows or at private areas like hot tubs."),
                CheckItem("bathrooms", "Every bathroom", "Run the bathroom checks in each bathroom."))),
        RoomType("living", "Living room", "Sofas, TVs and shelves",
            "Start with a Full Sweep, then check what faces the sofa.",
            listOf(SWEEP, LENS, IR, MAG),
            listOf(tv, speakers, smoke, clock, frames, ornaments, lamps, usb, vents, powerbank)),
        RoomType("changing", "Changing room", "Gyms, pools and shops",
            "Changing rooms must never have cameras. Work quickly and check above and below eye level.",
            listOf(LENS, IR),
            listOf(CheckItem("mirror", "Mirror", "Press the phone torch flat against the mirror with the light off. Seeing a space behind it means a two-way mirror."),
                CheckItem("ceiling", "Ceiling, vents and light fittings", "Look up – shine the torch into vents and light covers."),
                CheckItem("hooks", "Hooks, benches and lockers", "Look under benches and inside hook fittings."),
                CheckItem("gaps", "Gaps and holes in walls or doors", "Small holes that line up with where you'd change."),
                CheckItem("bags", "Bags and boxes left behind", "A bag or box pointing at the room that nobody owns."))),
        RoomType("office", "Office or meeting room", "Workplaces and interview rooms",
            "Check for cameras, microphones and devices plugged into computers.",
            listOf(SWEEP, LENS, MAG),
            listOf(CheckItem("phones", "Desk phones and conference speakers", "Note any device with a microphone you didn't expect."),
                CheckItem("keylogger", "Plugs between keyboards and computers", "A small plug between a keyboard cable and the computer can be a keylogger."),
                usb, smoke, clock, CheckItem("projector", "Projector, screens and cameras", "Make sure video-call cameras are covered or switched off."),
                ornaments, CheckItem("powerstrips", "Extension leads and power strips", "Power strips are sold with cameras and microphones inside."))),
        RoomType("car", "Car check", "GPS trackers and Bluetooth tags",
            "Many GPS trackers use a SIM card, not Bluetooth, so no scan can hear them – the physical check matters most. Do it in daylight with the torch on.",
            listOf(TRACKERS, MAG, LENS),
            listOf(CheckItem("obd", "OBD port under the dashboard", "Usually under the steering wheel. A plug-in device here can track the car and draw power from it."),
                CheckItem("arches", "Wheel arches", "Feel inside all four wheel arches for a magnetic box."),
                CheckItem("bumpers", "Under the front and rear bumpers", "Magnetic trackers are often stuck to the metal behind the bumpers."),
                CheckItem("boot", "Boot and spare-wheel well", "Lift the boot floor and check around the spare wheel and tool kit."),
                CheckItem("seats", "Under and between the seats", "Check under every seat, in seat-back pockets and between the cushions."),
                CheckItem("glovebox", "Glovebox, door pockets and sun visors", "Look in every storage space and behind the sun visors."),
                CheckItem("sockets", "12V and USB sockets", "USB adaptors are sold with GPS trackers inside. Remove anything you didn't put there."),
                CheckItem("plates", "Behind the number plates and tow bar", "Check behind each plate and around the tow bar."),
                CheckItem("roof", "Roof lining and dashcam", "Look along the roof lining and check any dashcam or mirror-mounted device.")))
    )

    fun byId(id: String) = rooms.firstOrNull { it.id == id } ?: rooms.first()
}

/** State of one checklist item: 0 = not checked, 1 = clear, 2 = suspicious. */
data class ItemState(val status: Int = 0, val note: String = "", val photo: String = "")

data class SweepState(val room: String, val place: String, val items: Map<String, ItemState>) {
    fun toJson(): String = JSONObject().apply {
        put("room", room); put("place", place)
        put("items", JSONObject().apply { items.forEach { (k, v) -> put(k, JSONObject().put("s", v.status).put("n", v.note).put("p", v.photo)) } })
    }.toString()

    fun checked(type: RoomType) = type.items.count { (items[it.id]?.status ?: 0) > 0 }
    fun suspicious(type: RoomType) = type.items.count { (items[it.id]?.status ?: 0) == 2 }

    companion object {
        fun fromJson(json: String, fallbackRoom: String): SweepState = runCatching {
            val o = JSONObject(json)
            val it = o.optJSONObject("items") ?: JSONObject()
            SweepState(o.optString("room", fallbackRoom), o.optString("place"), it.keys().asSequence().associateWith { k ->
                val v = it.getJSONObject(k); ItemState(v.optInt("s"), v.optString("n"), v.optString("p"))
            })
        }.getOrDefault(SweepState(fallbackRoom, "", emptyMap()))
    }
}
