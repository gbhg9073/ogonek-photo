package com.photosweep.app

import java.util.Locale
import kotlin.math.abs

// Чистая логика без Android: её проверяют тесты на компьютере.

// MARK: Поиск групп

/** Всё, что нужно для поиска копий, без обращений к галерее. */
data class CopyInfo(val hash: LongArray, val width: Int, val height: Int, val date: Long?)

object Grouper {
    /** Сколько точек из 256 может отличаться у копии (как в версии для iPhone). */
    const val ALLOWED = 7

    /**
     * Снимок входит в серию, только если похож на всех её соседей, а не на одного:
     * иначе по цепочке «каждый чуть похож на предыдущий» склеились бы совсем разные кадры.
     * near[i] - расстояния до более ранних снимков (ключ - их номер).
     */
    fun seriesGroups(near: List<Map<Int, Float>>, limit: Float): List<List<Int>> {
        val groups = mutableListOf<MutableList<Int>>()
        val place = HashMap<Int, Int>()
        for (i in near.indices) {
            val close = near[i].entries.filter { it.key < i && it.value <= limit }
                .sortedWith(compareBy<Map.Entry<Int, Float>> { it.value }.thenByDescending { it.key })
            val home = close.mapNotNull { place[it.key] }.firstOrNull { g ->
                near[i].all { (k, d) -> place[k] != g || d <= limit }
            }
            if (home != null) {
                groups[home].add(i)
                place[i] = home
            } else {
                place[i] = groups.size
                groups.add(mutableListOf(i))
            }
        }
        return groups.filter { it.size > 1 }
    }

    fun copyGroups(infos: List<CopyInfo>): List<List<Int>> {
        val sets = UnionFind(infos.size)
        // 256 точек делятся на 8 частей. Если отличий не больше 7,
        // хотя бы одна часть совпадёт полностью: сравниваем только такие пары.
        val buckets = HashMap<Long, MutableList<Int>>()
        for ((i, info) in infos.withIndex()) {
            if (info.hash.size != 4) continue
            // Почти однотонные снимки похожи на что угодно - пропускаем.
            val ones = info.hash.sumOf { java.lang.Long.bitCount(it) }
            if (ones <= 20 || ones >= 236) continue
            for (part in 0 until 8) {
                val value = (info.hash[part / 2] ushr (part % 2 * 32)) and 0xFFFF_FFFFL
                if (value == 0L || value == 0xFFFF_FFFFL) continue
                buckets.getOrPut((part.toLong() shl 32) or value) { mutableListOf() }.add(i)
            }
        }
        for (bucket in buckets.values) {
            if (bucket.size < 2) continue
            // В огромной корзине хватит ближайших соседей, иначе поиск затянется.
            val reach = if (bucket.size < 400) bucket.size else 100
            for (a in 0 until bucket.size - 1) {
                for (b in a + 1 until minOf(bucket.size, a + reach)) {
                    val i = bucket[a]
                    val j = bucket[b]
                    if (isCopy(infos[i], infos[j])) sets.join(i, j)
                }
            }
        }
        // Копии сверяются с самым крупным снимком группы напрямую, а не по цепочке.
        return sets.groups().mapNotNull { members ->
            val size = { i: Int -> infos[i].width.toLong() * infos[i].height }
            val main = members.maxWithOrNull(compareBy<Int> { size(it) }.thenByDescending { it }) ?: return@mapNotNull null
            val same = members.filter { it == main || isCopy(infos[main], infos[it]) }
            if (same.size > 1) same else null
        }
    }

    fun isCopy(a: CopyInfo, b: CopyInfo): Boolean {
        var diff = 0
        for (k in 0 until 4) diff += java.lang.Long.bitCount(a.hash[k] xor b.hash[k])
        if (diff > ALLOWED) return false
        val x = a.width.toDouble() / maxOf(a.height, 1)
        val y = b.width.toDouble() / maxOf(b.height, 1)
        if (abs(x - y) >= 0.02) return false
        // Одинаковый размер и съёмка с разницей до 10 минут - это серия, а не копия.
        val p = a.date
        val q = b.date
        if (a.width == b.width && a.height == b.height && p != null && q != null) {
            val gap = abs(p - q)
            if (gap > 10 && gap < 600_000) return false
        }
        return true
    }

