// Lint prefers AndroidX's ExifInterface for its fixes to old versions. Android 8's own reads the one tag needed here.
@file:SuppressLint("ExifInterface")

package com.vabxsen.caden.data.make

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.VisibleForTesting
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.IOException

/**
 * Reads a photo or picture of any kind Android knows as a plain bitmap ready to be saved as a JPEG: the right way up,
 * at most a given size, in ordinary (sRGB) colours, on white where it was see-through.
 */
internal object PictureDecoder {

    /** The picture in [file], at most [longest] pixels each way. Null if it's damaged or not a picture. */
    fun decode(file: File, longest: Int): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decodeModern(file, longest) else decodeLegacy(file, longest)

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeModern(file: File, longest: Int): Bitmap? = guarded {
        // ImageDecoder turns photos the right way up itself, and refuses files that end too early.
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val target = PixelSize(info.size.width, info.size.height).within(longest)
            decoder.setTargetSize(target.width, target.height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }.plain()
    }

    /** Android 8, which has no ImageDecoder. Tested on newer versions too, where it works the same. */
    @VisibleForTesting
    fun decodeLegacy(file: File, longest: Int): Bitmap? = guarded {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@guarded null
        val options = BitmapFactory.Options().apply {
            inSampleSize = PixelSize(bounds.outWidth, bounds.outHeight).sampleFor(longest)
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }
        val decoded = BitmapFactory.decodeFile(file.path, options) ?: return@guarded null
        val size = PixelSize(decoded.width, decoded.height)
        val target = size.within(longest)
        val matrix = uprightMatrix(file)
        matrix.preScale(target.width.toFloat() / size.width, target.height.toFloat() / size.height)
        Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).plain()
    }

    private fun uprightMatrix(file: File): Matrix {
        val orientation = try {
            ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: IOException) {
            // Not a kind of picture that has the tag.
            ExifInterface.ORIENTATION_NORMAL
        }
        return Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    setRotate(90f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    setRotate(-90f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
            }
        }
    }

    /** On white where it's see-through (JPEG would make that black), and without an HDR layer. */
    private fun Bitmap.plain(): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) gainmap = null
        if (!hasAlpha() && config == Bitmap.Config.ARGB_8888) return this
        val flat = createBitmap(width, height)
        Canvas(flat).apply {
            drawColor(Color.WHITE)
            drawBitmap(this@plain, 0f, 0f, null)
        }
        recycle()
        return flat
    }

    /** A picture that can't be decoded, or is too big for this phone's memory, is no picture. */
    private inline fun guarded(decode: () -> Bitmap?): Bitmap? = try {
        decode()
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}
