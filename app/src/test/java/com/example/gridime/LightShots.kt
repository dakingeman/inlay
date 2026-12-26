package com.example.gridime

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import java.io.File

/** Inlay's light on the real pages, on several screens and in several colours. Touch build/light-shots. */
class LightShots : RealKeyboard() {
    private fun save(v: android.view.View, n: String) { val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File("build/light-shots-out").apply { mkdirs() }.resolve("$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun news(n: String, pages: List<Int>) { for (page in pages) { val w = Robolectric.buildActivity(NewsActivity::class.java, null as android.content.Intent?).create(android.os.Bundle().apply { putInt("page", page) }).start().resume().visible().get(); idle(2600); save(w.window.decorView, "$n-news$page"); w.finish(); idle(100) } }
    @Test fun screens() { assumeTrue(File("build/light-shots").exists())
        for ((n, q) in listOf("odin" to "w833dp-h468dp-land-369dpi", "phone" to "w360dp-h780dp-port-xhdpi", "43" to "w480dp-h312dp-land-xhdpi", "square" to "w620dp-h540dp-land-xhdpi")) { RuntimeEnvironment.setQualifiers(q); base.copy(accentIndex = 0).save(context); news(n, if (n == "odin") (0..7).toList() else listOf(0, 1, 3, 6)) } }
    @Test fun colours() { assumeTrue(File("build/light-shots").exists()); RuntimeEnvironment.setQualifiers("w833dp-h468dp-land-369dpi")
        for (i in Palette.accents.indices) { base.copy(accentIndex = i).save(context); news("c%02d".format(i), listOf(0)) } }
    @Test fun welcome() { assumeTrue(File("build/light-shots").exists()); RuntimeEnvironment.setQualifiers("w833dp-h468dp-land-369dpi"); base.copy(accentIndex = 2).save(context)
        for (page in listOf(0, 2, 4, 6)) { val w = Robolectric.buildActivity(WelcomeActivity::class.java, null as android.content.Intent?).create(android.os.Bundle().apply { putInt("page", page) }).start().resume().visible().get(); if (page > w.pagesForCheck().lastIndex) break; idle(2600); save(w.window.decorView, "w-$page"); w.finish(); idle(100) }
        val v = ButtonSetupView(context).apply { accent = SettingsStyle.accent; layout(0, 0, 1920, 1080) }; save(v, "w-setup")
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(600); a.tabsForCheck(1, null); idle(600)
        SettingsActivity::class.java.getDeclaredMethod("startButtonTest").apply { isAccessible = true }.invoke(a); idle(1500); save(a.window.decorView, "w-test") }
}
