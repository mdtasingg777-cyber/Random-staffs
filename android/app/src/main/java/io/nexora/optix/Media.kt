package io.nexora.optix

import android.content.ContentValues
import android.graphics.*
import android.net.Uri
import android.provider.MediaStore
import java.io.File

val looks = listOf("Original", "Amber", "Glacier", "Faded", "Street", "Rose", "Dusk", "Mono")

data class Edit(
    val look: Int = 0,
    val light: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    val border: Float = 0f,
    val black: Boolean = false,
) {
    fun matrix(): ColorMatrix {
        val sat = listOf(1f, 1.16f, .84f, .65f, .82f, .96f, .86f, 0f)[look]
        val gain =
            (1 + contrast) * (if (look == 3) .8f else if (look in listOf(4, 6, 7)) 1.18f else 1f)
        val offset = 128 * (1 - gain) + light * 120 + if (look == 3) 18 else 0
        val temp = warmth * 60 + listOf(0, 18, -22, 9, 0, 10, -13, 0)[look]
        return ColorMatrix().apply {
            setSaturation(sat * (1 + saturation))
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        gain,
                        0f,
                        0f,
                        0f,
                        offset + temp,
                        0f,
                        gain,
                        0f,
                        0f,
                        offset + (if (look == 5) -12 else 0),
                        0f,
                        0f,
                        gain,
                        0f,
                        offset - temp,
                        0f,
                        0f,
                        0f,
                        1f,
                        0f,
                    )
                )
            )
        }
    }
}

class MediaRepository(val host: MainActivity) {
    private val dir = host.filesDir
    private val prefs = host.getSharedPreferences("recipes", 0)
    private val resolver = host.contentResolver

    fun newFile(ext: String) = File(dir, "Optix_${System.currentTimeMillis()}.$ext")

    fun list() =
        dir.listFiles()
            ?.filter {
                it.name.startsWith("Optix_") &&
                    it.extension in setOf("jpg", "mp4", "img") &&
                    it.length() > 0
            }
            ?.sortedByDescending { it.name }
            .orEmpty()

    fun flag(file: File, key: String) = prefs.getBoolean(file.name + key, false)

    fun toggle(file: File, key: String) =
        prefs.edit().putBoolean(file.name + key, !flag(file, key)).apply()

    fun save(file: File, e: Edit) =
        prefs
            .edit()
            .putString(
                file.name,
                listOf(e.look, e.light, e.contrast, e.saturation, e.warmth, e.border, e.black)
                    .joinToString(","),
            )
            .apply()

    fun recipe(file: File) =
        runCatching {
                val a = prefs.getString(file.name, null)!!.split(",")
                Edit(
                    a[0].toInt(),
                    a[1].toFloat(),
                    a[2].toFloat(),
                    a[3].toFloat(),
                    a[4].toFloat(),
                    a[5].toFloat(),
                    a[6].toBoolean(),
                )
            }
            .getOrDefault(Edit())

    fun decode(file: File, max: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val width = maxOf(info.size.width, info.size.height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            if (width > max) decoder.setTargetSampleSize((width + max - 1) / max)
            if (max == Int.MAX_VALUE)
                require(
                    info.size.width.toLong() * info.size.height * 11 <
                        Runtime.getRuntime().maxMemory()
                )
        }

    fun import(uri: Uri): File {
        val file = newFile("img")
        val temp = File(dir, file.name + ".part")
        try {
            requireNotNull(resolver.openInputStream(uri)).use { input ->
                temp.outputStream().use { input.copyTo(it) }
            }
            decode(temp, 160).recycle()
            check(temp.renameTo(file))
            return file
        } finally {
            temp.delete()
        }
    }

    fun export(file: File, e: Edit, png: Boolean = false, quality: Int = 95): Uri {
        val video = file.extension == "mp4"
        val type = if (video) "video/mp4" else if (png) "image/png" else "image/jpeg"
        val collection =
            if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val values =
            ContentValues().apply {
                put(
                    "_display_name",
                    "Optix_${System.currentTimeMillis()}." + type.substringAfter('/'),
                )
                put("mime_type", type)
                put("is_pending", 1)
            }
        val uri = requireNotNull(resolver.insert(collection, values))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use { out ->
                if (video) file.inputStream().use { it.copyTo(out) }
                else {
                    val src = decode(file, Int.MAX_VALUE)
                    val pad = (e.border * minOf(src.width, src.height)).toInt()
                    val dest =
                        Bitmap.createBitmap(
                            src.width + pad * 2,
                            src.height + pad * 2,
                            Bitmap.Config.ARGB_8888,
                        )
                    Canvas(dest).apply {
                        drawColor(if (e.black) Color.BLACK else Color.WHITE)
                        drawBitmap(
                            src,
                            pad.toFloat(),
                            pad.toFloat(),
                            Paint().apply { colorFilter = ColorMatrixColorFilter(e.matrix()) },
                        )
                    }
                    src.recycle()
                    check(
                        dest.compress(
                            if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                            quality,
                            out,
                        )
                    )
                    dest.recycle()
                }
            }
            check(
                resolver.update(uri, ContentValues().apply { put("is_pending", 0) }, null, null) > 0
            )
            return uri
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
    }
}
