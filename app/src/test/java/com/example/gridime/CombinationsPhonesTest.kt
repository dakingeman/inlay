package com.example.gridime

import org.junit.Test
import org.robolectric.annotation.Config

/** The phones of CombinationsTest, in their own file so the two run side by side. */
class CombinationsPhonesTest : Combinations() {
    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi") fun phoneUpright() = run()
    @Test @Config(sdk = [34], qualifiers = "w360dp-h640dp-port-xxhdpi") fun smallPhone() = run()
}
