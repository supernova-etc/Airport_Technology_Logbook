package com.atlogbook.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageProcessorTest {

    @Test
    fun `keeps dimensions when already within 1200px`() {
        assertEquals(800 to 600, ImageProcessor.computeTargetSize(800, 600))
        assertEquals(1200 to 900, ImageProcessor.computeTargetSize(1200, 900))
    }

    @Test
    fun `scales landscape image proportionally to max 1200px`() {
        assertEquals(1200 to 900, ImageProcessor.computeTargetSize(4000, 3000))
    }

    @Test
    fun `scales portrait image proportionally to max 1200px`() {
        assertEquals(900 to 1200, ImageProcessor.computeTargetSize(3000, 4000))
    }
}

