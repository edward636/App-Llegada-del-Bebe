package com.example.llegadadelbebe.core.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.Base64
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

data class StudioEnhancedPhoto(
    val highResBase64: String,
    val thumbBase64: String
)

/**
 * Estiliza cualquier fotografía real del producto como imagen de catálogo e-commerce
 * usando Google ML Kit Subject Segmentation (100% en el dispositivo, gratis, offline y sin límites):
 * 1) Recorta el objeto principal borrando manos/mesa/fondo.
 * 2) Lo centra en un lienzo cuadrado blanco puro (#FFFFFF) con margen y sombra suave.
 * 3) Aplica un ajuste sutil de brillo, contraste y color tipo fotografía de estudio.
 */
object CatalogStudioEnhancer {

    private const val STUDIO_SIZE = 960
    private const val THUMB_SIZE = 300

    suspend fun stylizeAsCatalogPhoto(sourceBitmap: Bitmap): Result<StudioEnhancedPhoto> = withContext(Dispatchers.Default) {
        val scaledInput = ImageCaptureHelper.scaleBitmapDown(sourceBitmap, 1024)
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundBitmap()
            .build()
        val segmenter = SubjectSegmentation.getClient(options)

        try {
            val foreground = suspendCancellableCoroutine<Bitmap?> { cont ->
                val image = InputImage.fromBitmap(scaledInput, 0)
                segmenter.process(image)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result.foregroundBitmap)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }

            if (scaledInput !== sourceBitmap) {
                scaledInput.recycle()
            }

            if (foreground == null) {
                return@withContext Result.failure(
                    IllegalStateException("No se pudo detectar el producto para recortar el fondo. Intenta con mejor luz o fondo contrastado.")
                )
            }

            val fw = foreground.width
            val fh = foreground.height
            val pixels = IntArray(fw * fh)
            foreground.getPixels(pixels, 0, fw, 0, 0, fw, fh)
            val alphas = IntArray(pixels.size) { Color.alpha(pixels[it]) }

            val bbox = computeAlphaBoundingBox(alphas, fw, fh, threshold = 28)
            if (bbox == null) {
                foreground.recycle()
                return@withContext Result.failure(
                    IllegalStateException("El recorte quedó vacío. Intenta tomar la foto del artículo más centrado.")
                )
            }

            val cropW = (bbox[2] - bbox[0] + 1).coerceAtLeast(1)
            val cropH = (bbox[3] - bbox[1] + 1).coerceAtLeast(1)
            val areaRatio = (cropW * cropH).toFloat() / (fw * fh).coerceAtLeast(1).toFloat()
            if (areaRatio < 0.03f) {
                foreground.recycle()
                return@withContext Result.failure(
                    IllegalStateException("El producto detectado es demasiado pequeño. Acércate un poco más.")
                )
            }

            val studioBitmap = Bitmap.createBitmap(STUDIO_SIZE, STUDIO_SIZE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(studioBitmap)
            canvas.drawColor(Color.WHITE)

            // Escalar dentro del lienzo dejando 12% de margen por lado
            val maxContent = STUDIO_SIZE * 0.76f
            val scale = minOf(maxContent / cropW.toFloat(), maxContent / cropH.toFloat())
            val drawW = cropW * scale
            val drawH = cropH * scale
            val left = (STUDIO_SIZE - drawW) / 2f
            val top = (STUDIO_SIZE - drawH) / 2f - (STUDIO_SIZE * 0.015f)
            val dstRect = RectF(left, top, left + drawW, top + drawH)
            val srcRect = Rect(bbox[0], bbox[1], bbox[2] + 1, bbox[3] + 1)

            // Sombra suave elíptica tipo estudio debajo del producto
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(26, 32, 42, 54)
            }
            val shadowRect = RectF(
                left + drawW * 0.14f,
                dstRect.bottom - (STUDIO_SIZE * 0.015f),
                dstRect.right - drawW * 0.14f,
                dstRect.bottom + (STUDIO_SIZE * 0.032f)
            )
            canvas.drawOval(shadowRect, shadowPaint)

            // Balance sutil de iluminación y contraste tipo estudio
            val studioMatrix = ColorMatrix().apply {
                setSaturation(1.08f)
            }
            val contrast = 1.06f
            val brightness = 6f
            val toneMatrix = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, brightness,
                    0f, contrast, 0f, 0f, brightness,
                    0f, 0f, contrast, 0f, brightness,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            studioMatrix.postConcat(toneMatrix)

            val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(studioMatrix)
            }
            canvas.drawBitmap(foreground, srcRect, dstRect, drawPaint)
            foreground.recycle()

            val highResOut = ByteArrayOutputStream()
            studioBitmap.compress(Bitmap.CompressFormat.JPEG, 86, highResOut)
            val highResBase64 = Base64.encodeToString(highResOut.toByteArray(), Base64.NO_WRAP)

            val thumbBitmap = ImageCaptureHelper.scaleBitmapDown(studioBitmap, THUMB_SIZE)
            val thumbOut = ByteArrayOutputStream()
            thumbBitmap.compress(Bitmap.CompressFormat.JPEG, 76, thumbOut)
            val thumbBase64 = Base64.encodeToString(thumbOut.toByteArray(), Base64.NO_WRAP)

            if (thumbBitmap !== studioBitmap) thumbBitmap.recycle()
            studioBitmap.recycle()

            Result.success(StudioEnhancedPhoto(highResBase64 = highResBase64, thumbBase64 = thumbBase64))
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException(
                    "No se pudo estilizar la foto en este momento (${t.localizedMessage ?: "error de segmentación"}).",
                    t
                )
            )
        } finally {
            runCatching { segmenter.close() }
        }
    }

    /**
     * Calcula el rectángulo contenedor `[minX, minY, maxX, maxY]` de los píxeles visibles (`alpha >= threshold`).
     * Retorna `null` si no existe ningún píxel visible.
     */
    internal fun computeAlphaBoundingBox(
        alphas: IntArray,
        width: Int,
        height: Int,
        threshold: Int = 28
    ): IntArray? {
        if (width <= 0 || height <= 0 || alphas.size < width * height) return null
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                if (alphas[rowOffset + x] >= threshold) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        return if (maxX >= minX && maxY >= minY) {
            intArrayOf(minX, minY, maxX, maxY)
        } else null
    }
}
