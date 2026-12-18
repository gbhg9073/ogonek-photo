package com.photosweep.app

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.Embedding
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ln

/** Что запоминаем о каждом снимке, чтобы не считать заново. */
class PhotoPrint(
    /** 256 бит: грубый рисунок снимка. */
    val hash: LongArray,
    /** Насколько похожи снятые чуть раньше: 0 - одинаковые. */
    val near: Map<Long, Float>,
    /** Резкость и экспозиция, 0..1. */
    val score: Float,
)

data class PhotoGroup(val id: Long, val items: List<Media>) {
    val ids: List<Long> get() = items.map { it.id }
}

// MARK: Анализ снимков (вне главного потока)

class Analyzer(context: Context, private val resolver: ContentResolver) : AutoCloseable {
    private val embedder: ImageEmbedder = ImageEmbedder.createFromOptions(
        context,
        ImageEmbedder.ImageEmbedderOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetBuffer(model(context)).build())
            .setRunningMode(RunningMode.IMAGE)
            .setL2Normalize(true)
            .build(),
    )

    override fun close() = embedder.close()

    fun embed(bitmap: Bitmap): Embedding? = runCatching {
        embedder.embed(BitmapImageBuilder(bitmap).build()).embeddingResult().embeddings().firstOrNull()
    }.getOrNull()

    /** Снимки list - от старых к новым. Каждый сравнивается с несколькими снятыми перед ним. */
    suspend fun process(range: IntRange, list: List<Media>): Map<Long, PhotoPrint> {
        val prints = HashMap<Int, Embedding?>()
        val out = HashMap<Long, PhotoPrint>()
        for (i in range) {
            currentCoroutineContext().ensureActive()
            val m = list[i]
            val image = thumbnail(m) ?: continue
            val near = HashMap<Long, Float>()
            if (!m.screenshot && m.date > 0) {
                val mine = embed(image)
                prints[i] = mine
                if (mine != null) {
                    var j = i - 1
                    while (j >= 0 && j >= i - NEIGHBOURS) {
                        val other = list[j]
                        if (other.date <= 0 || m.date - other.date > WINDOW) break
                        if (!other.screenshot) {
                            if (j !in prints) prints[j] = thumbnail(other)?.let { b -> embed(b).also { b.recycle() } }
                            val theirs = prints[j]
                            if (theirs != null) {
                                near[other.id] = (1 - ImageEmbedder.cosineSimilarity(mine, theirs)).toFloat()
                            }
                        }
                        j--
                    }
                }
            }
            out[m.id] = PhotoPrint(hash(image), near, score(image))
            image.recycle()
            prints.remove(i - NEIGHBOURS)
        }
        return out
    }

    private fun thumbnail(m: Media): Bitmap? {
        val b = Gallery.thumbnail(resolver, m, 300) ?: return null
        if (b.config == Bitmap.Config.ARGB_8888) return b
        return b.copy(Bitmap.Config.ARGB_8888, false).also { b.recycle() }
    }

    companion object {
        const val MODEL = "embedder.tflite"

        @Volatile private var bytes: ByteArray? = null

        /** Модель MobileNet V3 из папки assets, прочитанная в память один раз. */
        private fun model(context: Context): java.nio.ByteBuffer {
            val data = bytes ?: context.assets.open(MODEL).use { it.readBytes() }.also { bytes = it }
            return java.nio.ByteBuffer.allocateDirect(data.size).order(java.nio.ByteOrder.nativeOrder()).put(data).apply { rewind() }
        }
        /** Сравниваем только со снятым за последние 10 минут. */
        const val WINDOW = 600_000L
        const val NEIGHBOURS = 5

        private fun gray(bitmap: Bitmap): Triple<FloatArray, Int, Int> {
            val w = bitmap.width
            val h = bitmap.height
            val px = IntArray(w * h)
            bitmap.getPixels(px, 0, w, 0, 0, w, h)
            val g = FloatArray(w * h)
            for (k in px.indices) {
                val c = px[k]
                g[k] = 0.299f * (c shr 16 and 255) + 0.587f * (c shr 8 and 255) + 0.114f * (c and 255)
            }
            return Triple(g, w, h)
        }

        /** Снимок сжимается до 17×16 серых точек, каждая сравнивается с соседней. */
        fun hash(bitmap: Bitmap): LongArray {
            val (g, w, h) = gray(bitmap)
            return hashOf(g, w, h)
        }

        fun hashOf(g: FloatArray, w: Int, h: Int): LongArray {
            val cw = 17
            val ch = 16
            val cells = FloatArray(cw * ch)
            for (cy in 0 until ch) {
                val y0 = cy * h / ch
                val y1 = maxOf(y0 + 1, (cy + 1) * h / ch)
                for (cx in 0 until cw) {
                    val x0 = cx * w / cw
                    val x1 = maxOf(x0 + 1, (cx + 1) * w / cw)
                    var sum = 0f
                    for (y in y0 until y1) for (x in x0 until x1) sum += g[y * w + x]
                    cells[cy * cw + cx] = sum / ((y1 - y0) * (x1 - x0))
                }
            }
            val words = LongArray(4)
            for (y in 0 until ch) for (x in 0 until 16) {
                val bit = y * 16 + x
                // Запас в 2 ступени, чтобы шум сжатия на ровном фоне не мешал.
                if (cells[y * cw + x] > cells[y * cw + x + 1] + 2) words[bit / 64] = words[bit / 64] or (1L shl (bit % 64))
            }
            return words
        }

        /** Резкость (разброс лапласиана) и экспозиция: мутные и тёмные кадры проигрывают. */
        fun score(bitmap: Bitmap): Float {
            val (g, w, h) = gray(bitmap)
            if (w < 3 || h < 3) return 0f
            var sum = 0.0
            var sq = 0.0
            var mean = 0.0
            var n = 0
            for (y in 1 until h - 1) for (x in 1 until w - 1) {
                val k = y * w + x
                val lap = 4 * g[k] - g[k - 1] - g[k + 1] - g[k - w] - g[k + w]
                sum += lap
                sq += lap * lap
                mean += g[k]
                n++
            }
            val variance = sq / n - (sum / n) * (sum / n)
            val sharp = (ln(1 + variance) / ln(1 + 3000.0)).coerceIn(0.0, 1.0)
            val m = mean / n
            val light = when {
                m < 45 -> (45 - m) / 45
                m > 215 -> (m - 215) / 40
                else -> 0.0
            }
            return (sharp - 0.3 * light).coerceIn(0.0, 1.0).toFloat()
        }
    }
}

