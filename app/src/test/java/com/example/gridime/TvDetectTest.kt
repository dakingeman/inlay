package com.example.gridime

import android.content.Context
import android.hardware.display.DisplayManager
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager

/**
 * TV mode "Automatic" (issue #5, AYN Thor; issue #7, AYANEO Pocket DS): on for an Android TV and for a really external screen, and NOT for a
 * second screen built into the device. Each case is a device described by what Android tells us about its screens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TvDetectTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private val hdmiScreen = TvDetect.Screen(type = TvDetect.TYPE_EXTERNAL, connection = TvDetect.CONNECTION_DIRECT)
    private val builtInSecondScreen = TvDetect.Screen(type = TvDetect.TYPE_INTERNAL, connection = TvDetect.CONNECTION_BUILT_IN)

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun aAndroidTvIsTv() {
        assertTrue(TvDetect.automatic(context) { emptyList() })
    }

    @Test fun aLeanbackFeatureIsTvToo() {
        shadowOf(context.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true)
        assertTrue(TvDetect.automatic(context) { emptyList() })
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun bPhoneWithAnHdmiScreenIsTv() {
        assertFalse("the phone alone is not a TV", TvDetect.automatic(context) { emptyList() })
        assertTrue(TvDetect.automatic(context) { listOf(hdmiScreen) })
        assertTrue("a wireless display counts", TvDetect.automatic(context) { listOf(TvDetect.Screen(TvDetect.TYPE_WIFI, null)) })
        assertTrue("an HDMI screen behind a dock counts", TvDetect.automatic(context) { listOf(TvDetect.Screen(TvDetect.TYPE_EXTERNAL, TvDetect.CONNECTION_TRANSITIVE)) })
    }

    @Test @Config(qualifiers = "w1080dp-h1240dp-xhdpi")
    fun cTwoBuiltInScreensIsNotTv() {
        // The Thor: the bottom screen is in the presentation list but sits in the body.
        assertFalse(TvDetect.automatic(context) { listOf(builtInSecondScreen) })
        // Even when it says "external" and nothing more, a wired screen is not trusted without a connection.
        assertFalse(TvDetect.automatic(context) { listOf(TvDetect.Screen(TvDetect.TYPE_EXTERNAL, null)) })
        assertFalse(TvDetect.automatic(context) { listOf(TvDetect.Screen(TvDetect.TYPE_EXTERNAL, 0)) })
        assertFalse(TvDetect.automatic(context) { listOf(TvDetect.Screen(null, null)) })
        // Docking a Thor to a TV adds a real one: that still turns TV mode on.
        assertTrue(TvDetect.automatic(context) { listOf(builtInSecondScreen, hdmiScreen) })
    }

    @Test fun dPocketDsIsTvOnlyWithATvConnected() {
        // From issue #7 (Android 13): the bottom panel is internal, a TV on HDMI is not.
        val bottomPanel = TvDetect.Screen(TvDetect.TYPE_INTERNAL, null)
        assertFalse(TvDetect.automatic(context) { listOf(bottomPanel) })
        assertTrue(TvDetect.automatic(context) { listOf(bottomPanel, hdmiScreen) })
    }

    @Test fun eAndroid10And11GoByTheScreenType() {
        // No connection type before Android 12, so a TV on HDMI only says "external".
        for (sdk in 29..30) {
            assertTrue("TV on sdk $sdk", TvDetect.isExternal(TvDetect.Screen(TvDetect.TYPE_EXTERNAL, null), sdk))
            assertFalse("built-in on sdk $sdk", TvDetect.isExternal(TvDetect.Screen(TvDetect.TYPE_INTERNAL, null), sdk))
            assertFalse("virtual on sdk $sdk", TvDetect.isExternal(TvDetect.Screen(5, null), sdk))
            assertFalse("unknown on sdk $sdk", TvDetect.isExternal(TvDetect.Screen(null, null), sdk))
        }
        assertFalse(TvDetect.isExternal(TvDetect.Screen(TvDetect.TYPE_EXTERNAL, null), 33))
    }

    @Test fun unsureIsNotExternal() {
        for (type in listOf(null, 0, 4, 5)) for (connection in listOf(null, 0))
            assertFalse("type $type, connection $connection", TvDetect.isExternal(TvDetect.Screen(type, connection)))
        assertFalse("a virtual or overlay screen with an HDMI-like connection is not a TV",
            TvDetect.isExternal(TvDetect.Screen(5, TvDetect.CONNECTION_DIRECT)))
    }

    @Test fun theRealPlatformListIsReadWithoutTrouble() {
        assertEquals(emptyList<TvDetect.Screen>(), TvDetect.readScreens(context))
        // A second screen Android lists but won't say anything about: it has to count as "not external".
        val id = ShadowDisplayManager.addDisplay("w1920dp-h1080dp")
        assertTrue(id != 0)
        val screens = TvDetect.readScreens(context)
        assertTrue(screens.none { TvDetect.isExternal(it) })
        assertFalse(TvDetect.automatic(context))
        assertEquals(TvMode.AUTO, KeyboardSettings().tvMode)
    }
}
