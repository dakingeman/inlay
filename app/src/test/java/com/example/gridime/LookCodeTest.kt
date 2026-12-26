package com.example.gridime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The look code for Inlay for Windows: every look has its own, reads back the same, and a slip never passes for another look. */
class LookCodeTest {
    @Test fun everyLookHasItsOwnCode() { val seen = HashSet<String>()
        for (t in 0..12) for (c in listOf(0, 7, 15, 16, 17, 100, 232)) for (s in 0..3) for (k in 0..2) for (b in 0..2) for (m in 0..2) for (p in 0..8) {
            val l = LookCode(t, c, s, k, b, m, p); val x = l.toString(); assertEquals(6, x.length); assertEquals(l, LookCode.read(x)); assertTrue(seen.add(x)) }
        for (x in seen.take(4000)) for (i in 0..5) for (c in "0123456789ABCDEFGHJKMNPQRSTVWXYZ") if (c != x[i]) assertNull("$x, $c at $i", LookCode.read(x.substring(0, i) + c + x.substring(i + 1)))
        for (x in seen) for (i in 0..4) if (x[i] != x[i + 1]) assertNull("$x swapped at $i", LookCode.read(x.substring(0, i) + x[i + 1] + x[i] + x.substring(i + 2)))
    }
}
