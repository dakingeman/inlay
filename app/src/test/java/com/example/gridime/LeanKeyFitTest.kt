package com.example.gridime

import org.junit.Test
import org.robolectric.annotation.Config

/** The labels half of LeanKeySizeTest, in its own file so the two run side by side. */
class LeanKeyFitTest : LeanKeyScreens() {
    @Test @Config(sdk = [34], qualifiers = "w835dp-h469dp-land-368dpi") fun fitOdinReal() = fit()
    @Test @Config(sdk = [34], qualifiers = "w827dp-h412dp-land-xhdpi") fun fitOdinIdeal() = fit()
    @Test @Config(sdk = [34], qualifiers = "w480dp-h640dp-port-xhdpi") fun fitVerticalNoSticks() = fit()
    @Test @Config(sdk = [34], qualifiers = "w480dp-h640dp-port-xhdpi") fun fitVerticalSticks() = fit(sticks = true)
    @Test @Config(sdk = [34], qualifiers = "w480dp-h312dp-land-xhdpi") fun fitSmall43() = fit()
    @Test @Config(sdk = [34], qualifiers = "w620dp-h540dp-land-xhdpi") fun fitNearSquare() = fit()
    @Test @Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi") fun fitPhoneSideways() = fit()
    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi") fun fitPhoneUpright() = fit()
    @Test @Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi") fun fitTv() = fit(tv = true)
}
