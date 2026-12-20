package com.photosweep.app

import android.app.Application
import android.content.Context
import android.os.Environment
import android.os.StatFs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Access { None, Partial, Full }

/** Оформление: как в системе, всегда светлое или всегда тёмное. */
enum class ThemeMode { System, Light, Dark }

/** Порядок в «Все фото подряд». */
enum class Order(private val ru: String) {
    Newest("Сначала новые"), Oldest("Сначала старые"), Biggest("Сначала тяжёлые");

    val title: String get() = t(ru)
}

sealed interface Route {
    data object Videos : Route
    data object Similar : Route
    data object Copies : Route
    data object Screenshots : Route
    data object Months : Route
    data object Trash : Route
    data object PhoneTrash : Route
    data object AllPhotos : Route
    data object Settings : Route
    data object Support : Route
    data object Guide : Route
    data object Privacy : Route
    data class OneMonth(val id: String) : Route
}

/** Итог удаления. exact: галерея сверена до и после, исчезли отмеченные файлы и только они. */
data class Deletion(val count: Int = 0, val bytes: Long = 0, val exact: Boolean = true)

class AppModel(app: Application) : AndroidViewModel(app) {
    /** Приставка к именам файлов: у тестов свои отметки. */
    var store = ""
        set(value) { field = value; disk = Disk(getApplication(), value); restore() }
    private var disk = Disk(app)
    private val resolver get() = getApplication<Application>().contentResolver
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    init { I18n.init(app, prefs.getString("lang", null) ?: I18n.systemLanguage()) }

    /** Язык уже выбран. При первом запуске программа сначала спрашивает язык. */
    var langChosen by mutableStateOf(prefs.contains("lang"))
        private set

    fun changeLanguage(code: String) {
        I18n.use(code)
        langChosen = true
        prefs.edit().putString("lang", I18n.lang).apply()
    }

    var access by mutableStateOf(Access.None)
    var loading by mutableStateOf(false); private set
    var loadedOnce by mutableStateOf(false); private set
    /** Все фото и видео, новые сверху. */
    var items by mutableStateOf<List<Media>>(emptyList()); private set
    var months by mutableStateOf<List<Month>>(emptyList()); private set
    var videos by mutableStateOf<List<Media>>(emptyList()); private set
    var screenshots by mutableStateOf<List<Media>>(emptyList()); private set
    var screenshotMonths by mutableStateOf<List<Month>>(emptyList()); private set
    var byId by mutableStateOf<Map<Long, Media>>(emptyMap()); private set

    /** Внутренняя корзина: отмечено, но ещё не удалено. */
    var marked by mutableStateOf<Set<Long>>(emptySet()); private set
    /** Просмотрено и оставлено. */
    var kept by mutableStateOf<Set<Long>>(emptySet()); private set
    /** Группы похожих, по которым решение уже принято. */
    var settled by mutableStateOf<Set<Long>>(emptySet()); private set
    /** Сколько всего освобождено за всё время: это тепло для мира Огонька. */
    var freed by mutableStateOf(0L); private set
    var freeSpace by mutableStateOf(0L); private set

    /** Сезоны: каждые три месяца мир снова засыпает, а прошлый сезон становится звездой на небе. */
    var seasons by mutableStateOf(SeasonState(0, 0, emptyList())); private set
    /** Сезон только что сменился: показываем праздник со звездой. */
    var seasonFinale by mutableStateOf<SeasonStar?>(null)
    /** Освобождено в текущем сезоне: это тепло для мира Огонька. */
    val seasonFreed: Long get() = seasons.freed(freed)
    val season: Season get() = Season(seasons.id)

    /** Проверить, не пришёл ли новый сезон (при запуске и при каждом возвращении в программу). */
    fun checkSeason(now: Season = Season.now()) {
        val (next, star) = rollSeason(seasons, freed, now)
        if (next == seasons) return
        seasons = next
        saveSeasons()
        if (star != null) seasonFinale = star
    }

    private fun saveSeasons() {
        disk.saveLong("seasonId", seasons.id.toLong())
        disk.saveLong("seasonBase", seasons.base)
        disk.write("stars") { it.writeUTF(SeasonStar.encode(seasons.stars)) }
    }

    /** Для проверок: будто прошлый сезон закончился, а в нём освободили gb гигабайт; plus — ещё звёзды на небе. */
    fun demoSeason(gb: Int, extraStars: Int) {
        val now = Season.now()
        val sample = listOf(3L, 22L, 41L, 1L, 9L, 30L, 0L, 15L, 44L, 6L, 18L, 2L)
        val stars = (1..extraStars).map { SeasonStar(now.id - 1 - it, sample[(it - 1) % sample.size] * 1_000_000_000 + 400_000_000) }.reversed()
        seasons = SeasonState(now.id - 1, freed - gb * 1_000_000_000L, stars)
        checkSeason(now)
    }
    var totalSpace by mutableStateOf(0L); private set

