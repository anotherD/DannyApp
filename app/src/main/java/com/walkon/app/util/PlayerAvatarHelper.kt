package com.walkon.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.ceil

object PlayerAvatarHelper {

    private const val TAG = "PlayerAvatarHelper"
    private const val TARGET_AVATAR_WIDTH = 432
    private const val TARGET_AVATAR_HEIGHT = 600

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

    /**
     * Skaliert und dreht das gewählte Bild, entfernt nach Möglichkeit den Hintergrund über
     * ML Kit Subject Segmentation und speichert das Ergebnis verlustfrei als PNG.
     */
    suspend fun processAndSaveAvatar(context: Context, sourceUri: Uri): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        val preScaleMaxDimension = maxOf(TARGET_AVATAR_WIDTH, TARGET_AVATAR_HEIGHT) * 2
        val decodedBitmap = decodeDownscaledBitmap(context, sourceUri, maxDimension = preScaleMaxDimension)
        val degrees = getRotationDegrees(context, sourceUri)
        val rotatedBitmap = if (degrees != 0f) {
            val matrix = Matrix().apply { postRotate(degrees) }
            Bitmap.createBitmap(decodedBitmap, 0, 0, decodedBitmap.width, decodedBitmap.height, matrix, true)
        } else {
            decodedBitmap
        }

        val argbBitmap = if (rotatedBitmap.config != Bitmap.Config.ARGB_8888) {
            rotatedBitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            rotatedBitmap
        }

        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundBitmap()
            .build()
        val segmenter = SubjectSegmentation.getClient(options)
        val foregroundBitmap = try {
            val moduleReady = ensureSubjectSegmentationModule(context, segmenter)
            if (!moduleReady) {
                null
            } else {
                val inputImage = InputImage.fromBitmap(argbBitmap, 0)
                suspendCancellableCoroutine<Bitmap?> { continuation ->
                    segmenter.process(inputImage)
                        .addOnSuccessListener { result ->
                            if (continuation.isActive) {
                                continuation.resume(result.foregroundBitmap)
                            }
                        }
                        .addOnFailureListener { exception ->
                            Log.w(TAG, "SubjectSegmentation fehlgeschlagen", exception)
                            if (continuation.isActive) {
                                continuation.resume(null)
                            }
                        }
                }
            }
        } catch (exception: Exception) {
            Log.w(TAG, "SubjectSegmentation fehlgeschlagen", exception)
            null
        } finally {
            try {
                segmenter.close()
            } catch (_: Exception) {
            }
        }

        val finalBitmap = foregroundBitmap ?: argbBitmap

        val scale = maxOf(
            TARGET_AVATAR_WIDTH.toFloat() / finalBitmap.width.toFloat(),
            TARGET_AVATAR_HEIGHT.toFloat() / finalBitmap.height.toFloat()
        )
        val scaledWidth = ceil(finalBitmap.width * scale).toInt()
        val scaledHeight = ceil(finalBitmap.height * scale).toInt()
        val scaledBitmap = Bitmap.createScaledBitmap(finalBitmap, scaledWidth, scaledHeight, true)

        val offsetX = ((scaledBitmap.width - TARGET_AVATAR_WIDTH) / 2).coerceAtLeast(0)
        val offsetY = ((scaledBitmap.height - TARGET_AVATAR_HEIGHT) / 2).coerceAtLeast(0)
        val croppedAvatarBitmap = Bitmap.createBitmap(
            scaledBitmap,
            offsetX,
            offsetY,
            TARGET_AVATAR_WIDTH,
            TARGET_AVATAR_HEIGHT
        )

        val avatarDir = File(context.filesDir, "profile_avatars").apply { mkdirs() }
        val outputFile = File(avatarDir, "avatar_${UUID.randomUUID()}.png")

        outputFile.outputStream().use { out ->
            croppedAvatarBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        outputFile.absolutePath to (foregroundBitmap != null)
    }

    /**
     * Stellt sicher, dass das ML-Kit-Subject-Segmentation-Modul auf dem Gerät verfügbar ist,
     * und stößt andernfalls die Installation über ModuleInstall an.
     */
    private suspend fun ensureSubjectSegmentationModule(
        context: Context,
        segmenter: SubjectSegmenter
    ): Boolean {
        val moduleInstallClient = ModuleInstall.getClient(context)
        val isAvailable = suspendCancellableCoroutine<Boolean> { continuation ->
            moduleInstallClient.areModulesAvailable(segmenter)
                .addOnSuccessListener { response ->
                    if (continuation.isActive) {
                        continuation.resume(response.areModulesAvailable())
                    }
                }
                .addOnFailureListener { exception ->
                    Log.w(TAG, "ModuleInstall.areModulesAvailable fehlgeschlagen", exception)
                    if (continuation.isActive) {
                        continuation.resume(false)
                    }
                }
        }
        if (isAvailable) return true

        return suspendCancellableCoroutine { continuation ->
            lateinit var listener: InstallStatusListener
            listener = InstallStatusListener { update ->
                when (update.installState) {
                    ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED -> {
                        moduleInstallClient.unregisterListener(listener)
                        if (continuation.isActive) {
                            continuation.resume(true)
                        }
                    }
                    ModuleInstallStatusUpdate.InstallState.STATE_FAILED,
                    ModuleInstallStatusUpdate.InstallState.STATE_CANCELED -> {
                        Log.w(TAG, "SubjectSegmentation-Modulinstallation fehlgeschlagen/abgebrochen (state=${update.installState})")
                        moduleInstallClient.unregisterListener(listener)
                        if (continuation.isActive) {
                            continuation.resume(false)
                        }
                    }
                }
            }

            val request = ModuleInstallRequest.newBuilder()
                .addApi(segmenter)
                .setListener(listener)
                .build()

            continuation.invokeOnCancellation {
                moduleInstallClient.unregisterListener(listener)
            }

            moduleInstallClient.installModules(request)
                .addOnSuccessListener { response ->
                    if (response.areModulesAlreadyInstalled()) {
                        moduleInstallClient.unregisterListener(listener)
                        if (continuation.isActive) {
                            continuation.resume(true)
                        }
                    }
                }
                .addOnFailureListener { exception ->
                    Log.w(TAG, "ModuleInstall.installModules fehlgeschlagen", exception)
                    moduleInstallClient.unregisterListener(listener)
                    if (continuation.isActive) {
                        continuation.resume(false)
                    }
                }
        }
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
