/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import android.graphics.Bitmap
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceGray
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java8.nio.file.Path
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.provider.common.newInputStream
import me.zhanghai.android.files.provider.linux.isLinuxPath
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.DeflaterOutputStream

/** [path] needs a password, or another one than was given. */
class PdfPasswordException(val path: Path, val wasWrong: Boolean) : IOException()

/** A picture for one page; [isBlackAndWhite] stores it with one bit for each pixel. */
class PdfPicture(val bitmap: Bitmap, val quality: Int, val isBlackAndWhite: Boolean = false)

/** Everything is buffered in temporary files rather than in memory. */
object PdfTools {
    @Throws(IOException::class)
    fun merge(
        paths: List<Path>,
        passwords: Map<Path, String>,
        folder: Path,
        name: String,
        progress: ToolProgress
    ): Path {
        // They have to stay open until the result is written.
        val sources = mutableListOf<PDDocument>()
        val destination = newDocument()
        try {
            val merger = PDFMergerUtility()
            merger.setIgnoreAcroFormErrors(true)
            paths.forEachIndexed { index, path ->
                progress.check()
                val source = open(path, passwords[path], progress)
                sources += source
                merger.appendDocument(destination, source)
                progress.report(index + 1, paths.size + 1)
            }
            return ToolOutput.write(folder, name, progress) { destination.save(it) }
        } finally {
            destination.closeSafe()
            sources.forEach { it.closeSafe() }
        }
    }

    /** [render] makes the picture of a page; only one is in memory at a time. */
    @Throws(IOException::class)
    fun create(
        count: Int,
        size: PageSize,
        folder: Path,
        name: String,
        progress: ToolProgress,
        render: (Int) -> PdfPicture
    ): Path {
        val document = newDocument()
        try {
            for (index in 0 until count) {
                progress.check()
                val picture = render(index)
                try {
                    addPage(document, picture, size)
                } finally {
                    picture.bitmap.recycle()
                }
                progress.report(index + 1, count + 1)
            }
            return ToolOutput.write(folder, name, progress) { document.save(it) }
        } finally {
            document.closeSafe()
        }
    }

    private fun addPage(document: PDDocument, picture: PdfPicture, size: PageSize) {
        val bitmap = picture.bitmap
        val image = if (picture.isBlackAndWhite) {
            createBlackAndWhite(document, bitmap)
        } else {
            createJpeg(document, bitmap, picture.quality)
        }
        val placement = ImageMath.place(bitmap.width, bitmap.height, size)
        val page = PDPage(PDRectangle(placement.pageWidth, placement.pageHeight))
        document.addPage(page)
        PDPageContentStream(document, page).use {
            it.drawImage(image, placement.x, placement.y, placement.width, placement.height)
        }
    }

    /** By way of a file, as the JPEG of a large photo is too much for the heap. */
    private fun createJpeg(document: PDDocument, bitmap: Bitmap, quality: Int): PDImageXObject {
        val file = File.createTempFile("page", ".jpg", ToolCache.directory("pdf"))
        try {
            file.outputStream().use {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it)) {
                    throw IOException("Cannot compress the picture")
                }
            }
            return file.inputStream().use {
                PDImageXObject(
                    document, it, COSName.DCT_DECODE, bitmap.width, bitmap.height, 8,
                    PDDeviceRGB.INSTANCE
                )
            }
        } finally {
            file.delete()
        }
    }

    private fun createBlackAndWhite(document: PDDocument, bitmap: Bitmap): PDImageXObject {
        val width = bitmap.width
        val pixels = IntArray(width)
        val row = ByteArray((width + 7) / 8)
        val output = ByteArrayOutputStream()
        DeflaterOutputStream(output).use { deflater ->
            for (y in 0 until bitmap.height) {
                bitmap.getPixels(pixels, 0, width, 0, y, width, 1)
                ScanTone.packBits(pixels, row)
                deflater.write(row)
            }
        }
        return PDImageXObject(
            document, ByteArrayInputStream(output.toByteArray()), COSName.FLATE_DECODE, width,
            bitmap.height, 1, PDDeviceGray.INSTANCE
        )
    }

    private fun open(path: Path, password: String?, progress: ToolProgress): PDDocument {
        PDFBoxResourceLoader.init(application)
        val file = if (path.isLinuxPath) path.toFile().takeIf { it.canRead() } else null
        val document = try {
            if (file != null) {
                PDDocument.load(file, password.orEmpty(), newMemorySetting())
            } else {
                path.newInputStream().use {
                    PDDocument.load(
                        CancellableInputStream(it, progress), password.orEmpty(),
                        newMemorySetting()
                    )
                }
            }
        } catch (e: InvalidPasswordException) {
            throw PdfPasswordException(path, password != null)
        }
        // Some open for anyone but may only be changed by those who know the password.
        if (password == null && document.isEncrypted &&
            !document.currentAccessPermission.isOwnerPermission) {
            document.closeSafe()
            throw PdfPasswordException(path, false)
        }
        return document
    }

    private fun newDocument(): PDDocument {
        PDFBoxResourceLoader.init(application)
        return PDDocument(newMemorySetting())
    }

    private fun newMemorySetting(): MemoryUsageSetting =
        MemoryUsageSetting.setupTempFileOnly().setTempDir(ToolCache.directory("pdf"))

    private fun PDDocument.closeSafe() {
        try {
            close()
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }
}
