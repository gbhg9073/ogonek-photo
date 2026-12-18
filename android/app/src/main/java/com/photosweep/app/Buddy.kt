package com.photosweep.app

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Повод заглянуть. */
enum class Moment { Greet, Idle, Swiping, Keeping, Marking, Done, Freed, Long, Tapped }

/** Как Огонёк появляется: выглядывает слева, справа, снизу, пробегает или выпрыгивает в углу. */
enum class Move { PeekLeft, PeekRight, PeekBottom, Run, Pop }

data class Visit(val id: Long, val move: Move, val text: String?, val mood: Mood, val at: Float)

/**
 * Огонёк-компаньон. Появляется иногда и по делу, говорит доброе слово и уходит сам.
 * Не закрывает кнопки надолго; можно уложить спать на час или выключить совсем.
 */
class Buddy(private val prefs: SharedPreferences, private val scope: CoroutineScope) {
    var enabled by mutableStateOf(prefs.getBoolean("buddy", true)); private set
    var sleepUntil by mutableLongStateOf(prefs.getLong("buddySleep", 0)); private set
    var visit by mutableStateOf<Visit?>(null); private set
    /** Открыто маленькое меню после касания. */
    var menu by mutableStateOf(false); private set

    /** До какого момента (uptime, мс) Огонёк остаётся на экране: каждое новое слово продлевает время. */
    var until = 0L; private set

    /** Для проверок: держать Огонька на экране дольше. */
    var testHold = 0L

    private fun holdFor(text: String?) {
        val ms = if (testHold > 0) testHold else if (text == null) 3_000L else (3_500L + text.length * 65L).coerceAtMost(9_000L)
        until = SystemClock.uptimeMillis() + ms
    }

    /** Пока с Огоньком на главном экране играют, гуляющий Огонёк не выходит. */
    private var playingUntil = 0L

    fun playing() { playingUntil = SystemClock.uptimeMillis() + 20_000 }

    /** Программа на экране (а не в фоне). */
    var foreground = true
    /** Какие появления подходят текущему экрану: на экранах со свайпами только по бокам. */
    var allowed: List<Move> = Move.entries

    private var lastVisit = 0L
    private val started = SystemClock.elapsedRealtime()
    private var greeted = false
    private var restAdvised = false
    private var swipes = 0
    private var keepStreak = 0
    private var markStreak = 0
    private var counter = 0L
    private val recent = ArrayDeque(prefs.getString("buddyRecent", "")!!.split('\n').filter { it.isNotEmpty() })

    val awake: Boolean get() = enabled && System.currentTimeMillis() >= sleepUntil

    fun changeEnabled(on: Boolean) {
        enabled = on
        sleepUntil = 0
        prefs.edit().putBoolean("buddy", on).putLong("buddySleep", 0).apply()
        if (!on) { visit = null; menu = false }
    }

    fun sleepHour() {
        sleepUntil = System.currentTimeMillis() + 3_600_000
        prefs.edit().putLong("buddySleep", sleepUntil).apply()
        say(t("Хорошо, посплю часок. Зовите, если что!"), Mood.Sleepy, force = true, ignoreSleep = true)
    }

    fun turnOff() {
        say(t("Ладно, не буду мешать. Включить меня можно в настройках."), Mood.Sleepy, force = true, ignoreSleep = true)
        enabled = false
        prefs.edit().putBoolean("buddy", false).apply()
    }

    fun wake() {
        sleepUntil = 0
        prefs.edit().putLong("buddySleep", 0).apply()
    }

    /** Касание по Огоньку: он отвечает и предлагает отдохнуть. */
    fun tapped() {
        val v = visit ?: return
        menu = true
        visit = v.copy(text = pick(Phrases.tapped), mood = Mood.Cheer)
        until = SystemClock.uptimeMillis() + 20_000
    }

    fun another() {
        val v = visit ?: return
        menu = false
        val text = pick(Phrases.idle + Phrases.seasonal())
        visit = v.copy(text = text)
        holdFor(text)
    }

    fun closeMenu() { menu = false }

    /** Отсчёт времени на чтение начинается, когда Огонёк уже показался. */
    fun restart() { if (!menu) holdFor(visit?.text) }

    fun dismiss() { menu = false; visit = null }

    fun finished(id: Long) {
        if (visit?.id == id) { visit = null; menu = false }
    }

    // MARK: Поводы

