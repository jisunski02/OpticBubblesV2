package dev.jaysonguillen.opticbubbles

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.jaysonguillen.opticbubbles.sheet.AnswerSheetPdf
import dev.jaysonguillen.opticbubbles.sheet.SheetHeader
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import dev.jaysonguillen.opticbubbles.ui.SheetPreviewer
import java.io.File

/** Draws the real PDF, so the preview can't drift from what gets printed. */
class AndroidSheetPreviewer(private val context: Context) : SheetPreviewer {

    @Synchronized
    override fun render(spec: SheetSpec, header: SheetHeader, shaded: Map<Int, Set<Int>>): List<ImageBitmap> {
        val file = File(context.cacheDir, "preview.pdf")
        try {
            file.outputStream().use { AnswerSheetPdf.write(SheetLayout.build(spec), it, header, shaded) }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    List(renderer.pageCount) { i ->
                        renderer.openPage(i).use { page ->
                            val bitmap = Bitmap.createBitmap(WIDTH_PX, WIDTH_PX * page.height / page.width, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap.asImageBitmap()
                        }
                    }
                }
            }
        } finally {
            file.delete()
        }
    }

    private companion object {
        /** About 180 dpi on A4: small print stays readable when zoomed in. */
        const val WIDTH_PX = 1500
    }
}
