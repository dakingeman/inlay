package com.example.gridime

import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The device pictures come out of a pipeline (build.sh: kitgen.js, kit2android.py, geo.js, room.py). If a step is
 * skipped, the pictures still show but nothing lights properly: no press ring, no moving sticks.
 * This checks every picture's data is complete, so a skipped step fails the build instead of shipping.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceAssetsTest {
    private val dir = File("src/main/assets/devices")

    /** A traced outline is hundreds of tiny pieces, and showed as small bends on a big picture (Emre, 26 Dec 2026): smooth-outlines.py makes it one calm line. */
    @Test fun theTracedOutlinesAreCalm() { for (n in listOf("controller-xbox", "controller-switch", "wide-xbox", "wide-ps", "wide-switch")) { val d = Regex(" d=\"([^\"]+)\"").findAll(File(dir, "$n.svg").readText()).map { it.groupValues[1] }.maxByOrNull { it.length }!!
        val v = Regex("-?[0-9.]+").findAll(d).map { it.value.toFloat() }.toList(); val p = (0 until (v.size - 2) / 6).map { v[6 + it * 6] to v[7 + it * 6] }; assertTrue("$n: still in ${p.size} pieces (run smooth-outlines.py)", p.size in 100..269)
        val turn = p.indices.map { i -> val a = p[(i + p.size - 1) % p.size]; val b = p[i]; val c = p[(i + 1) % p.size]; val t = Math.toDegrees((kotlin.math.atan2(c.second - b.second, c.first - b.first) - kotlin.math.atan2(b.second - a.second, b.first - a.first)).toDouble()); (t + 540) % 360 - 180 }
        val jump = turn.indices.maxOf { kotlin.math.abs(turn[it] - turn[(it + 1) % turn.size]) }; assertTrue("$n: the line bends by $jump degrees more from one piece to the next", jump < 12) } }

    @Test fun everyPictureHasItsMeasurements() {
        val files = dir.listFiles { f -> f.name.endsWith(".json") }!!.sortedBy { it.name }
        assertTrue("no device pictures found in $dir", files.size >= 13)
        val problems = mutableListOf<String>()
        for (f in files) {
            val css = JSONObject(f.readText())
            val geo = css.optJSONObject("_geo")
            if (geo == null) { problems += "${f.name}: no _geo (run geo.js)"; continue }
            for (key in css.keys()) {
                if (key.startsWith("_")) continue
                val g = geo.optJSONObject(key)
                if (g == null) { problems += "${f.name}: $key can light but has no measurements"; continue }
                if (g.optDouble("w", 0.0) <= 0 || g.optDouble("h", 0.0) <= 0) problems += "${f.name}: $key has no size"
                val isArm = key in setOf("Dup", "Ddown", "Dleft", "Dright")
                if (!isArm && !g.has("ring")) problems += "${f.name}: $key has no press ring"
                if ((key == "LS" || key == "RS") && !g.has("stick")) problems += "${f.name}: $key has no stick data"
                if (!g.has("stick") && !g.has("room")) problems += "${f.name}: $key has no room measured (run room.py)"
            }
            // a colour the kit couldn't find (a missing token) shows up as "undefined" or "NaN": never ship that
            val svgText = File(dir, f.name.replace(".json", ".svg")).takeIf { it.exists() }?.readText().orEmpty()
            for (bad in listOf("undefined", "NaN", "null")) if (bad in svgText || "\"$bad\"" in f.readText() || ":$bad" in f.readText()) problems += "${f.name}: contains $bad (a colour or size the kit couldn't find)"
            // every picture file has its drawing next to it
            if (!File(dir, f.name.replace(".json", ".svg")).exists()) problems += "${f.name}: no matching .svg"
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