    fun onSwipe(delete: Boolean) {
        swipes++
        if (delete) { markStreak++; keepStreak = 0 } else { keepStreak++; markStreak = 0 }
        when {
            keepStreak == 12 -> moment(Moment.Keeping)
            markStreak == 15 -> moment(Moment.Marking)
            swipes % 35 == 0 -> moment(Moment.Swiping)
        }
    }

    /** Через delayMs, чтобы не мешать окну, которое ещё закрывается. */
    fun later(m: Moment, delayMs: Long) {
        scope.launch { delay(delayMs); moment(m, force = true) }
    }

    /** Тихий таймер: раз в пару минут. */
    fun idle(onSwipeScreen: Boolean) {
        val minutes = (SystemClock.elapsedRealtime() - started) / 60_000
        when {
            !greeted -> { greeted = true; moment(Moment.Greet) }
            minutes >= 15 && !restAdvised -> { restAdvised = true; moment(Moment.Long) }
            onSwipeScreen && Random.nextFloat() < 0.5f -> moment(Moment.Swiping)
            else -> moment(Moment.Idle)
        }
    }

    fun moment(m: Moment, force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastVisit < 25_000) return
        // Иногда Огонёк просто выглядывает молча и машет лучиками.
        val silent = m == Moment.Idle && Random.nextFloat() < 0.15f
        val text = if (silent) null else pick(Phrases.forMoment(m))
        val mood = when (m) {
            Moment.Done, Moment.Freed, Moment.Keeping -> Mood.Cheer
            else -> Mood.Happy
        }
        say(text, mood, force)
    }

    private fun say(text: String?, mood: Mood, force: Boolean, ignoreSleep: Boolean = false) {
        if (!foreground || (!ignoreSleep && !awake)) return
        if (!ignoreSleep && SystemClock.uptimeMillis() < playingUntil) return
        if (visit != null && !force) return
        val current = visit
        // Если Огонёк уже на экране, он не убегает, а просто говорит новое.
        if (current != null) {
            visit = current.copy(text = text, mood = mood)
            menu = false
            holdFor(text)
            return
        }
        lastVisit = SystemClock.elapsedRealtime()
        val moves = allowed.ifEmpty { listOf(Move.PeekLeft, Move.PeekRight) }
        visit = Visit(++counter, moves.random(), text, mood, Random.nextFloat())
        holdFor(text)
    }

    /** Случайная фраза, которой не было среди последних сорока. */
    private fun pick(list: List<String>): String {
        val fresh = list.filter { it !in recent }
        val text = (fresh.ifEmpty { list }).random()
        recent.addLast(text)
        while (recent.size > 40) recent.removeFirst()
        prefs.edit().putString("buddyRecent", recent.joinToString("\n")).apply()
        return t(text)
    }
}

// MARK: Что говорит Огонёк

object Phrases {
    val idle = listOf(
        "Как хорошо, что вы заглянули!",
        "Я тут, рядом. Если что, зовите.",
        "Тёплого вам дня!",
        "Каждое лишнее фото как маленькая снежинка. Растопим?",
        "У вас красивые фотографии.",
        "Не спешите. Порядок любит спокойствие.",
        "Хотите, погрею вам ладошки?",
        "Знаете, что я люблю? Когда тепло и уютно.",
        "Можно я посижу тут немножко?",
        "Иногда одной хорошей фотографии достаточно.",
        "Улыбнитесь! От улыбки становится теплее.",
        "Без вашего «да» я ничего не удаляю. Честно.",
        "Удалённое ещё 30 дней можно вернуть. Я присмотрю.",
        "Пусть в телефоне будет место для новых радостей.",
        "Давайте сделаем ещё чуть-чуть и отдохнём.",
        "Порядок в телефоне, порядок в голове.",
        "Я сегодня особенно тёплый.",
        "Привет-привет!",
        "Вам идёт хорошее настроение.",
        "Тук-тук! Это я, Огонёк.",
        "Я только посмотреть, как у вас дела.",
        "Нажмите на фото, и я покажу его крупно.",
        "Здесь уютно. Спасибо вам.",
        "Смотрите, как я умею сиять!",
        "Открою секрет: снег тает от добрых дел.",
        "Я вас не отвлекаю? Я тихонько.",
        "Мне нравится разбирать фото вместе с вами.",
        "Каждый шаг уже немало.",
        "Где-то оттаивает ещё одно место. Чувствуете?",
        "Можно не всё сразу. Хоть по чуть-чуть.",
        "С вами мир становится теплее.",
        "Ой, я задремал. А вы тут трудитесь!",
        "Я посвечу, чтобы было лучше видно.",
        "Вот бы чашечку какао…",
        "Самое дорогое сохраним, а лишнее отпустим.",
        "Влево — в корзину, вправо — оставить. Проще простого!",
        "Корзина ещё не удаление. Можно передумать.",
        "Как здорово, что мы вместе.",
        "Всё будет хорошо.",
        "Сегодня отличный день для порядка.",
        "Мне тепло, когда вы рядом.",
        "Не торопитесь, я подожду.",
        "Ваша галерея как альбом с историями.",
        "Если устанете, просто закройте программу. Всё запомнится.",
        "Я помню, что вы уже посмотрели. Начнём с нового.",
        "Видео бывают очень тяжёлыми. Загляните в «Тяжёлые видео».",
        "Похожие кадры я нахожу сам. Вам останется выбрать лучший.",
        "Скриншоты часто копятся незаметно. Проверим?",
    )

