package dev.nguekwang.vnitas

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageCodesTest {
    @Test
    fun findsAQrCodeAndABarcodeOnOnePage() {
        val page = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        draw(page, BarcodeFormat.QR_CODE, "https://example.com/a?b=1", 400, 400, 60, 60)
        draw(page, BarcodeFormat.CODE_128, "4901234567894", 600, 200, 540, 600)
        val file = File.createTempFile("page", ".png")
        file.outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val items = PageCodes.codes(ApplicationProvider.getApplicationContext(), Uri.fromFile(file))

        assertEquals(
            setOf(
                PageItem(PageItem.Kind.QR, "https://example.com/a?b=1"),
                PageItem(PageItem.Kind.BARCODE, "4901234567894"),
            ),
            items.toSet(),
        )
        assertEquals("https://example.com/a?b=1", items.first { it.kind == PageItem.Kind.QR }.open.toString())
        assertNull(items.first { it.kind == PageItem.Kind.BARCODE }.open)
    }

    @Test
    fun findsWebAddressesInText() {
        val text = "詳しくは https://example.co.jp/news/1. をご覧ください\n" +
            "www.example.com\n" +
            "shop.example.jp/items?id=3、\n" +
            "合計 1.5 kg file.txt example.com No. 123"
        assertEquals(
            listOf("https://example.co.jp/news/1", "www.example.com", "shop.example.jp/items?id=3"),
            PageCodes.links(text),
        )
    }

    @Test
    fun opensWithHttpsWhenNoSchemeIsWritten() {
        assertEquals("https://www.example.com", PageCodes.webAddress("www.example.com").toString())
        assertEquals("http://example.com", PageCodes.webAddress("http://example.com").toString())
        assertNull(PageCodes.webAddress("example.com"))
        assertNull(PageCodes.webAddress("WIFI:S:home;T:WPA;P:pass;;"))
    }

    @Test
    fun textKeepsCodesAfterAnEmptyLine() {
        val codes = listOf(PageItem(PageItem.Kind.QR, "abc"), PageItem(PageItem.Kind.BARCODE, "123"))
        assertEquals("本文\n\nabc\n123", DocumentReader.withCodes("本文", codes))
        assertEquals("abc\n123", DocumentReader.withCodes("", codes))
        assertEquals("本文", DocumentReader.withCodes("本文", emptyList()))
    }

    private fun draw(page: Bitmap, format: BarcodeFormat, text: String, w: Int, h: Int, left: Int, top: Int) {
        val matrix = MultiFormatWriter().encode(text, format, w, h)
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            if (matrix[x, y]) page.setPixel(left + x, top + y, Color.BLACK)
        }
    }
}
