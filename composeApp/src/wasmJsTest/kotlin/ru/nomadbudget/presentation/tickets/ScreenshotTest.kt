package ru.nomadbudget.presentation.tickets

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ScreenshotTest {

    private fun solid(width: Int, height: Int): ImageBitmap {
        val bitmap = ImageBitmap(width, height)
        Canvas(bitmap).drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { color = Color(0xFF3366CC) })
        return bitmap
    }

    @Test
    fun fitToShrinksTheLongSideAndKeepsTheAspect() {
        val fitted = fitTo(solid(1290, 2796))
        assertEquals(MAX_CAPTURE_SIDE, max(fitted.width, fitted.height))
        assertTrue(fitted.height > fitted.width, "портретный снимок остался портретным")
    }

    @Test
    fun fitToKeepsImagesThatAlreadyFit() {
        val small = solid(320, 480)
        assertSame(small, fitTo(small))
    }

    @Test
    fun pngWithinLimitReturnsPngUnderTheLimit() {
        val png = assertNotNull(pngWithinLimit(solid(800, 1280)))
        assertTrue(png.size <= MAX_SCREENSHOT_BYTES, "png больше лимита: ${png.size}")
        assertEquals('P'.code.toByte(), png[1])
        assertEquals('N'.code.toByte(), png[2])
    }

    @Test
    fun pngWithinLimitGivesUpWhenTheLimitCannotBeMet() {
        assertNull(pngWithinLimit(solid(400, 640), limit = 1), "недостижимый лимит не должен кодировать бесконечно")
    }
}