    val swiping = listOf(
        "Ловко у вас получается!",
        "Ух, как быстро! Настоящий мастер.",
        "Так держать!",
        "Ещё немного, и всё будет разобрано.",
        "Вы отлично справляетесь.",
        "Вжух! И порядок.",
        "Я едва успеваю следить!",
        "Красота! Едем дальше.",
        "Пальчик не устал?",
        "Смотрите, снег уже подтаивает.",
        "Вы листаете, а мне теплеет.",
        "Ошиблись? Есть кнопка «Отменить».",
        "Ничего не удалится без вашего «да».",
        "Здорово! Продолжаем?",
        "Каждое фото на своём месте.",
        "Я рядом, листайте спокойно.",
    )

    val keeping = listOf(
        "Как много хороших воспоминаний!",
        "Ой, какой кадр! Я бы тоже оставил.",
        "Вижу, вам дороги эти моменты.",
        "Хорошие фото пусть живут.",
        "Пусть остаются: они согревают.",
        "Какие тёплые воспоминания!",
    )

    val marking = listOf(
        "Корзина наполняется. Удалите, когда будете готовы.",
        "Не волнуйтесь, всё отмеченное лежит в корзине.",
        "Корзина подождёт, сколько нужно.",
        "Лишнее в корзину, нужное на место.",
        "Освобождаем место для нового!",
    )

    val done = listOf(
        "Ура! Всё разобрано!",
        "Готово! Вы молодец.",
        "Вот это порядок! Мне сразу стало теплее.",
        "Можно гордиться!",
        "Чисто, светло и тепло. Спасибо!",
        "Отличная работа! Можно отдохнуть.",
    )

    val freed = listOf(
        "Место освободилось! Чувствуете, как потеплело?",
        "Спасибо! Снег тает прямо на глазах.",
        "Теперь в телефоне просторно, как весной.",
        "Ещё немного, и следующее место оттает.",
        "Ура! Стало теплее.",
    )

    val rest = listOf(
        "Мы давно разбираем фото. Может, перерыв?",
        "Пора размяться! Потянитесь вместе со мной.",
        "Глазки устали? Посмотрите в окно минутку.",
        "Попейте водички. Я подожду.",
        "Отдых тоже часть работы.",
    )

    val tapped = listOf(
        "Ой! Щекотно!",
        "Да-да? Я слушаю.",
        "Хи-хи, вы меня нашли!",
        "Привет! Чем помочь?",
        "Ой, вы меня заметили!",
        "Я тут! Что такое?",
    )

    private val morning = listOf(
        "Доброе утро! Солнышко уже проснулось, и я тоже.",
        "Утро — хорошее время для маленьких дел.",
        "С добрым утром! Как спалось?",
        "Доброе утро! Чай уже пьёте?",
    )
    private val day = listOf(
        "Добрый день!",
        "Хорошего вам дня!",
        "Перерыв? Самое время разобрать пару фото.",
    )
    private val evening = listOf(
        "Добрый вечер! Уютного вам вечера.",
        "Вечер — время пледов и тихих дел.",
        "Добрый вечер! Я зажёгся специально для вас.",
    )
    private val night = listOf(
        "Уже поздно. Не забудьте отдохнуть.",
        "Ночь на дворе… Может, пора спать?",
        "Тсс… Все спят. Давайте тихонько.",
        "Глазкам тоже нужен отдых. Спокойной ночи!",
    )

