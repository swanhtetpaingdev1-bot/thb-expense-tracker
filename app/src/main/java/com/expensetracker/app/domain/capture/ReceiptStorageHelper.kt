package com.expensetracker.app.domain.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Manages receipt photos in app-private `filesDir/receipts/` (persisted across cache clears)
 * with EXIF orientation normalization, downscaling (~1600px max dimension), JPEG compression,
 * and automatic `camera_staging/` cleanup.
 */
object ReceiptStorageHelper {
    private const val RECEIPTS_DIR = "receipts"
    private const val CAMERA_STAGING_DIR = "camera_staging"
    private const val MAX_DIMENSION_PX = 1600
    private const val JPEG_QUALITY = 82

    fun receiptsDir(context: Context): File =
        File(context.filesDir, RECEIPTS_DIR).apply { mkdirs() }

    private fun cameraStagingDir(context: Context): File =
        File(context.cacheDir, CAMERA_STAGING_DIR).apply { mkdirs() }

    /**
     * Creates a temporary camera capture target in `cacheDir/camera_staging/` and its FileProvider URI.
     */
    fun createCameraCaptureTarget(context: Context): Pair<File, Uri> {
        val dir = cameraStagingDir(context)
        val file = File(dir, "cam_${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return file to uri
    }

    /**
     * Copies, EXIF-orients, downscales (max 1600px), and compresses [sourceUri] into
     * app-private `filesDir/receipts/rcpt_<uuid>.jpg`. Returns the relative filename only.
     */
    suspend fun importAndCompressReceipt(
        context: Context,
        sourceUri: Uri,
        tempCameraFileToDelete: File? = null,
    ): Result<String> = runCatching {
        withContext(Dispatchers.IO) {
            val orientation = readExifOrientation(context, sourceUri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            } ?: error("Unable to open image stream")

            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Selected file is not a valid image" }

            val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION_PX)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: error("Failed to decode receipt image")

            val oriented = applyExifOrientation(decoded, orientation)
            if (oriented !== decoded) decoded.recycle()

            val finalBitmap = scaleDownIfNeeded(oriented, MAX_DIMENSION_PX)
            if (finalBitmap !== oriented) oriented.recycle()

            val fileName = "rcpt_${UUID.randomUUID().toString().replace("-", "").take(16)}.jpg"
            val destFile = File(receiptsDir(context), fileName)
            try {
                FileOutputStream(destFile).use { out ->
                    if (!finalBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
                        error("Failed to compress receipt image")
                    }
                }
            } finally {
                finalBitmap.recycle()
                tempCameraFileToDelete?.let { runCatching { it.delete() } }
                cleanupCameraStaging(context)
            }
            fileName
        }
    }

    /**
     * Resolves a stored relative receipt filename to an existing file in `filesDir/receipts/`.
     * Returns null if [relativePath] is null/blank, invalid, or missing on disk (e.g. after JSON restore on a new phone).
     */
    fun resolveReceiptFile(context: Context, relativePath: String?): File? {
        val clean = relativePath?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (clean.contains("/") || clean.contains("\\") || clean.contains("..")) return null
        val file = File(receiptsDir(context), clean)
        return if (file.exists() && file.isFile) file else null
    }

    fun deleteReceiptFile(context: Context, relativePath: String?) {
        val file = resolveReceiptFile(context, relativePath) ?: return
        runCatching { file.delete() }
    }

    fun cleanupCameraStaging(context: Context) {
        val dir = File(context.cacheDir, CAMERA_STAGING_DIR)
        if (!dir.exists()) return
        dir.listFiles()?.forEach { f -> runCatching { f.delete() } }
    }

    private fun readExifOrientation(context: Context, uri: Uri): Int = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val largest = max(width, height)
        while ((largest / (sample * 2)) >= maxDim) {
            sample *= 2
        }
        return sample
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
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
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val w = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}
