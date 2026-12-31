package com.iakmds.librecamera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import androidx.heifwriter.HeifWriter
import java.io.ByteArrayOutputStream
import java.io.File

/** Turns the camera's JPEG into the file to save, with at most one decode and one encode. */
object PhotoProcessor {
    fun save(
        source: File,
        destination: File,
        format: String,
        quality: Int,
        compress: Boolean,
        keepExif: Boolean,
        flip: Boolean,
        cacheDir: File,
    ) {
        // Without compression or flip the camera's JPEG is kept as it is.
        val untouched = !compress && !flip
        if (untouched && keepExif) {
            source.copyTo(destination, overwrite = true)
            return
        }

        val temp = File.createTempFile("photo", ".$format", cacheDir)
        try {
            if (untouched) {
                stripMetadata(source, temp)
            } else {
                encode(source, temp, format, if (compress) quality else 100, flip)
                if (keepExif && format != "heic") copyExif(source, temp)
            }
            temp.copyTo(destination, overwrite = true)
        } finally {
            temp.delete()
        }
    }

    private fun encode(source: File, target: File, format: String, quality: Int, flip: Boolean) {
        val orientation = orientationOf(source)
        val decoded = requireNotNull(BitmapFactory.decodeFile(source.path)) { "Failed to decode photo" }
        val matrix = uprightMatrix(orientation)
        if (flip) matrix.postScale(-1f, 1f)
        val bitmap = if (matrix.isIdentity) {
            decoded
        } else {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, false)
                .also { if (it !== decoded) decoded.recycle() }
        }

        try {
            if (format == "heic") {
                HeifWriter.Builder(target.path, bitmap.width, bitmap.height, HeifWriter.INPUT_MODE_BITMAP)
                    .setQuality(quality)
                    .setMaxImages(1)
                    .build()
                    .use {
                        it.start()
                        it.addBitmap(bitmap)
                        it.stop(10_000)
                    }
                return
            }
            val compressFormat = when (format) {
                "png" -> Bitmap.CompressFormat.PNG
                "webp" -> webp()
                else -> Bitmap.CompressFormat.JPEG
            }
            target.outputStream().use {
                check(bitmap.compress(compressFormat, quality, it)) { "Failed to encode photo" }
            }
        } finally {
            bitmap.recycle()
        }
    }

    // The legacy WEBP constant turns lossless, and slow, at quality 100.
    @Suppress("DEPRECATION")
    private fun webp(): Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }

    private fun orientationOf(file: File): Int =
        ExifInterface(file).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)

    private fun uprightMatrix(orientation: Int): Matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                postRotate(90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                postRotate(270f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
        }
    }

    private fun copyExif(source: File, target: File) {
        val from = ExifInterface(source)
        val to = ExifInterface(target)
        for (tag in COPIED_TAGS) {
            from.getAttribute(tag)?.let { to.setAttribute(tag, it) }
        }
        // The pixels are already upright.
        to.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        to.saveAttributes()
    }

    /** Removes metadata segments without re-encoding, keeping only the orientation. */
    private fun stripMetadata(source: File, target: File) {
        val orientation = orientationOf(source)
        target.writeBytes(withoutMetadataSegments(source.readBytes()))
        if (orientation != ExifInterface.ORIENTATION_NORMAL && orientation != ExifInterface.ORIENTATION_UNDEFINED) {
            val exif = ExifInterface(target)
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            exif.saveAttributes()
        }
    }

    private fun withoutMetadataSegments(jpeg: ByteArray): ByteArray {
        fun byteAt(index: Int) = jpeg[index].toInt() and 0xFF
        require(jpeg.size > 4 && byteAt(0) == 0xFF && byteAt(1) == 0xD8) { "Not a JPEG" }
        val output = ByteArrayOutputStream(jpeg.size)
        output.write(jpeg, 0, 2)
        var i = 2
        while (i + 4 <= jpeg.size) {
            require(byteAt(i) == 0xFF) { "Malformed JPEG" }
            val marker = byteAt(i + 1)
            if (marker == 0xFF) {
                i++
                continue
            }
            if (marker == 0xDA) {
                // Stop at the end of image: appended previews carry their own metadata.
                var end = i + 2
                while (end + 1 < jpeg.size && !(byteAt(end) == 0xFF && byteAt(end + 1) == 0xD9)) end++
                output.write(jpeg, i, minOf(end + 2, jpeg.size) - i)
                return output.toByteArray()
            }
            val next = i + 2 + (byteAt(i + 2) shl 8 or byteAt(i + 3))
            require(next <= jpeg.size) { "Malformed JPEG" }
            val isIccProfile = marker == 0xE2 && String(jpeg, i + 4, minOf(11, next - i - 4)) == "ICC_PROFILE"
            // APP0 is JFIF and APP14 is Adobe's colour transform, both needed to decode.
            val isMetadata = marker == 0xFE || (marker in 0xE1..0xEF && marker != 0xEE && !isIccProfile)
            if (!isMetadata) output.write(jpeg, i, next - i)
            i = next
        }
        error("Malformed JPEG")
    }

    private val COPIED_TAGS = listOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_SOFTWARE,
        ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_APERTURE_VALUE,
        ExifInterface.TAG_MAX_APERTURE_VALUE,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_EXPOSURE_MODE,
        ExifInterface.TAG_EXPOSURE_PROGRAM,
        ExifInterface.TAG_SHUTTER_SPEED_VALUE,
        ExifInterface.TAG_BRIGHTNESS_VALUE,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_FLASH,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_DIGITAL_ZOOM_RATIO,
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_METERING_MODE,
        ExifInterface.TAG_LIGHT_SOURCE,
        ExifInterface.TAG_SCENE_CAPTURE_TYPE,
        ExifInterface.TAG_GPS_VERSION_ID,
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD,
    )
}
