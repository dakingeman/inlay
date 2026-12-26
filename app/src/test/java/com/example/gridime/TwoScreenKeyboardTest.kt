package com.example.gridime

import android.hardware.display.DeviceProductInfo
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Looper
import android.view.Display
import android.view.inputmethod.EditorInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowDisplayManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/**
 * The real keyboard, open, on a device with the screens described here: normal at the bottom, or the floating TV panel?
 * TvDetectTest checks the rule on its own; this one goes through Android's screen list, and plugs a TV in and out while
 * the keyboard is up. The screens are pretend: what they report comes from issue #7 (Pocket DS) and Android's own code.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class TwoScreenKeyboardTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private lateinit var service: GridKeyboardService
    private val realSdk = Build.VERSION.SDK_INT

    private val builtInName get() = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).name

    @After fun reset() = sdk(realSdk)

    private fun sdk(level: Int) = ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", level)

    /** Connects a screen that Android offers for presenting on. [connection] null: it says nothing about itself. */
    private fun plug(name: String, type: Int, connection: Int?): Int {
        val global = ReflectionHelpers.callStaticMethod<Any>(Class.forName("android.hardware.display.DisplayManagerGlobal"), "getInstance")
        val info = ReflectionHelpers.callInstanceMethod<Any>(global, "getDisplayInfo", ClassParameter.from(Int::class.java, Display.DEFAULT_DISPLAY))
        val copy = ReflectionHelpers.callConstructor(info.javaClass, ClassParameter.from(info.javaClass, info))
        ReflectionHelpers.setField(copy, "name", name)
        ReflectionHelpers.setField(copy, "type", type)
        ReflectionHelpers.setField(copy, "flags", Display.FLAG_PRESENTATION)
        ReflectionHelpers.setField(copy, "deviceProductInfo", connection?.let { DeviceProductInfo(name, "ABC", "1", 2024, it) })
        val id = ReflectionHelpers.callInstanceMethod<Int>(Shadow.extract<Any>(global), "addDisplay", ClassParameter.from(info.javaClass, copy))
        shadowOf(Looper.getMainLooper()).idle()
        val seen = context.getSystemService(DisplayManager::class.java).getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        assertEquals("Android lists the pretend screen by its name", name, seen.single { it.displayId == id }.name)
        return id
    }

    private fun unplug(id: Int) { ShadowDisplayManager.removeDisplay(id); shadowOf(Looper.getMainLooper()).idle() }

    private fun openKeyboard() {
        KeyboardSettings(tutorialDone = true, whatsNewSeen = WhatsNew.VERSION).save(context)     // TV mode is on Automatic
        service = Robolectric.setupService(GridKeyboardService::class.java)
        service.onCreateInputView()
        service.onStartInputView(EditorInfo().apply { inputType = android.text.InputType.TYPE_CLASS_TEXT }, false)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun expect(tv: Boolean, what: String) =
        assertEquals(what, tv, ReflectionHelpers.getField<KeyGridView>(service, "gridView").isTvMode())

    private fun tv(connection: Int? = TvDetect.CONNECTION_DIRECT) = plug("HDMI Screen", TvDetect.TYPE_EXTERNAL, connection)

    /** Plugs a TV in and out while the keyboard is up. */
    private fun tvComesAndGoes(connection: Int? = TvDetect.CONNECTION_DIRECT) {
        val id = tv(connection)
        expect(true, "TV plugged in")
        unplug(id)
        expect(false, "TV unplugged")
    }

    @Test fun oneScreen() { openKeyboard(); expect(false, "alone"); tvComesAndGoes(); tvComesAndGoes(TvDetect.CONNECTION_TRANSITIVE) }

    @Test fun pocketDs() {
        // Issue #7: both panels are offered for presenting on, are internal and share a name.
        plug(builtInName, TvDetect.TYPE_INTERNAL, null)
        openKeyboard(); expect(false, "two built-in screens"); tvComesAndGoes()
    }

    @Test fun thorIfItsBottomScreenLooksPluggedIn() {
        // Nobody has read out a Thor's screens yet. This is the hardest case Android's code allows: named and typed like HDMI.
        plug("HDMI Screen", TvDetect.TYPE_EXTERNAL, null)
        openKeyboard(); expect(false, "two built-in screens"); tvComesAndGoes()
    }

    @Test fun clipOnScreen() {
        // Retroid's clip-on second screen for one-screen handhelds. How it reports itself isn't known. If it says "plugged in", Android gives
        // nothing to tell it from a TV by, and Automatic opens the TV panel: TV mode Off is the way round it, and has to work.
        plug("Retroid", TvDetect.TYPE_EXTERNAL, TvDetect.CONNECTION_DIRECT)
        openKeyboard(); expect(true, "a screen that says it's plugged in")
        KeyboardSettings.load(context).copy(tvMode = TvMode.OFF).save(context)
        service.onFinishInputView(false); service.onStartInputView(EditorInfo().apply { inputType = android.text.InputType.TYPE_CLASS_TEXT }, false)
        shadowOf(Looper.getMainLooper()).idle(); expect(false, "TV mode Off")
    }

    @Test fun thorIfItSaysBuiltIn() {
        plug("HDMI Screen", TvDetect.TYPE_EXTERNAL, TvDetect.CONNECTION_BUILT_IN)
        openKeyboard(); expect(false, "two built-in screens"); tvComesAndGoes()
    }

    @Test fun android10And11() {
        openKeyboard()
        for (level in 29..30) {
            sdk(level)                                             // these say nothing about the connection
            tvComesAndGoes(connection = null)
            val second = plug(builtInName, TvDetect.TYPE_INTERNAL, null)
            expect(false, "two built-in screens on $level"); tvComesAndGoes(connection = null)
            unplug(second)
        }
    }

    /** Known limit: from Android 12 on, a monitor that shares no HDMI details isn't seen. TV mode On covers it. */
    @Test fun aMonitorWithoutHdmiDetailsIsNotSeen() { openKeyboard(); tv(connection = null); expect(false, "unknown monitor") }
}
