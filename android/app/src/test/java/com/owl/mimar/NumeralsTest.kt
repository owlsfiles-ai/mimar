// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test

/** الأرقام: غربية أصلًا، وشرقية باختيار صريح من الإعدادات فقط. */
class NumeralsTest {
    @Test fun defaultWestern() {
        assertEquals(Numerals.WESTERN, Numerals.resolve(null))
        assertEquals(Numerals.WESTERN, Numerals.resolve("junk"))
        assertEquals(Numerals.EASTERN, Numerals.resolve("eastern"))
    }
    @Test fun convertBothWays() {
        Numerals.eastern = false
        assertEquals("1234567890", Numerals.apply("1234567890"))
        assertEquals("1234567890", Numerals.apply("١٢٣٤٥٦٧٨٩٠"))
        assertEquals("123", Numerals.apply("۱۲۳")) // فارسية/أردية تعود غربية
        Numerals.eastern = true
        assertEquals("١٢٣٤٥٦٧٨٩٠", Numerals.apply("1234567890"))
        assertEquals("X ١٠.٥, Y -٣", Numerals.apply("X 10.5, Y -3"))
        Numerals.eastern = false
    }
    @Test fun fmtStaysWesternForFiles() {
        // fmt تُستخدم في التسلسل والملفات: غربية دائمًا مهما كان العرض
        Numerals.eastern = true
        assertEquals("10.5", fmt(10.5))
        Numerals.eastern = false
    }
}
