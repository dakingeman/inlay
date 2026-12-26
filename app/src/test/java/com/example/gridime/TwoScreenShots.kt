package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import java.io.File

/** Pictures for two-screen handhelds: the keyboard on each screen, and Settings on the small one. Touch build/two-screen. */
class TwoScreenShots : RealKeyboard() {
    private val screens = listOf("top" to "w833dp-h468dp-land-369dpi", "thor" to "w538dp-h468dp-land-369dpi", "duo" to "w640dp-h480dp-land-xhdpi",
        "pocketds" to "w512dp-h384dp-land-xhdpi", "rgds" to "w640dp-h480dp-land-mdpi", "rgds-dense" to "w427dp-h320dp-land-hdpi", "rgdds" to "w480dp-h360dp-land-xhdpi")
    private val out = File("build/two-screen-out").apply { mkdirs() }
    private fun save(v: android.view.View, n: String) { val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(out, "$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    @Test fun keyboards() { assumeTrue(File("build/two-screen").exists()); val rows = StringBuilder()
        for ((n, q) in screens) for ((w, s) in listOf("normal" to base, "largest" to base.copy(sizeLevel = 2), "split" to base.copy(split = true), "sticks" to base.copy(split = true, twoStick = true), "sticks-largest" to base.copy(split = true, twoStick = true, sizeLevel = 2), "auto" to base.copy(split = true, twoStick = true, picture = PictureChoice.AUTO))) {
            org.robolectric.shadows.ShadowBuild.setManufacturer("AYN"); org.robolectric.shadows.ShadowBuild.setModel("AYN Thor")
            RuntimeEnvironment.setQualifiers(q); make(); open(s); idle(1500); layOut(); save(grid, "$n-$w")
            val m = context.resources.displayMetrics; rows.append("$n $w: split=${grid.splitOnForCheck()} sticks=${grid.twoStickOn} ${grid.width}x${grid.height} of ${m.heightPixels} (${grid.height * 100 / m.heightPixels}%)\n")
            service.onFinishInputView(true); service.onDestroy() }
        File(out, "sizes.txt").writeText("$rows") }

    @Test fun settings() { assumeTrue(File("build/two-screen").exists())
        for ((n, q) in screens.drop(1)) { RuntimeEnvironment.setQualifiers(q); base.save(context)
            val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(1200)
            for (i in 0..5) runCatching { a.tabsForCheck(i); idle(800); save(a.window.decorView, "settings-$n-$i") }
            a.finish(); idle(200)
            val t = Robolectric.buildActivity(TutorialActivity::class.java).setup().get(); idle(3000); save(t.window.decorView, "tour-$n"); t.finish(); idle(200) } }
}