// MARK: Поиск групп по найденному

object Groups {
    fun similar(list: List<Media>, cache: Map<Long, PhotoPrint>, limit: Float): List<PhotoGroup> {
        val index = HashMap<Long, Int>()
        for ((i, m) in list.withIndex()) index[m.id] = i
        val near = list.map { m ->
            val out = HashMap<Int, Float>()
            for ((other, d) in cache[m.id]?.near ?: emptyMap()) index[other]?.let { out[it] = d }
            out
        }
        return build(Grouper.seriesGroups(near, limit), list)
    }

    fun copies(list: List<Media>, cache: Map<Long, PhotoPrint>): List<PhotoGroup> {
        val infos = list.map { CopyInfo(cache[it.id]?.hash ?: LongArray(0), it.width, it.height, it.date.takeIf { d -> d > 0 }) }
        return build(Grouper.copyGroups(infos), list)
    }

    private fun build(groups: List<List<Int>>, list: List<Media>) =
        Grouper.order(groups).map { g -> PhotoGroup(list[g[0]].id, g.map { list[it] }) }
}

// MARK: Управление проверкой

class Scanner(private val context: Context, private val scope: CoroutineScope) {
    var running by mutableStateOf(false); private set
    var done by mutableStateOf(0); private set
    var total by mutableStateOf(0); private set
    /** Снимки, уменьшенных копий которых не удалось прочитать. */
    var skipped by mutableStateOf(0); private set
    var similar by mutableStateOf<List<PhotoGroup>>(emptyList()); private set
    var copies by mutableStateOf<List<PhotoGroup>>(emptyList()); private set
    var ready by mutableStateOf(false); private set
    var failed by mutableStateOf<String?>(null); private set

    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var limit by mutableStateOf(prefs.getFloat("limit", DEFAULT_LIMIT))
        private set

    fun changeLimit(value: Float) {
        limit = value
        prefs.edit().putFloat("limit", value).apply()
    }

    private val disk = Disk(context)
    private var cache = HashMap<Long, PhotoPrint>()
    private var cacheLoaded = false
    private var job: Job? = null

    /** От старых к новым: каждый снимок сравнивается с предыдущими. */
    private fun images(items: List<Media>) = items.asReversed().filter { !it.video }

    private suspend fun loadCache() {
        if (cacheLoaded) return
        cache = withContext(Dispatchers.IO) { readCache() }
        cacheLoaded = true
    }

    private fun readCache(): HashMap<Long, PhotoPrint> = disk.read("prints") { s ->
        if (s.readInt() != VERSION) return@read HashMap()
        val n = s.readInt()
        val out = HashMap<Long, PhotoPrint>(n * 2)
        repeat(n) {
            val id = s.readLong()
            val hash = LongArray(4) { s.readLong() }
            val score = s.readFloat()
            val k = s.readInt()
            val near = HashMap<Long, Float>(k * 2)
            repeat(k) { near[s.readLong()] = s.readFloat() }
            out[id] = PhotoPrint(hash, near, score)
        }
        out
    } ?: HashMap()

