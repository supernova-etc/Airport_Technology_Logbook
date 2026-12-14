package com.atlogbook.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object ImageProcessor {

    private const val MAX_DIMENSION_PX = 1200
    private const val MAX_FILE_SIZE_BYTES = 450 * 1024
    private const val DOCS_DIR_NAME = "dokumentasi"

    data class ProcessedImageResult(
        val file: File,
        val sizeBytes: Int,
        val width: Int,
        val height: Int
    )

    internal fun computeTargetSize(srcWidth: Int, srcHeight: Int, maxDim: Int = MAX_DIMENSION_PX): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0) return 1 to 1
        val maxSide = max(srcWidth, srcHeight)
        if (maxSide <= maxDim) return srcWidth to srcHeight
        val scale = maxDim.toFloat() / maxSide.toFloat()
        val targetW = max(1, (srcWidth * scale).roundToInt())
        val targetH = max(1, (srcHeight * scale).roundToInt())
        return targetW to targetH
    }

    suspend fun processSingleImage(
        context: Context,
        imageUri: Uri
    ): ProcessedImageResult = withContext(Dispatchers.IO) {
        val tempFile = copyUriToTempFile(context, imageUri)
        try {
            val bitmap = decodeSoftwareBitmap(tempFile)
            val flattened = flattenAlphaIfNeeded(bitmap)
            try {
                val finalWidth = flattened.width
                val finalHeight = flattened.height
                val compressedBytes = compressUnderLimit(flattened)

                val outputDir = File(context.filesDir, DOCS_DIR_NAME).apply {
                    if (!exists()) mkdirs()
                }
                val outputFile = File(outputDir, "doc_${System.currentTimeMillis()}.jpg")
                FileOutputStream(outputFile).use { fos ->
                    fos.write(compressedBytes)
                    fos.flush()
                }

                ProcessedImageResult(
                    file = outputFile,
                    sizeBytes = compressedBytes.size,
                    width = finalWidth,
                    height = finalHeight
                )
            } finally {
                if (!flattened.isRecycled) {
                    flattened.recycle()
                }
            }
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun copyUriToTempFile(context: Context, uri: Uri): File {
        val cacheDir = File(context.cacheDir, "image_tmp").apply {
            if (!exists()) mkdirs()
        }
        val tempFile = File.createTempFile("src_", ".img", cacheDir)
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Tidak dapat membuka file gambar dari URI.")
        inputStream.use { input ->
            FileOutputStream(tempFile).use { output ->
                val copied = input.copyTo(output)
                output.flush()
                if (copied <= 0L) {
                    throw IllegalStateException("File gambar kosong (0 byte).")
                }
            }
        }
        return tempFile
    }

    private fun decodeSoftwareBitmap(file: File): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(file)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val (targetW, targetH) = computeTargetSize(info.size.width, info.size.height)
                decoder.setTargetSize(targetW, targetH)
            }
        }

        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("Gagal membaca dimensi gambar.")
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                MAX_DIMENSION_PX,
                MAX_DIMENSION_PX
            )
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            ?: throw IllegalStateException("Gagal mendekode gambar.")

        val oriented = applyExifTransform(decoded, orientation)
        val (targetW, targetH) = computeTargetSize(oriented.width, oriented.height)
        if (oriented.width == targetW && oriented.height == targetH) {
            return oriented
        }
        val scaled = Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
        if (scaled != oriented) {
            oriented.recycle()
        }
        return scaled
    }

    private fun flattenAlphaIfNeeded(bitmap: Bitmap): Bitmap {
        if (!bitmap.hasAlpha()) return bitmap
        val result = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, 0f, 0f, null)
        bitmap.recycle()
        return result
    }

    private fun applyExifTransform(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }

        val transformed = Bitmap.createBitmap(
            bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true
        )
        if (transformed != bitmap) {
            bitmap.recycle()
        }
        return transformed
    }

    private fun calculateInSampleSize(
        width: Int,
        height: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while ((halfHeight / inSampleSize) >= reqHeight &&
                (halfWidth / inSampleSize) >= reqWidth
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun compressUnderLimit(sourceBitmap: Bitmap): ByteArray {
        var currentBitmap = sourceBitmap
        var shouldRecycleCurrent = false

        try {
            for (scaleAttempt in 0..3) {
                var quality = 90
                val baos = ByteArrayOutputStream()
                while (quality >= 25) {
                    baos.reset()
                    currentBitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                    if (baos.size() < MAX_FILE_SIZE_BYTES) {
                        return baos.toByteArray()
                    }
                    quality -= 5
                }

                val nextW = max(240, (currentBitmap.width * 0.8f).roundToInt())
                val nextH = max(240, (currentBitmap.height * 0.8f).roundToInt())
                val scaled = Bitmap.createScaledBitmap(currentBitmap, nextW, nextH, true)
                if (shouldRecycleCurrent && currentBitmap != scaled) {
                    currentBitmap.recycle()
                }
                currentBitmap = scaled
                shouldRecycleCurrent = true
            }

            val finalStream = ByteArrayOutputStream()
            currentBitmap.compress(Bitmap.CompressFormat.JPEG, 25, finalStream)
            return finalStream.toByteArray()
        } finally {
            if (shouldRecycleCurrent && !currentBitmap.isRecycled) {
                currentBitmap.recycle()
            }
        }
    }
}

