package dev.nguekwang.vnitas

import org.junit.Assert.assertEquals
import org.junit.Test

/** The preview box has the photo's shape and is as large as fits. */
class RatioFrameTest {
    @Test
    fun boxFitsTheShapeInsideTheArea() {
        assertEquals(1080 to 1440, RatioFrame.box(1080, 1600, Ratio.TALL))
        assertEquals(1080 to 1080, RatioFrame.box(1080, 1600, Ratio.SQUARE))
        // 9:16 is taller than the area, so the height decides.
        assertEquals(900 to 1600, RatioFrame.box(1080, 1600, Ratio.WIDE))
        assertEquals(1080 to 1600, RatioFrame.box(1080, 1600, null))
    }

    @Test
    fun theButtonGoesRoundAllShapes() {
        assertEquals(Ratio.WIDE, Ratio.TALL.next)
        assertEquals(Ratio.SQUARE, Ratio.WIDE.next)
        assertEquals(Ratio.TALL, Ratio.SQUARE.next)
        assertEquals(Ratio.TALL, Ratio.of(null))
        assertEquals(Ratio.SQUARE, Ratio.of("SQUARE"))
    }
}