    /** Пробный режим: за один раз удаляется не больше 10 файлов. */
    var trial by mutableStateOf(prefs.getBoolean("trial", true))
        private set

    fun changeTrial(on: Boolean) {
        trial = on
        prefs.edit().putBoolean("trial", on).apply()
    }

    var theme by mutableStateOf(ThemeMode.entries.getOrElse(prefs.getInt("theme", 0)) { ThemeMode.System })
        private set

    fun changeTheme(mode: ThemeMode) {
        theme = mode
        prefs.edit().putInt("theme", mode.ordinal).apply()
    }

    /** Размер текста поверх системного: 1 — как в телефоне, 1.15 — крупный, 1.3 — очень крупный. */
    var textScale by mutableStateOf(prefs.getFloat("textScale", 1f))
        private set

    fun changeTextScale(value: Float) {
        textScale = value
        prefs.edit().putFloat("textScale", value).apply()
    }

    /** Разрешил ли человек персональную рекламу; null — ещё не спрашивали (вопрос задаётся, только если реклама включена). */
    var adsPersonal by mutableStateOf(if (prefs.contains("adsPersonal")) prefs.getBoolean("adsPersonal", false) else null)
        private set

    fun changeAdsPersonal(on: Boolean) {
        adsPersonal = on
        prefs.edit().putBoolean("adsPersonal", on).apply()
        Ads.consent(on)
    }

    var order by mutableStateOf(Order.entries.getOrElse(prefs.getInt("order", 0)) { Order.Newest })
        private set

    fun changeOrder(value: Order) {
        order = value
        prefs.edit().putInt("order", value.ordinal).apply()
    }

    /** Скриншоты: крупно по одному (по умолчанию) или сеткой. */
    var shotsGrid by mutableStateOf(prefs.getBoolean("shotsGrid", false))
        private set

    fun changeShotsGrid(on: Boolean) {
        shotsGrid = on
        prefs.edit().putBoolean("shotsGrid", on).apply()
    }

    /** Инструкция уже показана при первом запуске. */
    var guided by mutableStateOf(prefs.getBoolean("guided", false))
        private set

    fun finishGuide() {
        guided = true
        prefs.edit().putBoolean("guided", true).apply()
    }

    /** Подсказка со стрелками показывается, пока человек ни разу не разобрал фото свайпом. */
    var swipeHint by mutableStateOf(prefs.getBoolean("swipeHint", true))
        private set

    fun changeSwipeHint(on: Boolean) {
        swipeHint = on
        prefs.edit().putBoolean("swipeHint", on).apply()
    }

    /** Сколько раз Огонька на главном экране погладили касанием (за всё время). */
    var heroTaps by mutableStateOf(prefs.getLong("heroTaps", 0L))
        private set

    fun addHeroTap(): Long {
        heroTaps += 1
        prefs.edit().putLong("heroTaps", heroTaps).apply()
        return heroTaps
    }

    /** Огонёк, который иногда выглядывает и говорит что-нибудь доброе. */
    val buddy = Buddy(prefs, viewModelScope)

    /** Все фото в выбранном порядке. */
    fun ordered(order: Order): List<Media> = when (order) {
        Order.Newest -> items
        Order.Oldest -> items.asReversed()
        Order.Biggest -> items.sortedByDescending { it.size }
    }

    val stack = mutableStateListOf<Route>()
    /** Снимок, открытый на весь экран, и итог последнего удаления: рисуются поверх всех экранов. */
    var preview by mutableStateOf<Media?>(null)
    var deleted by mutableStateOf<Deletion?>(null)
    fun open(route: Route) { stack.add(route) }
    fun back(): Boolean = when {
        preview != null -> { preview = null; true }
        deleted != null -> { deleted = null; true }
        stack.isEmpty() -> false
        else -> { stack.removeAt(stack.lastIndex); true }
    }

    private var saveJob: Job? = null

    val scanner = Scanner(app, viewModelScope)
    /** Экран не гаснет, пока идёт проверка снимков. */
    var keepAwake: (Boolean) -> Unit = {}

    fun startScan() = scanner.start(items) { keepAwake(it) }

    init { restore() }

    /** Для проверок: начать без прежних отметок. */
    fun resetAll() {
        marked = emptySet(); kept = emptySet(); settled = emptySet(); freed = 0
        seasons = SeasonState(Season.now().id, 0, emptyList())
        seasonFinale = null
        saveSeasons()
        saveNow()
    }

    fun refreshAfterResume() {
        checkSeason()
        viewModelScope.launch {
            reload()
            if (access != Access.None) loadPhoneTrash()
        }
    }

    private fun restore() {
        marked = disk.loadSet("marked")
        kept = disk.loadSet("kept")
        settled = disk.loadSet("settled")
        freed = disk.loadLong("freed")
        seasons = SeasonState(
            disk.loadLong("seasonId").toInt(), disk.loadLong("seasonBase"),
            SeasonStar.decode(disk.read("stars") { it.readUTF() } ?: ""),
        )
        seasonFinale = null
        checkSeason()
    }

