package com.example.gridime

/**
 * The look of this keyboard in six characters, to type once in Inlay for Windows: theme, highlight colour and style, key shape, button
 * signs and sound pack. Made on the device from the settings, so nothing is sent anywhere, and the same look always gives the same code.
 *
 * 30 bits: theme 5, colour 8, highlight style 2, key shape 2, button signs 2, highlight motion 2, sound pack 4, check 5. Written in Crockford's
 * 32 signs (no I, L, O or U), so nothing on a TV across the room can be misread; reading takes O as 0, and I and L as 1.
 * The places in the lists are the ones Settings already saves, and new themes, colours and packs go at the end: old codes stay true.
 */
data class LookCode(val theme: Int, val colour: Int, val style: Int, val shape: Int, val buttons: Int, val motion: Int, val pack: Int) {
    private val bits: Int get() = (((((theme shl 8 or colour) shl 2 or style) shl 2 or shape) shl 2 or buttons) shl 2 or motion) shl 4 or pack

    override fun toString(): String { val all = bits shl 5 or check(bits); return (5 downTo 0).joinToString("") { SIGNS[all shr (it * 5) and 31].toString() } }

    companion object {
        private const val SIGNS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        /** Highlight colour: a place in the list, the theme's own, or your own colour (the nearest of 36 hues, 3 strengths and 2 brightnesses). */
        const val MATCH = 16
        private const val OWN = 17

        /** One wrong or two swapped characters never pass for another look. */
        private fun check(bits: Int): Int { var c = 0; for (i in 0..4) { val v = bits shr (i * 5) and 31; c = c xor times(v, i) }; return c }
        /** Times 2 to the [n]th in the field of 32 (x⁵ + x² + 1): every place weighs differently. */
        private fun times(v: Int, n: Int): Int { var x = v; repeat(n + 1) { x = x shl 1; if (x and 32 != 0) x = x xor 37 }; return x }

        private fun own(hue: Int, strength: Int, brightness: Int) =
            OWN + (hue + 5).mod(360) / 10 * 6 + (strength / 34).coerceIn(0, 2) * 2 + (if (brightness >= 50) 1 else 0)

        /** A secret theme and Wallpaper stay here (the page says so): the code carries OLED, in the colour they show. */
        private fun travels(s: KeyboardSettings) = s.toneIndex in 0 until minOf(31, Palette.WALLPAPER)

        fun of(s: KeyboardSettings): LookCode = LookCode(
            theme = if (travels(s)) s.toneIndex else 0,
            colour = when {
                s.tone.ownHighlight != null && s.themeHighlight ->
                    if (travels(s)) MATCH else KeyboardSettings.customFor(s.tone.ownHighlight!!).let { (h, st, b) -> own(h, st, b) }
                s.accentIndex >= 0 -> s.accentIndex
                else -> own(s.customHue, s.customStrength, s.customBrightness)
            },
            style = s.highlightStyle.ordinal, shape = s.keyShape.ordinal, buttons = s.buttonStyle.ordinal, motion = s.motion.ordinal,
            pack = s.soundPack.let { if (it.secret) 0 else it.ordinal })

        /** What was typed, or null when it isn't a code (a slip of the finger). */
        fun read(typed: String): LookCode? {
            val t = typed.uppercase().filter { it.isLetterOrDigit() }.replace('O', '0').replace('I', '1').replace('L', '1')
            if (t.length != 6 || t.any { it !in SIGNS }) return null
            val all = t.fold(0) { n, c -> n shl 5 or SIGNS.indexOf(c) }; val b = all ushr 5
            if (check(b) != all and 31) return null
            return LookCode(b shr 20 and 31, b shr 12 and 255, b shr 10 and 3, b shr 8 and 3, b shr 6 and 3, b shr 4 and 3, b and 15)
        }
    }
}
