package com.photosweep.app

import java.time.LocalDate
import java.time.temporal.ChronoUnit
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

data class Place(val image: Int, private val nameRu: String, private val thawedRu: String) {
    val name: String get() = t(nameRu)
    val thawed: String get() = t(thawedRu)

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

// MARK: Сезоны: каждые три месяца мир Огонька снова засыпает под снегом

enum class SeasonKind(private val ru: String) {
    Winter("Зима"), Spring("Весна"), Summer("Лето"), Autumn("Осень");

    val title: String get() = t(ru)
}

/**
 * Время года по календарю: зима — декабрь, январь, февраль; весна — март–май и так далее.
 * Номер = год · 4 + время года. Декабрьская зима относится к следующему году: зима 2026–2027 — это 2027 · 4.
 */
data class Season(val id: Int) {
    val kind: SeasonKind get() = SeasonKind.entries[Math.floorMod(id, 4)]
    val year: Int get() = Math.floorDiv(id, 4)

    /** Первый день сезона. */
    val start: LocalDate
        get() = when (kind) {
            SeasonKind.Winter -> LocalDate.of(year - 1, 12, 1)
            SeasonKind.Spring -> LocalDate.of(year, 3, 1)
            SeasonKind.Summer -> LocalDate.of(year, 6, 1)
            SeasonKind.Autumn -> LocalDate.of(year, 9, 1)
        }

    /** Первый день следующего сезона. */
    val end: LocalDate get() = Season(id + 1).start

    val title: String get() = if (kind == SeasonKind.Winter) "${kind.title} ${year - 1}–$year" else "${kind.title} $year"

    fun daysLeft(today: LocalDate): Int = ChronoUnit.DAYS.between(today, end).toInt()

    companion object {
        fun of(d: LocalDate): Season {
            val (y, k) = when (d.monthValue) {
                12 -> d.year + 1 to 0
                1, 2 -> d.year to 0
                in 3..5 -> d.year to 1
                in 6..8 -> d.year to 2
                else -> d.year to 3
            }
            return Season(y * 4 + k)
        }

        fun now(): Season = of(LocalDate.now())
    }
}

/** Звезда прошедшего сезона: сколько тогда освободили. Чем больше мест отогрели, тем ярче она светит. */
data class SeasonStar(val season: Int, val freed: Long) {
    val places: Int get() = minOf((freed / Place.STEP).toInt(), Place.COUNT)

    /** 0 — искорка, 1 — звезда, 2 — большая звезда, 3 — сияющая (весь мир согрет). */
    val glow: Int get() = when { places >= Place.COUNT -> 3; places >= 4 -> 2; places >= 1 -> 1; else -> 0 }

    companion object {
        fun encode(list: List<SeasonStar>) = list.joinToString(";") { "${it.season}:${it.freed}" }
        fun decode(text: String): List<SeasonStar> = text.split(';').mapNotNull { part ->
            val bits = part.split(':')
            if (bits.size != 2) return@mapNotNull null
            SeasonStar(bits[0].toIntOrNull() ?: return@mapNotNull null, bits[1].toLongOrNull() ?: return@mapNotNull null)
        }
    }
}

/** Что хранится о сезонах: какой сейчас, сколько было освобождено к его началу и звёзды прошлых. id = 0 — ещё ни разу. */
data class SeasonState(val id: Int, val base: Long, val stars: List<SeasonStar>) {
    /** Освобождено в текущем сезоне. */
    fun freed(total: Long): Long = (total - base).coerceAtLeast(0)
}

/**
 * Пришёл ли новый сезон. Если да — прошлый становится звездой (если в нём что-то освободили),
 * а отсчёт тепла начинается заново. Возвращает новое состояние и звезду, которую надо отпраздновать.
 * При первом запуске (или после обновления со старой версии) уже освобождённое засчитывается текущему сезону.
 */
fun rollSeason(state: SeasonState, total: Long, now: Season): Pair<SeasonState, SeasonStar?> {
    if (state.id == now.id) return state to null
    if (state.id == 0) return SeasonState(now.id, 0, state.stars) to null
    val star = SeasonStar(state.id, state.freed(total))
    val stars = if (star.freed > 0) (state.stars + star).takeLast(200) else state.stars
    return SeasonState(now.id, total, stars) to star.takeIf { it.freed > 0 }
}

// MARK: Мелочи

fun files(n: Int) = plural(n, "файл", "файла", "файлов")

/** 24 318 - с тонким пробелом между разрядами. */
fun number(n: Long): String =
    if (I18n.lang == "ru") String.format(Locale.forLanguageTag("ru"), "%,d", n).replace('\u00A0', ' ').replace(',', ' ')
    else java.text.NumberFormat.getIntegerInstance(I18n.locale).format(n)

/** Как в «Файлах»: 1 000 байт в килобайте. */
fun fileSize(bytes: Long): String {
    fun f(v: Double, unit: String): String {
        val digits = if (v >= 100) 0 else 1
        val text = String.format(I18n.locale, "%.${digits}f", v).removeSuffix(",0").removeSuffix(".0")
        return "$text ${t(unit)}"
    }
    return when {
        bytes < 1000 -> t("{0} байт", bytes)
        bytes < 1_000_000 -> t("{0} КБ", bytes / 1000)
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