    // MARK: Загрузка

    suspend fun reload() {
        if (access == Access.None || loading) return
        loading = true
        val found = withContext(Dispatchers.IO) { Gallery.load(resolver) }
        val map = HashMap<Long, Media>(found.size * 2)
        for (m in found) map[m.id] = m
        byId = map
        items = found
        val all = Gallery.months(found)
        months = all
        videos = found.filter { it.video }
        val shots = found.filter { it.screenshot }
        screenshots = shots
        screenshotMonths = all.mapNotNull { m ->
            val list = m.items.filter { it.screenshot }
            if (list.isEmpty()) null else Month(m.id, list)
        }
        // Отметки чистим только при полном доступе: при частичном
        // список неполный, и можно потерять всё отмеченное.
        if (access == Access.Full && found.isNotEmpty()) {
            val alive = marked.filterTo(HashSet()) { it in map }
            if (alive.size != marked.size) { marked = alive; scheduleSave() }
        }
        readSpace()
        loading = false
        loadedOnce = true
    }

    private fun readSpace() {
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            freeSpace = stat.availableBytes
            totalSpace = stat.totalBytes
        }
    }

    // MARK: Отметки

    fun mark(ids: Collection<Long>) {
        marked = marked + ids
        kept = kept - ids.toSet()
        scheduleSave()
    }

    fun unmark(ids: Collection<Long>) {
        marked = marked - ids.toSet()
        scheduleSave()
    }

    fun toggle(id: Long) = if (id in marked) unmark(listOf(id)) else mark(listOf(id))

    fun keep(ids: Collection<Long>) {
        kept = kept + ids
        marked = marked - ids.toSet()
        scheduleSave()
    }

    /** Один снимок группы остаётся всегда, остальные - в корзину. */
    fun keepBest(best: Long, of: List<Long>) {
        mark(of.filter { it != best })
        keep(listOf(best))
        settled = settled + of
    }

    /** Всё, что в группе не отмечено, остаётся. */
    fun keepUnmarked(of: List<Long>) {
        keep(of.filter { it !in marked })
        settled = settled + of
    }

    /** Вернуть в состояние «ещё не просмотрено». */
    fun reset(ids: Collection<Long>) {
        val set = ids.toSet()
        kept = kept - set
        marked = marked - set
        scheduleSave()
    }

    fun isNew(m: Media) = m.id !in kept && m.id !in marked

    val markedItems: List<Media>
        get() = marked.mapNotNull { byId[it] }.sortedWith(compareByDescending<Media> { it.date }.thenByDescending { it.id })

    val markedBytes: Long get() = marked.sumOf { byId[it]?.size ?: 0L }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(1000)
            saveNow()
        }
    }

    fun saveNow() {
        disk.saveSet("marked", marked)
        disk.saveSet("kept", kept)
        disk.saveSet("settled", settled)
        disk.saveLong("freed", freed)
    }

    // MARK: Удаление

    /** Что удалится следующим нажатием. */
    val nextBatch: List<Media> get() = nextBatch(markedItems, { it.raw }, if (trial) TRIAL_LIMIT else Int.MAX_VALUE)

    val nextBatchBytes: Long get() = nextBatch.sumOf { it.size }

    /** В корзине есть и обычные файлы, и RAW: RAW останутся на следующий раз. */
    val rawWaits: Boolean
        get() {
            val count = marked.count { byId[it]?.raw == true }
            return count in 1 until marked.size
        }

    /**
     * Единственное место, где что-то удаляется из галереи.
     * confirm показывает системное окно Android и возвращает true, если человек согласился.
     * Возвращает null, если удаление отменили.
     */
    suspend fun deleteMarked(confirm: suspend (List<Media>) -> Boolean): Deletion? {
        val list = nextBatch
        if (list.isEmpty()) return Deletion()
        // Если что-то пойдёт не так и программу закроют, отметки уже на диске.
        saveNow()
        val ids = list.mapTo(HashSet()) { it.id }
        val before = withContext(Dispatchers.IO) { Gallery.ids(resolver) }

        if (!confirm(list)) return null

        val after = withContext(Dispatchers.IO) { Gallery.ids(resolver) }
        val gone = list.filter { it.id !in after }
        marked = marked - gone.mapTo(HashSet()) { it.id }
        val bytes = gone.sumOf { it.size }
        freed += bytes
        saveNow()
        while (loading) delay(50)
        reload()
        val exact = (before - ids).all { it in after } && ids.none { it in after }
        return Deletion(gone.size, bytes, exact)
    }

    // MARK: Корзина телефона

    var phoneTrash by mutableStateOf<List<Media>>(emptyList()); private set

    suspend fun loadPhoneTrash() {
        phoneTrash = withContext(Dispatchers.IO) { Gallery.load(resolver, trashed = true) }
    }

    companion object {
        const val TRIAL_LIMIT = 10
    }
}
