package com.example.gridime

import org.junit.Test

/** The other devices of DemoTruthTest, in their own file so the two run side by side. */
class DemoTruthDevicesTest : DemoTruth() {
    @Test fun otherDevices() = check(listOf(Triple(PictureChoice.VERTICAL, ButtonStyle.SWITCH, false), Triple(PictureChoice.VERTICAL, ButtonStyle.XBOX, true),
        Triple(PictureChoice.CONTROLLER, ButtonStyle.PLAYSTATION, false), Triple(PictureChoice.REMOTE, ButtonStyle.XBOX, false)))
}
