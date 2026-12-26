package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import java.io.File

/** A last look at the new pages before a test build. Touch build/lab-look. */
class LabLookShots : RealKeyboard() {
    private fun save(v: android.view.View, n: String) { val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File("build/lab-look-out").apply { mkdirs() }.resolve("$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    @Test fun look() { assumeTrue(File("build/lab-look").exists())
        for ((n, q) in listOf("square" to "w620dp-h540dp-land-xhdpi", "odin" to "w833dp-h421dp-land-369dpi", "thor" to "w538dp-h444dp-land-369dpi")) { RuntimeEnvironment.setQualifiers(q); base.copy(picture = PictureChoice.TWO_SCREENS).save(context)
            val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(900)
            for ((i, d) in listOf(0 to null, 1 to null, 1 to ButtonRoles.ROW, 1 to "Your controller", 5 to null, 5 to "About Inlay", 5 to "Inlay for Windows")) { a.tabsForCheck(i, d); idle(900); save(a.window.decorView, "$n-$i-${d ?: "tab"}")
                if (d == "About Inlay") { val s = SettingsActivity::class.java.getDeclaredField("scroll").apply { isAccessible = true }.get(a) as android.widget.ScrollView; s.scrollTo(0, s.getChildAt(0).height / 2); idle(300); save(a.window.decorView, "$n-about2") } }
            a.finish(); idle(200)
            for (page in 0..9) { val w = Robolectric.buildActivity(NewsActivity::class.java, null as android.content.Intent?).create(android.os.Bundle().apply { putInt("page", page) }).start().resume().visible().get(); if (page > w.pagesForCheck().lastIndex) break; idle(2600); save(w.window.decorView, "$n-news$page"); w.finish(); idle(100) } } }
}