    /** Новые группы сверху, внутри группы - по порядку съёмки. */
    fun order(groups: List<List<Int>>): List<List<Int>> =
        groups.map { it.sorted() }.sortedByDescending { it.last() }
}

class UnionFind(n: Int) {
    private val parent = IntArray(n) { it }

    fun root(x: Int): Int {
        var v = x
        while (parent[v] != v) {
            parent[v] = parent[parent[v]]
            v = parent[v]
        }
        return v
    }

    fun join(a: Int, b: Int) {
        val x = root(a)
        val y = root(b)
        if (x != y) parent[x] = y
    }

    fun groups(): List<List<Int>> {
        val out = LinkedHashMap<Int, MutableList<Int>>()
        for (i in parent.indices) out.getOrPut(root(i)) { mutableListOf() }.add(i)
        return out.values.filter { it.size > 1 }
    }
}

// MARK: Мир, который отогревает Огонёк

data class Place(val image: Int, val name: String, val thawed: String) {
    companion object {
        val all = listOf(
            Place(R.drawable.place1, "Замёрзший лес", "Лес проснулся"),
            Place(R.drawable.place2, "Старая мельница", "Мельница снова крутится"),
            Place(R.drawable.place3, "Ледяное море", "На море вернулась весна"),
            Place(R.drawable.place4, "Спящий городок", "В городке зажглись окна"),
            Place(R.drawable.place5, "Маяк", "Маяк снова светит"),
            Place(R.drawable.place6, "Долина звездопада", "Над долиной рассвет"),
            Place(R.drawable.place7, "Город над облаками", "В небе снова фонарики"),
            Place(R.drawable.place8, "Небесная лестница", "Весь мир согрет"),
        )

        /** Каждые 5 ГБ освобождённого места отогревают одно место. */
        const val STEP = 5_000_000_000L
        const val COUNT = 8
    }
}

class Journey(freed: Long) {
    val index: Int
    /** 0 - зима, 1 - всё оттаяло. */
    val warmth: Double
    val left: Long
    val finished: Boolean

    init {
        val passed = (freed / Place.STEP).toInt()
        finished = passed >= Place.COUNT
        index = minOf(passed, Place.COUNT - 1)
        val inside = freed % Place.STEP
        warmth = if (finished) 1.0 else inside.toDouble() / Place.STEP
        left = if (finished) 0 else Place.STEP - inside
    }

    val place: Place get() = Place.all[index]
}

// MARK: Мелочи

/** 1 файл, 2 файла, 5 файлов */
fun plural(n: Int, one: String, few: String, many: String): String {
    val a = n % 10
    val b = n % 100
    val word = when {
        a == 1 && b != 11 -> one
        a in 2..4 && b !in 12..14 -> few
        else -> many
    }
    return "${number(n.toLong())} $word"
}

fun files(n: Int) = plural(n, "файл", "файла", "файлов")

/** 24 318 - с тонким пробелом между разрядами. */
fun number(n: Long): String = String.format(Locale.forLanguageTag("ru"), "%,d", n).replace('\u00A0', ' ').replace(',', ' ')

/** Как в «Файлах»: 1 000 байт в килобайте. */
fun fileSize(bytes: Long): String {
    fun f(v: Double, unit: String): String {
        val digits = if (v >= 100) 0 else 1
        val text = String.format(Locale.forLanguageTag("ru"), "%.${digits}f", v).removeSuffix(",0")
        return "$text $unit"
    }
    return when {
        bytes < 1000 -> "$bytes байт"
        bytes < 1_000_000 -> "${bytes / 1000} КБ"
        bytes < 1_000_000_000 -> f(bytes / 1e6, "МБ")
        else -> f(bytes / 1e9, "ГБ")
    }
}

/** Пока размер не посчитан, лучше промолчать, чем показать 0 КБ. */
fun sizeSuffix(bytes: Long) = if (bytes > 0) " · " + fileSize(bytes) else ""

fun durationText(ms: Long): String {
    val s = ((ms + 500) / 1000).toInt()
    return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

/** Сначала обычные файлы, RAW - отдельно и в последнюю очередь. */
fun <T> nextBatch(list: List<T>, isRaw: (T) -> Boolean, limit: Int): List<T> {
    val plain = list.filter { !isRaw(it) }
    return (if (plain.isEmpty()) list else plain).take(limit)
}
