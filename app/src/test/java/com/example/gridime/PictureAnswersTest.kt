package com.example.gridime

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test
/** The device picture always answers to the row you're on: every row beside it, for every controller, says what it shows or why it shows nothing. */
class PictureAnswersTest : SettingsWalk() {
  @Test fun everyRowHasAnAnswer() { val bad = mutableListOf<String>(); val quiet = sortedSetOf<String>(); var n = 0
    val vertical = PictureChoice.entries.first { it.label.contains("ertical") }
    val looks = listOf("handheld" to base, "controller" to base.copy(picture = PictureChoice.CONTROLLER), "two screens" to base.copy(picture = PictureChoice.TWO_SCREENS), "vertical" to base.copy(picture = vertical), "vertical sticks" to base.copy(picture = vertical, verticalSticks = true), "remote" to base.copy(picture = PictureChoice.REMOTE),
      "two sticks" to base.copy(split = true, twoStick = true), "stick off" to base.copy(rightStick = false), "hints off" to base.copy(showHints = false), "hints few" to base.copy(comboHints = false))
    for ((name, s) in looks) { val a = open(s); val doors = f<List<SettingRow>>(a, "focusableRows").let { a.tabsForCheck(1, null); idle(300); listOf(null) + rows(a).filter { it.javaClass.simpleName == "DoorRow" }.map { it.rowTitle } }
      for (d in doors) { a.tabsForCheck(1, d); idle(300); val p = f<DevicePictureView>(a, "guidePicture")
        for (i in rows(a).indices) { val r = rows(a)[i]; r.requestFocusFromTouch(); idle(40); n++; val at = "$name > ${d ?: "Buttons"} > ${r.rowTitle}"
          val says = r.onPicture?.invoke(); if (says == null) { bad += "$at: nobody said"; continue }
          if (!says.answers) { if (says.because == null) bad += "$at: empty, no reason" else quiet += "${r.rowTitle}: ${says.because}"; continue }
          // and what it names is really on this picture (a lit part that isn't there would be an empty picture after all)
          val geo = p.geoForTest()!!; val names = (says.lit + says.ring).map { if (p.kind == DeviceKind.REMOTE) DevicePicture.onRemote(it) ?: it else it }
          if (names.none { geo.has(it) }) bad += "$at: $names not on the picture"
          if (p.held != says.lit || p.hinted != says.ring) bad += "$at: shows ${p.held}, should ${says.lit}" } }
      a.finish(); idle(50) }
    println("$n rows; nothing to show on:\n" + quiet.joinToString("\n")); assertTrue(bad.joinToString("\n"), bad.isEmpty()) } }
