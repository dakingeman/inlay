package com.example.gridime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A handheld's own extra screen is not a TV; a connected TV or monitor is. */
class ExternalDisplayTest {
    private val builtIn = "Tela integrada"

    @Test fun aDualScreenHandheldsPanelsAreNotATv() {
        // Ayaneo Pocket DS: both panels are presentation displays and share the main display's name
        assertFalse(ExternalDisplay.isPresent(builtIn, listOf(builtIn, builtIn)))
    }

    @Test fun aTvNextToTheBuiltInPanelsIsATv() {
        assertTrue(ExternalDisplay.isPresent(builtIn, listOf(builtIn, builtIn, "Tela HDMI")))
    }

    @Test fun aSingleTvIsATv() {
        assertTrue(ExternalDisplay.isPresent(builtIn, listOf("Tela HDMI")))
    }

    @Test fun noPresentationDisplayIsNoTv() {
        assertFalse(ExternalDisplay.isPresent(builtIn, emptyList()))
    }

    @Test fun anUnnamedMainDisplayStillSeesADifferentlyNamedTv() {
        assertTrue(ExternalDisplay.isPresent(null, listOf("Tela HDMI")))
    }
}
