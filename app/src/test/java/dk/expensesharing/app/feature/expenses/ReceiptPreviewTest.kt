package dk.expensesharing.app.feature.expenses

import org.junit.Assert.assertEquals
import org.junit.Test

class ReceiptPreviewTest {
    @Test
    fun `small images are not shrunk`() {
        assertEquals(1, ReceiptPreview.sampleSize(200, 100, 256))
        assertEquals(1, ReceiptPreview.sampleSize(256, 256, 256))
        assertEquals(1, ReceiptPreview.sampleSize(511, 300, 256))
    }

    @Test
    fun `large photos are shrunk by a power of two but stay at least the preview size`() {
        // 4000 / 8 = 500 >= 256, 4000 / 16 = 250 < 256.
        assertEquals(8, ReceiptPreview.sampleSize(4000, 3000, 256))
        // Portrait: the longest side counts.
        assertEquals(8, ReceiptPreview.sampleSize(3000, 4000, 256))
        assertEquals(2, ReceiptPreview.sampleSize(512, 100, 256))
    }

    @Test
    fun `unknown sizes are decoded as they are`() {
        assertEquals(1, ReceiptPreview.sampleSize(-1, -1, 256))
        assertEquals(1, ReceiptPreview.sampleSize(0, 0, 256))
        assertEquals(1, ReceiptPreview.sampleSize(4000, 3000, 0))
    }
}
