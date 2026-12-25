package com.a36procam.app.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.a36procam.app.camera.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExifMetadata(
    val width: Int = 0,
    val height: Int = 0,
    val iso: String = "—",
    val shutter: String = "—",
    val aperture: String = "—",
    val focalLength: String = "—",
    val model: String = "—",
    val dateTime: String = "—",
    val gps: String = "—",
    val software: String = "—"
)

object MediaRepository {

    const val ALBUM_FOLDER = "DCIM/A36ProCam"

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())

    suspend fun saveImageBytes(
        context: Context,
        bytes: ByteArray,
        extension: String,
        mimeType: String,
        prefix: String = "A36",
        location: Location? = null,
        extraTag: String? = null
    ): Uri? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val fileName = "${prefix}_${timestamp()}.$extension"
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, ALBUM_FOLDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            }
            if (mimeType == "image/jpeg" && (location != null || extraTag != null)) {
                writeExifNote(resolver, uri, location, extraTag)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
            }
            uri
        } catch (_: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }

    suspend fun saveBitmapJpeg(
        context: Context,
        bitmap: Bitmap,
        quality: Int = 100,
        prefix: String = "A36_HDR",
        iso: Int? = null,
        exposureTimeNs: Long? = null,
        aperture: Float? = null,
        focalLengthMm: Float? = null,
        location: Location? = null,
        softwareTag: String = "A36 ProCam Computational"
    ): Uri? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val fileName = "${prefix}_${timestamp()}.jpg"
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, ALBUM_FOLDER)
            put(MediaStore.Images.Media.WIDTH, bitmap.width)
            put(MediaStore.Images.Media.HEIGHT, bitmap.height)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(75, 100), out)
                out.flush()
            }
            try {
                resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                    val exif = ExifInterface(pfd.fileDescriptor)
                    exif.setAttribute(ExifInterface.TAG_MAKE, Build.MANUFACTURER)
                    exif.setAttribute(ExifInterface.TAG_MODEL, Build.MODEL)
                    exif.setAttribute(ExifInterface.TAG_SOFTWARE, softwareTag)
                    exif.setAttribute(
                        ExifInterface.TAG_DATETIME_ORIGINAL,
                        SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
                    )
                    if (iso != null && iso > 0) {
                        exif.setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, iso.toString())
                    }
                    if (exposureTimeNs != null && exposureTimeNs > 0L) {
                        exif.setAttribute(
                            ExifInterface.TAG_EXPOSURE_TIME,
                            (exposureTimeNs / 1_000_000_000.0).toString()
                        )
                    }
                    if (aperture != null && aperture > 0f) {
                        exif.setAttribute(ExifInterface.TAG_F_NUMBER, aperture.toString())
                    }
                    if (focalLengthMm != null && focalLengthMm > 0f) {
                        exif.setAttribute(
                            ExifInterface.TAG_FOCAL_LENGTH,
                            "${(focalLengthMm * 100).toInt()}/100"
                        )
                    }
                    if (location != null) {
                        exif.setGpsInfo(location)
                    }
                    exif.saveAttributes()
                }
            } catch (_: Exception) {
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
            }
            uri
        } catch (_: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }

    suspend fun saveWithOutputStream(
        context: Context,
        extension: String,
        mimeType: String,
        prefix: String,
        writer: (OutputStream) -> Unit
    ): Uri? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val fileName = "${prefix}_${timestamp()}.$extension"
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, ALBUM_FOLDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { out ->
                writer(out)
                out.flush()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(uri, ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }, null, null)
            }
            uri
        } catch (_: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }

    fun createPendingVideoUri(context: Context, prefix: String = "A36_VID"): Uri? {
        val resolver = context.contentResolver
        val fileName = "${prefix}_${timestamp()}.mp4"
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, ALBUM_FOLDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        return resolver.insert(collection, values)
    }

    fun finalizeVideoUri(context: Context, uri: Uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) },
                null,
                null
            )
        }
    }

    fun deleteUri(context: Context, uriString: String): Boolean {
        return try {
            context.contentResolver.delete(Uri.parse(uriString), null, null) > 0
        } catch (_: Exception) {
            false
        }
    }

    suspend fun loadGalleryItems(context: Context, limit: Int = 80): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val items = mutableListOf<MediaItem>()
            val resolver = context.contentResolver
            val relLike = "%A36ProCam%"

            // Images (including JPG, HEIC, DNG)
            val imgProjection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.MIME_TYPE,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.SIZE,
                MediaStore.Images.Media.WIDTH,
                MediaStore.Images.Media.HEIGHT
            )
            try {
                resolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    imgProjection,
                    "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
                    arrayOf(relLike),
                    "${MediaStore.Images.Media.DATE_ADDED} DESC"
                )?.use { c ->
                    var count = 0
                    while (c.moveToNext() && count < limit) {
                        val id = c.getLong(0)
                        val name = c.getString(1) ?: "image"
                        val mime = c.getString(2) ?: "image/jpeg"
                        val date = c.getLong(3)
                        val size = c.getLong(4)
                        val w = c.getInt(5)
                        val h = c.getInt(6)
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id
                        )
                        val isRaw = name.endsWith(".dng", ignoreCase = true) ||
                            mime.contains("dng", ignoreCase = true) ||
                            mime.contains("raw", ignoreCase = true)
                        items.add(
                            MediaItem(
                                uriString = uri.toString(),
                                displayName = name,
                                mimeType = mime,
                                dateAddedSec = date,
                                sizeBytes = size,
                                width = w,
                                height = h,
                                isVideo = false,
                                isRaw = isRaw
                            )
                        )
                        count++
                    }
                }
            } catch (_: Exception) {
            }

            // Videos
            val vidProjection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.MIME_TYPE,
                MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.WIDTH,
                MediaStore.Video.Media.HEIGHT
            )
            try {
                resolver.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    vidProjection,
                    "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?",
                    arrayOf(relLike),
                    "${MediaStore.Video.Media.DATE_ADDED} DESC"
                )?.use { c ->
                    var count = 0
                    while (c.moveToNext() && count < limit) {
                        val id = c.getLong(0)
                        val name = c.getString(1) ?: "video.mp4"
                        val mime = c.getString(2) ?: "video/mp4"
                        val date = c.getLong(3)
                        val size = c.getLong(4)
                        val w = c.getInt(5)
                        val h = c.getInt(6)
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id
                        )
                        items.add(
                            MediaItem(
                                uriString = uri.toString(),
                                displayName = name,
                                mimeType = mime,
                                dateAddedSec = date,
                                sizeBytes = size,
                                width = w,
                                height = h,
                                isVideo = true,
                                isRaw = false
                            )
                        )
                        count++
                    }
                }
            } catch (_: Exception) {
            }

            items.sortedByDescending { it.dateAddedSec }.take(limit)
        }

    suspend fun readExif(context: Context, uriString: String): ExifMetadata =
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(Uri.parse(uriString))?.use { stream ->
                    val exif = ExifInterface(stream)
                    val expStr = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()
                    val shutter = if (expStr != null && expStr > 0) {
                        if (expStr >= 0.4) String.format("%.1fs", expStr)
                        else "1/${(1.0 / expStr).toInt()}s"
                    } else "—"
                    val fNum = exif.getAttribute(ExifInterface.TAG_F_NUMBER)
                    val focal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
                    val latLong = exif.latLong
                    val gps = if (latLong != null) {
                        String.format("%.4f, %.4f", latLong[0], latLong[1])
                    } else "—"

                    ExifMetadata(
                        width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0),
                        height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0),
                        iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY) ?: "—",
                        shutter = shutter,
                        aperture = if (fNum != null) "f/$fNum" else "—",
                        focalLength = if (focal > 0) String.format("%.1f mm", focal) else "—",
                        model = exif.getAttribute(ExifInterface.TAG_MODEL) ?: "—",
                        dateTime = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: "—",
                        gps = gps,
                        software = exif.getAttribute(ExifInterface.TAG_SOFTWARE) ?: "—"
                    )
                } ?: ExifMetadata()
            } catch (_: Exception) {
                ExifMetadata()
            }
        }

    private fun writeExifNote(
        resolver: ContentResolver,
        uri: Uri,
        location: Location?,
        extraTag: String?
    ) {
        try {
            resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                val exif = ExifInterface(pfd.fileDescriptor)
                if (location != null) exif.setGpsInfo(location)
                if (extraTag != null) exif.setAttribute(ExifInterface.TAG_SOFTWARE, extraTag)
                exif.saveAttributes()
            }
        } catch (_: Exception) {
        }
    }

    @Suppress("unused")
    fun fallbackDirectoryHint(): String =
        "${Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)}/A36ProCam"
}
