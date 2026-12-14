package com.walkon.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume

object PlayerAvatarHelper {

    fun createTempCameraUri(context: Context): Pair<Uri, File> {
        val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(cameraDir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return uri to file
    }

    suspend fun processAndSaveAvatar(context: Context, sourceUri: Uri): String = withContext(Dispatchers.IO) {
        val decodedBitmap = decodeDownscaledBitmap(context, sourceUri, maxDimension = 512)
        val degrees = getRotationDegrees(context, sourceUri)
        val rotatedBitmap = if (degrees != 0f) {
            val matrix = Matrix().apply { postRotate(degrees) }
            Bitmap.createBitmap(decodedBitmap, 0, 0, decodedBitmap.width, decodedBitmap.height, matrix, true)
        } else {
            decodedBitmap
        }

        val foregroundBitmap = try {
            val options = SubjectSegmenterOptions.Builder()
                .enableForegroundBitmap()
                .build()
            val segmenter = SubjectSegmentation.getClient(options)
            val inputImage = InputImage.fromBitmap(rotatedBitmap, 0)

            val resultBitmap = suspendCancellableCoroutine<Bitmap?> { continuation ->
                segmenter.process(inputImage)
                    .addOnSuccessListener { result ->
                        if (continuation.isActive) {
                            continuation.resume(result.foregroundBitmap)
                        }
                    }
                    .addOnFailureListener {
                        if (continuation.isActive) {
                            continuation.resume(null)
                        }
                    }
            }
            try {
                segmenter.close()
            } catch (_: Exception) {
            }
            resultBitmap
        } catch (_: Exception) {
            null
        }

        val finalBitmap = foregroundBitmap ?: rotatedBitmap

        val avatarDir = File(context.filesDir, "profile_avatars").apply { mkdirs() }
        val outputFile = File(avatarDir, "avatar_${UUID.randomUUID()}.webp")

        outputFile.outputStream().use { out ->
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }
            finalBitmap.compress(format, 90, out)
        }

        outputFile.absolutePath
    }

    fun deleteAvatarFile(avatarPath: String?) {
        if (!avatarPath.isNullOrBlank()) {
            val file = File(avatarPath)
            if (file.exists()) {
                file.delete()
            }
        }
    }

    private fun decodeDownscaledBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        }
        val originalWidth = options.outWidth
        val originalHeight = options.outHeight
        if (originalWidth <= 0 || originalHeight <= 0) {
            error("Ungültige Bilddimensionen für URI: $uri")
        }

        var inSampleSize = 1
        val maxEdge = maxOf(originalWidth, originalHeight)
        if (maxEdge > maxDimension) {
            val halfWidth = originalWidth / 2
            val halfHeight = originalHeight / 2
            while ((halfWidth / inSampleSize) >= maxDimension || (halfHeight / inSampleSize) >= maxDimension) {
                inSampleSize *= 2
            }
        }

        val decodeOptions = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
        }

        val decodedBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: error("Bild konnte nicht dekodiert werden: $uri")

        val currentMaxEdge = maxOf(decodedBitmap.width, decodedBitmap.height)
        return if (currentMaxEdge > maxDimension) {
            val scale = maxDimension.toFloat() / currentMaxEdge.toFloat()
            val newWidth = (decodedBitmap.width * scale).toInt()
            val newHeight = (decodedBitmap.height * scale).toInt()
            Bitmap.createScaledBitmap(decodedBitmap, newWidth, newHeight, true)
        } else {
            decodedBitmap
        }
    }

    private fun getRotationDegrees(context: Context, uri: Uri): Float {
        val inputStream = context.contentResolver.openInputStream(uri) ?: return 0f
        return try {
            val exif = ExifInterface(inputStream)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (_: Exception) {
            0f
        } finally {
            try {
                inputStream.close()
            } catch (_: Exception) {
            }
        }
    }
}
