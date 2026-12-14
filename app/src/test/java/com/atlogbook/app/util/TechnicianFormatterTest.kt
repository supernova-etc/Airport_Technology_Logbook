package com.atlogbook.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TechnicianFormatterTest {

    @Test
    fun `empty inputs return empty string`() {
        assertEquals("", TechnicianFormatter.format(emptyList(), ""))
        assertEquals("", TechnicianFormatter.format(emptyList(), " ,  "))
    }

    @Test
    fun `single technician has no ampersand`() {
        assertEquals("Arsadi", TechnicianFormatter.format(listOf("Arsadi"), ""))
    }

    @Test
    fun `two technicians joined with ampersand`() {
        assertEquals("Arsadi & Hamid", TechnicianFormatter.format(listOf("Arsadi", "Hamid"), ""))
    }

    @Test
    fun `four technicians joined with commas and final ampersand`() {
        assertEquals(
            "Arsadi, Hamid, Samsul & Caesar",
            TechnicianFormatter.format(listOf("Arsadi", "Hamid", "Samsul"), "Caesar")
        )
    }

    @Test
    fun `deduplicates case insensitively and trims extras`() {
        assertEquals(
            "Arsadi, Hamid & Budi",
            TechnicianFormatter.format(listOf("Arsadi", "Hamid"), "arsadi, Budi")
        )
    }

    @Test
    fun `parses formatted string back into defaults and other text`() {
        val defaults = listOf("Arsadi", "Hamid", "Samsul", "Caesar")
        val (selected, other) = TechnicianFormatter.parse("Arsadi, Hamid & Budi", defaults)
        assertEquals(setOf("Arsadi", "Hamid"), selected)
        assertEquals("Budi", other)
    }
}