    /** Фразы под время года, праздники и выходные. */
    fun seasonal(now: Calendar = Calendar.getInstance()): List<String> {
        val month = now.get(Calendar.MONTH) + 1
        val date = now.get(Calendar.DAY_OF_MONTH)
        val out = mutableListOf<String>()
        when (month) {
            12, 1, 2 -> out += listOf(
                "За окном зима, а у нас тепло.",
                "Снежинки за окном красивые, а в телефоне лишние.",
                "Зимой особенно хочется тепла. Я помогу.",
            )
            3, 4, 5 -> out += listOf("Весна! Всё оттаивает, и мы тоже.", "Весной хочется лёгкости. И в телефоне тоже.")
            6, 7, 8 -> out += listOf("Лето! Самое время для новых фотографий.", "Летом столько солнца! Почти как я.")
            else -> out += listOf("Осень. Укутайтесь потеплее, а я посвечу.", "Осенью так уютно с чашкой чая.")
        }
        if (month == 12 && date >= 15) out += listOf(
            "Скоро праздники! Пусть в телефоне хватит места для новых фото.",
            "Новый год, новые фото. Освободим для них место?",
            "С наступающим! Желаю тепла и чудес.",
        )
        if (month == 1 && date <= 10) out += listOf("С Новым годом! Пусть он будет тёплым.", "Новогодние фото уже есть? Оставьте самые лучшие!")
        val weekday = now.get(Calendar.DAY_OF_WEEK)
        if (weekday == Calendar.SATURDAY || weekday == Calendar.SUNDAY) out += listOf("Выходные! Можно никуда не спешить.", "Хороших выходных!")
        return out
    }

    fun greeting(now: Calendar = Calendar.getInstance()): List<String> = when (now.get(Calendar.HOUR_OF_DAY)) {
        in 5..10 -> morning
        in 11..16 -> day
        in 17..21 -> evening
        else -> night
    }

    fun forMoment(m: Moment): List<String> = when (m) {
        Moment.Greet -> greeting()
        Moment.Idle -> if (Random.nextFloat() < 0.3f) seasonal() + greeting() else idle
        Moment.Swiping -> swiping
        Moment.Keeping -> keeping
        Moment.Marking -> marking
        Moment.Done -> done
        Moment.Freed -> freed
        Moment.Long -> rest
        Moment.Tapped -> tapped
    }

    val count: Int get() = idle.size + swiping.size + keeping.size + marking.size + done.size + freed.size + rest.size +
        tapped.size + morning.size + day.size + evening.size + night.size + 20
}

// MARK: Огонёк на экране

/** Слой поверх экранов. Сам слой касаний не ловит: нажимается только Огонёк и его облачко. */
@Composable
fun BuddyLayer(model: AppModel, onSwipeScreen: Boolean) {
    val buddy = model.buddy
    buddy.allowed = if (onSwipeScreen) listOf(Move.PeekLeft, Move.PeekRight)
    else if (model.marked.isEmpty()) Move.entries
    else listOf(Move.PeekLeft, Move.PeekRight, Move.Run, Move.Pop)
    val swipeNow = onSwipeScreen
    LaunchedEffect(buddy.enabled, buddy.sleepUntil) {
        if (!buddy.enabled) return@LaunchedEffect
        val wait = buddy.sleepUntil - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        delay(Random.nextLong(9_000, 16_000))
        while (true) {
            if (buddy.visit == null) buddy.idle(swipeNow)
            delay(Random.nextLong(75_000, 150_000))
        }
    }
    val v = buddy.visit ?: return
    // Перешли на экран, где это место мешает (например, кнопки свайпов внизу): Огонёк сразу уходит.
    if (v.move !in buddy.allowed) {
        LaunchedEffect(v.id) { buddy.dismiss() }
        return
    }
    key(v.id) { VisitView(buddy, v) }
}

