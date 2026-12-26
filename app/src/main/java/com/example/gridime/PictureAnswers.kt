package com.example.gridime

/**
 * The device picture in Settings always answers to the row you're on (Emre, 26 Dec 2026: "it should always correspond to
 * something"). Every row that can sit beside it says what the picture shows for it, or why it shows nothing: PictureAnswersTest
 * walks every row with every controller and fails on one that says neither.
 *
 * [lit]: this button does it. [ring]: about these buttons, none of them pressed (the soft ring). [demo]: acted out on the
 * pictured screen, at the speed you chose. [because]: nothing to show, and why.
 */
class OnPicture(val lit: Set<String> = emptySet(), val ring: Set<String> = emptySet(), val holding: Set<String> = emptySet(),
    val sway: Map<String, Boolean> = emptyMap(), val demo: ScreenDemo? = null, val because: String? = null) {
    val answers get() = lit.isNotEmpty() || ring.isNotEmpty() || demo != null

    companion object {
        val FACES = setOf("A", "B", "X", "Y")
        val ARROWS = setOf("Dup", "Ddown", "Dleft", "Dright")
        val STICKS = setOf("LS", "RS")
        val ALL = FACES + setOf("LB", "RB", "LT", "RT", "SELECT", "START", "LS", "RS")
        fun hint(buttons: String) = OnPicture(DevicePicture.keysIn(buttons), holding = DevicePicture.holdKeysIn(buttons), sway = DevicePicture.swayIn(buttons))
        /** Nothing to light: the picture itself (or its words) is the answer, or this one hasn't got the part. */
        fun nothing(because: String) = OnPicture(because = because)
    }
}
