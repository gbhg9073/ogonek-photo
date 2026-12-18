package com.photosweep.app

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Size
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.Calendar
import java.util.Locale

/** Один снимок или видео из галереи. */
data class Media(
    val id: Long,
    val video: Boolean,
    /** Время съёмки, мс. */
    val date: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    val duration: Long,
    val path: String,
    val name: String,
    val mime: String,
    val favorite: Boolean,
    val expires: Long = 0,
) {
    val uri: Uri
        get() = ContentUris.withAppendedId(
            if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

    private val lowerPath get() = path.lowercase(Locale.ROOT)
    private val lowerName get() = name.lowercase(Locale.ROOT)

    /** Скриншоты Android и Xiaomi лежат в папке Screenshots. */
    val screenshot: Boolean
        get() = !video && (lowerPath.contains("screenshot") || lowerName.startsWith("screenshot"))

    /** Записи экрана: на Xiaomi папка ScreenRecorder, на других - Screen recordings. */
    val recording: Boolean
        get() = video && (lowerPath.contains("screenrecord") || lowerPath.contains("screen record") ||
            lowerName.startsWith("screenrecord") || lowerName.startsWith("screen_record") ||
            lowerName.startsWith("screen-") || lowerName.startsWith("rpreplay"))

    val raw: Boolean
        get() = mime.contains("raw") || mime.contains("dng") ||
            lowerName.endsWith(".dng") || lowerName.endsWith(".cr2") || lowerName.endsWith(".nef") || lowerName.endsWith(".arw")

    val dateText: String get() = Media.dateText(date)

    companion object {
        private val months = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля",
            "августа", "сентября", "октября", "ноября", "декабря")
        val monthNames = listOf("Январь", "Февраль", "Март", "Апрель", "Май", "Июнь", "Июль",
            "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь")

        fun dateText(date: Long): String {
            if (date <= 0) return "Без даты"
            val c = Calendar.getInstance().apply { timeInMillis = date }
            return String.format(Locale.ROOT, "%d %s %d г., %d:%02d", c.get(Calendar.DAY_OF_MONTH),
                months[c.get(Calendar.MONTH)], c.get(Calendar.YEAR), c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
        }
    }
}

data class Month(val id: String, val title: String, val items: List<Media>)

/** Чтение галереи. Ничего здесь не удаляет. */
object Gallery {
    private val columns = arrayOf(
        MediaStore.MediaColumns._ID,
        MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_MODIFIED,
        MediaStore.MediaColumns.DATE_ADDED,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.ORIENTATION,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.IS_FAVORITE,
        MediaStore.MediaColumns.DATE_EXPIRES,
    )

    /** Все фото и видео, новые сверху. trashed - только то, что лежит в корзине телефона. */
    fun load(resolver: ContentResolver, trashed: Boolean = false): List<Media> {
        val out = ArrayList<Media>()
        for (video in listOf(false, true)) {
            val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val args = Bundle()
            if (trashed) args.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            runCatching { resolver.query(collection, columns, args, null) }.getOrNull()?.use { c ->
                while (c.moveToNext()) out.add(read(c, video))
            }
        }
        out.sortWith(compareByDescending<Media> { it.date }.thenByDescending { it.id })
        return out
    }

    private fun read(c: Cursor, video: Boolean): Media {
        fun long(i: Int) = if (c.isNull(i)) 0L else c.getLong(i)
        fun int(i: Int) = if (c.isNull(i)) 0 else c.getInt(i)
        fun str(i: Int) = if (c.isNull(i)) "" else c.getString(i) ?: ""
        var date = long(1)
        if (date <= 0) date = long(2) * 1000
        if (date <= 0) date = long(3) * 1000
        var w = int(5)
        var h = int(6)
        val turn = int(7)
        if (turn == 90 || turn == 270) { val t = w; w = h; h = t }
        return Media(
            id = c.getLong(0), video = video, date = date, size = long(4), width = w, height = h,
            duration = if (video) long(8) else 0, path = str(9), name = str(10), mime = str(11),
            favorite = int(12) == 1, expires = long(13) * 1000,
        )
    }

    fun ids(resolver: ContentResolver): Set<Long> = load(resolver).mapTo(HashSet()) { it.id }

    /** Месяцы - новые сверху; скриншоты - отдельными месяцами. */
    fun months(items: List<Media>): List<Month> {
        val c = Calendar.getInstance()
        val order = ArrayList<Int>()
        val buckets = HashMap<Int, MutableList<Media>>()
        for (m in items) {
            var key = 0
            if (m.date > 0) {
                c.timeInMillis = m.date
                key = c.get(Calendar.YEAR) * 100 + c.get(Calendar.MONTH) + 1
            }
            if (key !in buckets) order.add(key)
            buckets.getOrPut(key) { mutableListOf() }.add(m)
        }
        return order.map { key ->
            val title = if (key == 0) "Без даты" else "${Media.monthNames[key % 100 - 1]} ${key / 100}"
            Month(key.toString(), title, buckets[key] ?: emptyList())
        }
    }

    fun thumbnail(resolver: ContentResolver, m: Media, side: Int): Bitmap? =
        runCatching { resolver.loadThumbnail(m.uri, Size(side, side), null) }.getOrNull()
}

// MARK: Хранение на диске

class Disk(context: Context, private val prefix: String = "") {
    private val dir = context.filesDir

    private fun file(name: String) = File(dir, "$prefix$name.bin")

    fun loadSet(name: String): MutableSet<Long> = runCatching {
        DataInputStream(file(name).inputStream().buffered()).use { s ->
            val n = s.readInt()
            HashSet<Long>(n * 2).apply { repeat(n) { add(s.readLong()) } }
        }
    }.getOrElse { HashSet() }

    fun saveSet(name: String, set: Collection<Long>) = write(name) { s ->
        s.writeInt(set.size)
        for (v in set) s.writeLong(v)
    }

    fun loadLong(name: String): Long = runCatching {
        DataInputStream(file(name).inputStream()).use { it.readLong() }
    }.getOrElse { 0L }

    fun saveLong(name: String, value: Long) = write(name) { it.writeLong(value) }

    /** Запись через временный файл: при сбое старая версия остаётся целой. */
    fun write(name: String, body: (DataOutputStream) -> Unit) {
        val target = file(name)
        val temp = File(dir, "$prefix$name.tmp")
        runCatching {
            DataOutputStream(temp.outputStream().buffered()).use(body)
            if (!temp.renameTo(target)) {
                target.delete()
                temp.renameTo(target)
            }
        }
    }

    fun <T> read(name: String, body: (DataInputStream) -> T): T? = runCatching {
        DataInputStream(file(name).inputStream().buffered()).use(body)
    }.getOrNull()
}