@Composable
private fun VisitView(buddy: Buddy, v: Visit) {
    val show = remember { Animatable(0f) }
    val run = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // Ждём, пока прочитают: время продлевается, если Огонёк сказал новое или открыто меню.
        suspend fun stay() {
            while (SystemClock.uptimeMillis() < buddy.until) delay(200)
            buddy.closeMenu()
        }
        if (v.move == Move.Run) {
            run.animateTo(0.5f, tween(1_700, easing = LinearEasing))
            show.snapTo(1f)
            buddy.restart()
            stay()
            show.snapTo(0f)
            run.animateTo(1f, tween(1_700, easing = LinearEasing))
        } else {
            show.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 220f))
            buddy.restart()
            stay()
            show.animateTo(0f, tween(450, easing = FastOutSlowInEasing))
        }
        buddy.finished(v.id)
    }

    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val density = LocalDensity.current
        val w = maxWidth.value
        val h = maxHeight.value
        val s = 88f
        val p = show.value
        val r = run.value
        val reverse = v.at > 0.5f
        // Где Огонёк и куда смотрит облачко (центр Огонька в dp).
        val x: Float
        val y: Float
        var tilt = 0f
        var scale = 1f
        when (v.move) {
            Move.PeekLeft -> { x = -s / 2 + p * s * 0.62f; y = h * (0.22f + v.at * 0.3f); tilt = 32f }
            Move.PeekRight -> { x = w + s / 2 - p * s * 0.62f; y = h * (0.22f + v.at * 0.3f); tilt = -32f }
            Move.PeekBottom -> { x = w * (0.18f + v.at * 0.64f); y = h + s / 2 - p * s * 0.62f }
            Move.Pop -> { x = w - s / 2 - 8f; y = 96f; scale = p }
            Move.Run -> {
                val k = if (reverse) 1f - r else r
                x = -s / 2 + k * (w + s)
                y = h * 0.62f - abs(sin(r * PI.toFloat() * 9f)) * 16f * (if (r == 0.5f) 0f else 1f)
                tilt = if (r == 0.5f) 0f else sin(r * PI.toFloat() * 18f) * 8f
            }
        }
        Ogonek(
            Modifier.offset { with(density) { IntOffset((x - s / 2).dp.roundToPx(), (y - s / 2).dp.roundToPx()) } }
                .size(s.dp)
                .graphicsLayer { rotationZ = tilt; scaleX = scale; scaleY = scale }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { buddy.tapped() }
                .testTag("buddy")
                .semantics { contentDescription = t("Огонёк. Нажмите, чтобы поговорить") },
            mood = v.mood, glow = 0.5f,
        )
        val bubble = p > 0.85f && (v.text != null)
        if (bubble) {
            Column(
                Modifier.fillMaxSize().layout { measurable, constraints ->
                    val item = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        val px = { dp: Float -> with(density) { dp.dp.roundToPx() } }
                        val bw = item.width
                        val bh = item.height
                        val reach = px(s * 0.62f - s / 2 + 6f)
                        val (bx, by) = when (v.move) {
                            Move.PeekLeft -> px(x) + reach to px(y) - bh / 2
                            Move.PeekRight -> px(x) - reach - bw to px(y) - bh / 2
                            Move.Pop -> px(x - s / 2) - bw to px(y) - bh / 3
                            else -> px(x) - bw / 2 to px(y - s / 2 + 6f) - bh
                        }
                        val maxX = constraints.maxWidth - bw - px(8f)
                        item.place(bx.coerceIn(px(8f), maxOf(px(8f), maxX)), by.coerceIn(px(8f), maxOf(px(8f), constraints.maxHeight - bh)))
                    }
                },
            ) {
                Column(
                    Modifier.widthIn(max = 240.dp)
                        .shadow(6.dp, RoundedCornerShape(18.dp))
                        .background(if (P === DarkPalette) Color(0xFF3D3833) else P.card, RoundedCornerShape(18.dp))
                        .border(1.5.dp, Coral.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (!buddy.menu) buddy.dismiss()
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("buddyBubble"),
                ) {
                    Text(v.text ?: "", fontSize = 16.sp, color = P.text)
                    if (buddy.menu) {
                        TextButton(onClick = { buddy.another() }) { Text(t("Скажи ещё что-нибудь"), color = P.clay, fontSize = 15.sp) }
                        TextButton(onClick = { buddy.sleepHour() }, modifier = Modifier.testTag("buddySleep")) {
                            Text(t("Отдохни часок"), color = P.clay, fontSize = 15.sp)
                        }
                        TextButton(onClick = { buddy.turnOff() }, modifier = Modifier.testTag("buddyOff")) {
                            Text(t("Не показывайся больше"), color = P.secondary, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}