    private suspend fun saveCache() {
        val snapshot = HashMap(cache)
        withContext(Dispatchers.IO) {
            disk.write("prints") { s ->
                s.writeInt(VERSION)
                s.writeInt(snapshot.size)
                for ((id, p) in snapshot) {
                    s.writeLong(id)
                    for (v in p.hash) s.writeLong(v)
                    s.writeFloat(p.score)
                    s.writeInt(p.near.size)
                    for ((o, d) in p.near) { s.writeLong(o); s.writeFloat(d) }
                }
            }
        }
    }

    fun start(items: List<Media>, onRunning: (Boolean) -> Unit = {}) {
        if (running) return
        running = true
        failed = null
        onRunning(true)
        job = scope.launch {
            try {
                scan(items)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                failed = e.message ?: e.toString()
            } finally {
                withContext(kotlinx.coroutines.NonCancellable) {
                    saveCache()
                    rebuild(images(items))
                }
                running = false
                onRunning(false)
            }
        }
    }

    private suspend fun scan(items: List<Media>) {
        loadCache()
        val list = images(items)
        total = list.size
        done = list.count { it.id in cache }
        skipped = 0

        val chunks = ArrayList<IntRange>()
        var i = 0
        while (i < list.size) {
            if (list[i].id in cache) { i++; continue }
            var end = i
            while (end < list.size && end - i < 48 && list[end].id !in cache) end++
            chunks.add(i until end)
            i = end
        }
        chunks.reverse() // сначала свежие

        val queue = Channel<IntRange>(Channel.UNLIMITED)
        chunks.forEach { queue.trySend(it) }
        queue.close()
        var finished = 0
        val resolver = context.contentResolver
        coroutineScope {
            (0 until WORKERS).map {
                async(Dispatchers.Default) {
                    Analyzer(context, resolver).use { analyzer ->
                        for (range in queue) {
                            val found = analyzer.process(range, list)
                            withContext(Dispatchers.Main) {
                                cache.putAll(found)
                                done += found.size
                                skipped += range.count() - found.size
                                finished++
                                if (finished % 60 == 0) {
                                    saveCache()
                                    rebuild(list)
                                }
                            }
                        }
                    }
                }
            }.awaitAll()
        }
    }

    fun stop() { job?.cancel() }

    /** Показать то, что нашли в прошлый раз, или применить новую строгость. */
    suspend fun refresh(items: List<Media>) {
        loadCache()
        val list = images(items)
        if (!running) {
            total = list.size
            done = list.count { it.id in cache }
        }
        rebuild(list)
    }

    fun score(m: Media) = cache[m.id]?.score ?: 0f

    /**
     * Лучший кадр: сначала «Избранное», затем резкость, затем размер в пикселях.
     * У копий картинка одна и та же, поэтому решает размер: оригинал важнее сжатой копии.
     */
    fun best(list: List<Media>, copies: Boolean = false): Media? = list.maxWithOrNull { a, b ->
        when {
            a.favorite != b.favorite -> if (a.favorite) 1 else -1
            copies -> {
                val p = a.width.toLong() * a.height
                val q = b.width.toLong() * b.height
                if (p != q) p.compareTo(q)
                // При равенстве остаётся более ранний.
                else -(a.date.compareTo(b.date))
            }
            else -> {
                val x = score(a)
                val y = score(b)
                if (abs(x - y) > 0.02f) x.compareTo(y)
                else (a.width.toLong() * a.height).compareTo(b.width.toLong() * b.height)
            }
        }
    }

    /** Программу сворачивают: не теряем проверенное. */
    fun saveNow() {
        if (running) scope.launch { saveCache() }
    }

    private suspend fun rebuild(list: List<Media>) {
        val snapshot = HashMap(cache)
        val border = limit
        val result = withContext(Dispatchers.Default) {
            Groups.similar(list, snapshot, border) to Groups.copies(list, snapshot)
        }
        similar = result.first
        copies = result.second
        ready = true
    }

    companion object {
        const val VERSION = 1
        const val WORKERS = 3
        /**
         * Замер на 400 настоящих фото (tools/android_calibrate.py, модель MobileNet V3 small):
         * при 0.25 находится 99.9 % кадров серии, а из 7 885 пар разных фото одного сюжета
         * не спутана ни одна. 0.12 - только почти одинаковые, 0.4 - свободнее (ошибки ~0.3 %).
         */
        const val DEFAULT_LIMIT = 0.25f
        const val MIN_LIMIT = 0.12f
        const val MAX_LIMIT = 0.4f
    }
}
