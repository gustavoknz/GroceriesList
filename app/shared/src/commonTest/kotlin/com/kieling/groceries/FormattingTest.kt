package com.kieling.groceries

import com.kieling.groceries.presentation.model.formatUserInitials
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FormattingTest {
    @Test
    fun testFormatUserInitialsFirstAndLastName() {
        assertEquals("GK", formatUserInitials("Gustavo Kieling"))
        assertEquals("GK", formatUserInitials("Gustavo Silva Kieling"))
    }

    @Test
    fun testFormatUserInitialsFirstNameOnly() {
        assertEquals("Gu", formatUserInitials("Gustavo"))
        assertEquals("Ma", formatUserInitials("Maria"))
        assertEquals("A", formatUserInitials("A"))
    }

    @Test
    fun testFormatUserInitialsBlank() {
        assertEquals("", formatUserInitials(""))
        assertEquals("", formatUserInitials("   "))
    }

    @Test
    fun testFormatDate() {
        val formatted = formatDate(1772323200000L)
        assertTrue(formatted.contains("/"))
    }

    @Test
    fun testStripAccents() {
        assertEquals("maca", "maçã".stripAccents())
        assertEquals("pao", "pão".stripAccents())
        assertEquals("cafe", "café".stripAccents())
        assertEquals("Acougue", "Açougue".stripAccents())
        assertEquals("A", "Á".stripAccents())
    }
}
