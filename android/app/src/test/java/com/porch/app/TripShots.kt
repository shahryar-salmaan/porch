package com.porch.app

import androidx.compose.ui.graphics.asImageBitmap
import com.porch.app.notify.SavedTrip
import com.porch.app.notify.TripNow
import com.porch.app.ui.apps.*
import com.porch.app.ui.components.PorchIcons
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Pictures of the trip alarm. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class TripShots {
    private val sylhet = SavedTrip("Sylhet", "District town", 24.8990, 91.8720, 5_000)
    private val home = 24.60 to 91.70
    @Before fun tiles() {
        fakeApp()
        File(System.getenv("PORCH_MAP_TILES") ?: return).listFiles()?.forEach { f ->
            val (z, x, y) = f.nameWithoutExtension.split("-").map { it.toInt() }
            keepTileForTests(z, x, y, android.graphics.BitmapFactory.decodeFile(f.path).asImageBitmap())
        }
    }
    @Test fun pick() = listOf(false, true).forEach { dark -> shot("trip-pick", dark) {
        TripPickBody(TripPlace("Sylhet", "District town", 24.8990, 91.8720, 'c'), MapLook(24.8990, 91.8720, 11.0), 5_000, 214_000.0, home, emptyList(),
            listOf(TripWarning(PorchIcons.Battery, "Battery saver can stop the alarm", "Turn off") {}, TripWarning(PorchIcons.Bolt, "Let Porch run while you sleep", "Allow") {}), {}, {}, {}, {}, {}, {}, {}) } }
    @Test fun rough() = shot("trip-rough", true) { TripPickBody(TripPlace("Near Moulvibazar", "", 24.4, 91.6), MapLook(24.4, 91.6, 7.0), 2_000, 60_000.0, home, emptyList(), emptyList(), {}, {}, {}, {}, {}, {}, {}, rough = true) }
    @Test fun first() = shot("trip-first", true) { TripPickBody(null, MapLook(23.7, 90.4, 7.0), 5_000, null, null, emptyList(), emptyList(), {}, {}, {}, {}, {}, {}, {}, popular = listOf("Dhaka", "Chattogram", "Sylhet", "Cox's Bazar", "Rajshahi", "Khulna", "Barishal", "Rangpur", "Mymensingh").map { TripPlace(it, "", 0.0, 0.0) }) }
    @Test fun empty() = shot("trip-empty", true) { TripPickBody(null, MapLook(23.7, 90.4, 7.0), 2_000, null, null, listOf(sylhet, SavedTrip("Tongi station", "Railway, Gazipur", 23.9, 90.4, 1_000)), emptyList(), {}, {}, {}, {}, {}, {}, {}) }
    @Config(qualifiers = "w360dp-h640dp-hdpi")
    @Test fun small() = shot("trip-small", true) {
        TripPickBody(TripPlace("Homna", "Middle of the upazila, Cumilla", 24.8990, 91.8720, 'u'), MapLook(24.8990, 91.8720, 11.0), 2_000, 40_000.0, home, emptyList(), listOf(TripWarning(PorchIcons.Bolt, "Let Porch run while you sleep", "Allow") {}), {}, {}, {}, {}, {}, {}, {}) }
    @Test fun on() { shot("trip-on", true) { TripOnBody(TripNow(sylhet, 36_400.0, longest = 190_000.0, minutes = 52), home, emptyList(), {}, {}) }; shot("trip-finding") { TripOnBody(TripNow(sylhet), null, emptyList(), {}, {}) } }
    @Test fun aPinReadsWell() = org.junit.Assert.assertEquals("Wake up! Your stop is near", com.porch.app.notify.TripAlarm.ringTitle(TripRing.Near, "Near Kuakata"))
    @Test fun search() = shot("trip-search", true) {
        val all = readPlaces(File("src/main/assets/places_bd.tsv").readText())
        TripSearchBody("bus", {}, emptyList(), searchPlaces(all, "bus"), null, false, 23.75 to 90.39, {}, {}, { _, _ -> }, {}) }
    @Test fun ring() { shot("trip-ring", true) { TripRingBody(TripNow(sylhet, 4_900.0, ringing = TripRing.Near), {}, {}) }; shot("trip-lost", true) { TripRingBody(TripNow(sylhet, 9_000.0, ringing = TripRing.Lost), {}, {}) } }
}
