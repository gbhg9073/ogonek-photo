package com.photosweep.app

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/*
 * Огонёк на главном экране, с которым можно играть. Ничего не идёт по сценарию:
 * у каждого касания свой вид искр, трюки выбираются случайно из пятнадцати и не повторяются подряд,
 * пороги серий и перегрева каждый раз другие, иногда выпадает редкая золотая искорка.
 */

private enum class Bit { Dot, Star, Heart, Steam, Ring, Confetti, Flake, Note, Comet, Gold, Plus }

/** Искра: координаты и скорость в dp от центра Огонька, время в мс. */
private class Spark(
    var x: Float, var y: Float, var vx: Float, var vy: Float,
    val born: Long, val life: Long, val color: Color, val size: Float, val kind: Bit, val gravity: Float,
    val spin: Float = 0f,
)

private val Gold = Color(0xFFFFC94A)
private val Rainbow = listOf(Color(0xFFFF6B6B), Color(0xFFFFB84D), Gold, Color(0xFF7BD389), Color(0xFF6FB7FF), Color(0xFFB58CFF))
private val Warm = listOf(Coral, Ember, Gold, Cream, Color.White)
private val Pastel = listOf(Color(0xFFFFC8DD), Color(0xFFBDE0FE), Color(0xFFCDEAC0), Color(0xFFFFF1B5), Color(0xFFE2CFFF))
private val Ice = listOf(Color.White, Color(0xFFCFE8FF), Color(0xFFA9D6FF))
private val Palettes = listOf(Warm, Rainbow, Pastel, listOf(Gold, Color(0xFFFFE08A), Color.White), Warm + Pastel)

private val milestones = setOf(10L, 50L, 100L, 250L, 500L, 1_000L, 2_000L, 5_000L, 10_000L, 50_000L)

private enum class Trick { Spin, Firework, Hearts, Hide, Sneeze, Jump, Jelly, Comet, Music, Snow, Giggle, Rainbow, Wink, Teleport, Today, Yawn }

private object Say {
    val first = listOf(
        "Ой! Вы меня нашли! Нажимайте ещё — я умею искриться.",
        "Привет! Я щекотки боюсь… но вы нажимайте!",
        "Ого, касание! Давайте поиграем?",
    )
    val tickle = listOf(
        "Хи-хи, щекотно!", "Ой, ещё!", "Я сияю!", "Тепло-тепло!", "Мне нравится!", "Ещё разок!", "Ай, искорки!",
        "Вот это да!", "Пых!", "Щекотно-щекотно!", "Вы волшебник?", "Ещё-ещё-ещё!", "Я разгораюсь!", "Ух ты!",
    )
    val spin = listOf("Вжу-у-ух!", "Смотрите, как умею!", "Кружусь!", "Голова кружится… но весело!", "Пируэт!", "Оп-ля!")
    val firework = listOf("Салют в вашу честь!", "Фейерверк!", "Я сияю как солнышко!", "Ура-а-а!", "Бум! Красота!")
    val hearts = listOf("Это вам!", "Сердечки!", "Делюсь теплом!", "Лови-лови!")
    val hide = listOf("Где я? Ищите!", "Спрятался!", "Меня тут нет…")
    val peek = listOf("Ку-ку!", "А вот и я!", "Нашли!")
    val sneeze = listOf("Апчхи!", "А-а-апчхи!", "Пчхи! Искорки в нос попали.")
    val jump = listOf("Прыг!", "До облаков!", "Высоко-высоко!", "Хоп!")
    val jelly = listOf("Бр-р-р!", "Дрожу от радости!", "Я как желе!")
    val comet = listOf("Лови комету!", "Загадывайте желание!", "Вжик!")
    val music = listOf("Ля-ля-ля!", "Пою для вас!", "Тра-ля-ля!", "Музыка тепла!")
    val snow = listOf("Снежок растаял!", "Растопил снежинки!", "Пш-ш-ш, снег тает!")
    val giggle = listOf("Хи-хи-хи!", "Ха-ха!", "Хе-хе!")
    val rainbow = listOf("Радуга!", "Смотрите, радуга!", "Семь цветов тепла!")
    val wink = listOf("Подмигиваю!", "Это наш секрет.", "Хорошо выглядите!")
    val teleport = listOf("Я тут! А теперь тут!", "Фокус!", "Раз — и нету!")
    val yawn = listOf("Ох, ночь уже… Ха-а-а-ам.", "Сплю-сплю… Ой, снова касание!", "Ночью я тихонько свечу.")
    val overheat = listOf("Ой-ой, я перегрелся! Дайте остыть…", "Пш-ш-ш… Слишком жарко!", "Фух! Тайм-аут!", "Горячо-горячо!")
    val cool = listOf("Фух, остыл. Можно снова!", "Всё, я снова в форме!", "Готов к новым искоркам!", "Остыл. Продолжаем?")
    val hug = listOf("Обнимашки!", "Как тепло с вами!", "Пых-пых, приятно!", "Тёплые объятия!", "Я тоже рад вам!", "Не отпускайте!")
    const val nudge = "Нажмите на меня!"
}

/** Счёт касаний за сегодня и золотые искорки: хранятся рядом с общим счётом. */
private class Stats(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private fun today(): Int = Calendar.getInstance().let { it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR) }
    var day = if (prefs.getInt("heroDay", 0) == today()) prefs.getInt("heroToday", 0) else 0; private set
    var gold = prefs.getInt("heroGold", 0); private set
    fun tap() {
        if (prefs.getInt("heroDay", 0) != today()) day = 0
        day++
        prefs.edit().putInt("heroDay", today()).putInt("heroToday", day).apply()
    }
    fun addGold(): Int { gold++; prefs.edit().putInt("heroGold", gold).apply(); return gold }
}

@Composable
fun PlayfulOgonek(model: AppModel, glow: Float, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val stats = remember { Stats(context) }
    val sparks = remember { ArrayList<Spark>() }
    var now by remember { mutableLongStateOf(0L) }
    var heat by remember { mutableFloatStateOf(0f) }
    var spinAcc by remember { mutableFloatStateOf(0f) }
    var combo by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(-10_000L) }
    var cheerUntil by remember { mutableLongStateOf(0L) }
    var overheatUntil by remember { mutableLongStateOf(0L) }
    var lastSteam by remember { mutableLongStateOf(0L) }
    var rainbowAt by remember { mutableLongStateOf(-10_000L) }
    var goldUntil by remember { mutableLongStateOf(0L) }
    var bubble by remember { mutableStateOf<String?>(null) }
    var bubbleUntil by remember { mutableLongStateOf(0L) }
    // Пороги каждый раз случайные: следующий трюк и перегрев.
    var nextTrick by remember { mutableIntStateOf(Random.nextInt(5, 11)) }
    var heatLimit by remember { mutableIntStateOf(Random.nextInt(38, 66)) }
    var palette by remember { mutableStateOf(Palettes.random()) }
    val recentTricks = remember { ArrayDeque<Trick>() }
    var busy by remember { mutableLongStateOf(0L) }
    val squash = remember { Animatable(1f) }
    val hop = remember { Animatable(0f) }
    val shift = remember { Animatable(0f) }
    val twirl = remember { Animatable(0f) }
    val shrink = remember { Animatable(1f) }
    val wobble = remember { Animatable(0f) }
    val pop = remember { Animatable(1f) }

    fun say(text: String, ms: Long = 2_600) {
        bubble = t(text)
        bubbleUntil = now + ms
    }

    fun spark(x: Float, y: Float, vx: Float, vy: Float, life: Long, color: Color, size: Float, kind: Bit, gravity: Float = 160f) {
        sparks += Spark(x, y, vx, vy, now, life, color, size, kind, gravity, spin = (Random.nextFloat() - 0.5f) * 720f)
        while (sparks.size > 260) sparks.removeAt(0)
    }

    fun emit(
        n: Int, speed: Float, kinds: List<Bit>, colors: List<Color>, life: Long = 900, gravity: Float = 160f, from: Float = 30f,
        angle: Float = 0f, spread: Float = 2f * PI.toFloat(),
    ) {
        repeat(n) {
            val a = angle + (Random.nextFloat() - 0.5f) * spread
            val v = speed * (0.55f + Random.nextFloat() * 0.6f)
            spark(
                cos(a) * from, sin(a) * from, cos(a) * v, sin(a) * v - 40f,
                (life * (0.7f + Random.nextFloat() * 0.6f)).toLong(), colors.random(), 3f + Random.nextFloat() * 4f, kinds.random(), gravity,
            )
        }
    }

    fun hearts(n: Int) = repeat(n) {
        spark((Random.nextFloat() - 0.5f) * 60f, -20f, (Random.nextFloat() - 0.5f) * 60f, -70f - Random.nextFloat() * 70f,
            1_600, listOf(Color(0xFFFF6B8A), Coral, Blush).random(), 7f + Random.nextFloat() * 4f, Bit.Heart, -10f)
    }

    /** «+1» вылетает над головой Огонька и уплывает вверх, туда, где его не закрывает палец. */
    fun plusOne() = spark(
        (Random.nextFloat() - 0.5f) * 50f, -62f, (Random.nextFloat() - 0.5f) * 70f, -150f - Random.nextFloat() * 40f,
        900, if (now < goldUntil) Gold else palette.random(), 15f, Bit.Plus, 90f,
    )

    fun ring(color: Color) = spark(0f, 0f, 0f, 0f, 700, color, 4f, Bit.Ring, 0f)

    fun steam(n: Int) = repeat(n) {
        spark((Random.nextFloat() - 0.5f) * 50f, -30f, (Random.nextFloat() - 0.5f) * 30f, -60f - Random.nextFloat() * 40f,
            1_400, Color.White, 8f + Random.nextFloat() * 6f, Bit.Steam, -5f)
    }

    /** Искры обычного касания: каждый раз немного другие. */
    fun tapBurst() {
        val n = 5 + min(combo, 24) / 2 + Random.nextInt(0, 4)
        val speed = 150f + heat * 110f
        when (Random.nextInt(10)) {
            0, 1 -> emit(n, speed, listOf(Bit.Star), palette)
            2 -> emit(n, speed * 0.8f, listOf(Bit.Confetti), Rainbow + Pastel, life = 1_200, gravity = 220f)
            3 -> emit(n, speed * 0.6f, listOf(Bit.Dot), palette, life = 1_100, gravity = -60f) // угольки летят вверх
            4 -> emit(n / 2 + 2, speed, listOf(Bit.Flake), Ice, life = 1_000, gravity = 80f)
            else -> emit(n, speed, listOf(Bit.Dot, Bit.Star, Bit.Dot), palette)
        }
        if (Random.nextInt(6) == 0) hearts(1)
    }

    fun firework() {
        val colors = listOf(Rainbow, Pastel, listOf(Gold, Color.White, Color(0xFFFFE08A)), Warm).random()
        ring(colors.random())
        emit(50, 300f, listOf(Bit.Star, Bit.Dot, Bit.Confetti), colors, life = 1_300, gravity = 120f)
        scope.launch {
            delay(200L + Random.nextLong(200))
            ring(colors.random())
            emit(30, 220f, listOf(Bit.Star), colors, life = 1_100)
        }
    }

    fun perform(trick: Trick) {
        cheerUntil = now + 900
        when (trick) {
            Trick.Spin -> {
                say(Say.spin.random())
                val turns = if (Random.nextBoolean()) 360f else 720f
                val dir = if (Random.nextBoolean()) 1f else -1f
                scope.launch { twirl.animateTo(twirl.value + turns * dir, tween(if (turns > 400) 1_100 else 750, easing = FastOutSlowInEasing)) }
                emit(14, 200f, listOf(Bit.Star), palette)
            }
            Trick.Firework -> { say(Say.firework.random()); firework() }
            Trick.Hearts -> { say(Say.hearts.random()); hearts(10); ring(Color(0xFFFF8FA3)) }
            Trick.Hide -> {
                say(Say.hide.random(), 1_400)
                busy = now + 1_800
                scope.launch {
                    launch { shrink.animateTo(0.15f, tween(260)) }
                    hop.animateTo(46f, tween(260))
                    delay(900L + Random.nextLong(500))
                    launch { shrink.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 380f)) }
                    hop.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 380f))
                    say(Say.peek.random())
                    emit(16, 220f, listOf(Bit.Star, Bit.Dot), palette)
                }
            }
            Trick.Sneeze -> {
                say(Say.sneeze.random())
                val side = if (Random.nextBoolean()) 0f else PI.toFloat()
                scope.launch {
                    squash.animateTo(1.2f, tween(260))
                    squash.snapTo(0.75f)
                    emit(36, 340f, listOf(Bit.Dot, Bit.Star), palette, angle = side, spread = 1.1f, gravity = 90f)
                    squash.animateTo(1f, spring(dampingRatio = 0.3f, stiffness = 500f))
                }
            }
            Trick.Jump -> {
                say(Say.jump.random())
                scope.launch {
                    hop.animateTo(-70f - Random.nextFloat() * 25f, tween(260, easing = FastOutSlowInEasing))
                    emit(10, 90f, listOf(Bit.Star), palette, life = 700, gravity = 300f)
                    hop.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 260f))
                }
            }
            Trick.Jelly -> {
                say(Say.jelly.random())
                scope.launch {
                    for (k in 0 until 6) wobble.animateTo(if (k % 2 == 0) 14f - k * 2f else -14f + k * 2f, tween(70))
                    wobble.animateTo(0f, tween(80))
                }
            }
            Trick.Comet -> {
                say(Say.comet.random())
                val dir = if (Random.nextBoolean()) 1f else -1f
                spark(0f, -20f, dir * (180f + Random.nextFloat() * 120f), -330f, 1_600, Gold, 7f, Bit.Comet, 260f)
            }
            Trick.Music -> {
                say(Say.music.random())
                scope.launch {
                    repeat(6) {
                        spark((Random.nextFloat() - 0.5f) * 40f, -40f, (Random.nextFloat() - 0.5f) * 70f, -80f, 1_500,
                            (palette + Ember).random(), 7f, Bit.Note, -15f)
                        launch { wobble.animateTo(if (it % 2 == 0) 6f else -6f, tween(120)) }
                        delay(160)
                    }
                    wobble.animateTo(0f, tween(120))
                }
            }
            Trick.Snow -> {
                say(Say.snow.random())
                emit(26, 230f, listOf(Bit.Flake), Ice, life = 1_300, gravity = 60f)
                scope.launch { delay(450); emit(14, 60f, listOf(Bit.Dot), listOf(Color(0xFF8CC8FF)), life = 900, gravity = 420f) }
            }
            Trick.Giggle -> {
                say(Say.giggle.random())
                scope.launch {
                    repeat(3) {
                        hop.animateTo(-14f, tween(80))
                        hop.animateTo(0f, tween(90))
                    }
                }
            }
            Trick.Rainbow -> { say(Say.rainbow.random()); rainbowAt = now }
            Trick.Wink -> {
                say(Say.wink.random())
                spark(14f, -10f, 30f, -40f, 900, Color.White, 9f, Bit.Star, 0f)
            }
            Trick.Teleport -> {
                say(Say.teleport.random(), 2_200)
                busy = now + 1_400
                scope.launch {
                    val to = (if (Random.nextBoolean()) 1f else -1f) * (70f + Random.nextFloat() * 30f)
                    shrink.animateTo(0f, tween(160))
                    shift.snapTo(to)
                    emit(10, 150f, listOf(Bit.Star), palette, from = 0f)
                    shrink.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 500f))
                    delay(700)
                    shrink.animateTo(0f, tween(160))
                    shift.snapTo(0f)
                    shrink.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 500f))
                }
            }
            Trick.Today -> say(
                listOf(
                    t("Сегодня вы нажали на меня {0}!", plural(stats.day, "раз", "раза", "раз")),
                    t("Сегодняшний счёт: {0}. Неплохо!", number(stats.day.toLong())),
                    t("Всего касаний: {0}. Я всё считаю!", number(model.heroTaps)),
                ).random(),
                3_000,
            )
            Trick.Yawn -> {
                say(Say.yawn.random(), 3_000)
                cheerUntil = 0
                scope.launch { squash.animateTo(0.9f, tween(500)); squash.animateTo(1f, tween(500)) }
            }
        }
        recentTricks.addLast(trick)
        while (recentTricks.size > 3) recentTricks.removeFirst()
    }

    fun randomTrick() {
        val night = Calendar.getInstance().get(Calendar.HOUR_OF_DAY).let { it >= 22 || it < 6 }
        val pool = Trick.entries.filter { it !in recentTricks && (it != Trick.Yawn || night) && (it != Trick.Today || stats.day >= 10) }
        // Яркие трюки чаще, тихие реже.
        val weights = pool.map {
            when (it) {
                Trick.Firework, Trick.Spin, Trick.Jump, Trick.Hide, Trick.Sneeze -> 3
                Trick.Today, Trick.Wink, Trick.Yawn -> 1
                else -> 2
            }
        }
        var r = Random.nextInt(weights.sum())
        for ((i, t) in pool.withIndex()) {
            r -= weights[i]
            if (r < 0) { perform(t); return }
        }
    }

    fun jackpot() {
        val n = stats.addGold()
        goldUntil = now + 2_500
        ring(Gold)
        emit(60, 320f, listOf(Bit.Gold, Bit.Star), listOf(Gold, Color(0xFFFFE08A), Color.White), life = 1_600, gravity = 140f)
        say(if (n == 1) t("Золотая искорка! Такое бывает очень редко.") else t("Золотая искорка! Это уже {0}-я.", number(n.toLong())), 3_200)
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun tap() {
        model.buddy.playing()
        val t = now
        if (t < overheatUntil) { steam(3); return }
        if (t < busy) return
        combo = if (t - lastTap < 800) combo + 1 else 1
        if (combo == 1) palette = Palettes.random()
        lastTap = t
        val total = model.addHeroTap()
        stats.tap()
        heat = (heat + 0.06f + Random.nextFloat() * 0.05f).coerceAtMost(1.6f)
        cheerUntil = t + 450
        scope.launch {
            squash.snapTo(0.8f + Random.nextFloat() * 0.08f)
            squash.animateTo(1f, spring(dampingRatio = 0.3f, stiffness = 700f))
        }
        scope.launch {
            hop.animateTo(-8f - 8f * min(heat, 1f) - Random.nextFloat() * 6f, tween(90))
            hop.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 500f))
        }
        tapBurst()
        plusOne()
        scope.launch {
            pop.snapTo(1.22f)
            pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 600f))
        }
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        when {
            total == 1L -> say(Say.first.random(), 3_500)
            total in milestones -> {
                firework()
                say(t("Уже {0}! Спасибо за тепло!", plural(total.toInt(), "касание", "касания", "касаний")), 3_200)
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            Random.nextInt(120) == 0 -> jackpot()
            combo >= heatLimit || (combo > 30 && heat >= 1.55f && Random.nextInt(8) == 0) -> {
                overheatUntil = t + 2_600 + Random.nextLong(1_200)
                say(Say.overheat.random(), 3_000)
                steam(8)
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            combo >= nextTrick || Random.nextInt(25) == 0 -> {
                randomTrick()
                nextTrick = combo + Random.nextInt(6, 15)
            }
            bubble == null && combo > 2 && Random.nextInt(7) == 0 -> say(Say.tickle.random(), 1_800)
        }
    }

    fun hug() {
        model.buddy.playing()
        if (now < overheatUntil || now < busy) return
        cheerUntil = now + 1_500
        hearts(7 + Random.nextInt(6))
        ring(Color(0xFFFF8FA3))
        say(Say.hug.random())
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            squash.animateTo(1.15f, tween(220))
            squash.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 300f))
        }
    }

    // Кадр за кадром: искры летят, тепло остывает, пар идёт при перегреве.
    LaunchedEffect(Unit) {
        var prev = withFrameMillis { it }
        var wasHot = false
        while (true) {
            withFrameMillis { t ->
                val dt = ((t - prev).coerceIn(0, 100)) / 1000f
                prev = t
                now = t
                for (s in sparks) {
                    s.vy += s.gravity * dt
                    s.x += s.vx * dt
                    s.y += s.vy * dt
                }
                sparks.removeAll { t - it.born > it.life }
                val hot = t < overheatUntil
                if (hot && t - lastSteam > 140) { lastSteam = t; steam(1) }
                if (wasHot && !hot) {
                    heat = 0f
                    combo = 0
                    heatLimit = Random.nextInt(38, 66)
                    nextTrick = Random.nextInt(5, 11)
                    say(Say.cool.random())
                }
                wasHot = hot
                if (!hot && t - lastTap > 500) heat = (heat - dt * 0.45f).coerceAtLeast(0f)
                if (!hot && t - lastTap > 1_500 && combo > 0) { combo = 0; nextTrick = Random.nextInt(5, 11) }
                spinAcc = (spinAcc + dt * (if (hot) 520f else heat * 260f)) % 360f
                if (bubble != null && t > bubbleUntil) bubble = null
            }
        }
    }

    // Кто ещё ни разу не трогал Огонька, тому он сам подпрыгивает и подсказывает.
    val tapsNow by rememberUpdatedState(model.heroTaps)
    LaunchedEffect(Unit) {
        var nudged = false
        while (tapsNow == 0L) {
            delay(6_000)
            if (tapsNow != 0L) break
            hop.animateTo(-18f, tween(160))
            hop.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 400f))
            if (!nudged) { nudged = true; say(Say.nudge, 2_500) }
        }
    }

    val hot = now < overheatUntil
    val mood = when {
        hot -> Mood.Busy
        now < cheerUntil -> Mood.Cheer
        else -> Mood.Happy
    }
    Box(
        modifier
            .testTag("heroOgonek")
            .semantics {
                contentDescription = t("Огонёк. Нажмите, чтобы он засиял")
                onClick(t("Погладить")) { tap(); true }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onTap = { tap() }, onLongPress = { hug() })
            },
        contentAlignment = Alignment.Center,
    ) {
        // Ореол, радуга и искры рисуются и за пределами Огонька.
        val measurer = rememberTextMeasurer()
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2)
            val h = min(heat, 1.6f)
            val golden = now < goldUntil
            if (h > 0.02f || hot || golden) {
                val r = size.minDimension * (0.55f + 0.35f * h + if (golden) 0.3f else 0f)
                val tone = when { hot -> Color(0xFFFF7A3D); golden -> Color(0xFFFFD54A); else -> Gold }
                drawCircle(
                    Brush.radialGradient(
                        0f to tone.copy(alpha = 0.55f * min(1f, h + if (hot || golden) 0.6f else 0f)), 1f to tone.copy(alpha = 0f),
                        center = c, radius = r,
                    ),
                    radius = r, center = c,
                )
            }
            val age = (now - rainbowAt) / 2_200f
            if (age in 0f..1f) drawRainbow(c, age)
            for (s in sparks) if (s.kind == Bit.Plus) drawPlus(s, c, now, measurer) else drawSpark(s, c, now)
        }
        Ogonek(
            Modifier.fillMaxSize().graphicsLayer {
                val grow = 1f + 0.04f * min(heat, 1.6f)
                scaleX = squash.value * grow * shrink.value
                scaleY = (2f - squash.value) * grow * shrink.value
                translationY = hop.value.dp.toPx()
                translationX = shift.value.dp.toPx()
                rotationZ = twirl.value + wobble.value
            },
            mood = mood,
            glow = (glow + 0.4f * min(heat, 1f)).coerceAtMost(1f),
            turn = spinAcc,
            boost = 7f * min(heat, 1.6f),
        )
        // Счётчик и фразы стоят высоко над Огоньком, а не рядом с ним: палец их не закрывает.
        val since = now - lastTap
        val showCount = model.heroTaps > 0 && since < 2_500
        if (showCount || bubble != null) {
            val a = if (since < 1_800) 1f else (1f - (since - 1_800) / 700f).coerceIn(0f, 1f)
            Column(
                Modifier.align(Alignment.TopCenter).layout { m, _ ->
                    val p = m.measure(Constraints(maxWidth = 320.dp.roundToPx()))
                    layout(0, 0) { p.place(-p.width / 2, -12.dp.roundToPx() - p.height) }
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (showCount) {
                    Row(
                        Modifier.graphicsLayer { alpha = a; scaleX = pop.value; scaleY = pop.value }
                            .shadow(4.dp, RoundedCornerShape(50))
                            .background(
                                Brush.horizontalGradient(
                                    if (now < goldUntil) listOf(Color(0xFFFFB300), Color(0xFFD9A400)) else listOf(Coral, Ember),
                                ),
                                RoundedCornerShape(50),
                            )
                            .padding(horizontal = 14.dp, vertical = 5.dp).testTag("heroCount"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "✦ ${number(model.heroTaps)}", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                            fontFamily = Body,
                        )
                        if (combo >= 3) Text(
                            "  ×$combo", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            fontFamily = Body,
                        )
                    }
                }
                bubble?.let { text ->
                    val fill = if (P === DarkPalette) Color(0xFF3D3833) else P.card
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text, fontSize = 16.sp, color = P.text, fontFamily = Body, fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.shadow(6.dp, RoundedCornerShape(18.dp))
                                .background(fill, RoundedCornerShape(18.dp))
                                .border(1.5.dp, Coral.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                                .padding(horizontal = 16.dp, vertical = 9.dp).testTag("heroBubble"),
                        )
                        // Хвостик облачка смотрит вниз, на Огонька.
                        Canvas(Modifier.size(18.dp, 9.dp).offset(y = (-1.5).dp)) {
                            val tail = Path().apply {
                                moveTo(0f, 0f); lineTo(size.width / 2, size.height); lineTo(size.width, 0f); close()
                            }
                            drawPath(tail, fill)
                            drawLine(Coral.copy(alpha = 0.55f), Offset(0f, 0f), Offset(size.width / 2, size.height), 1.5.dp.toPx())
                            drawLine(Coral.copy(alpha = 0.55f), Offset(size.width, 0f), Offset(size.width / 2, size.height), 1.5.dp.toPx())
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawPlus(s: Spark, c: Offset, now: Long, measurer: TextMeasurer) {
    val age = (now - s.born).toFloat() / s.life
    if (age < 0f || age > 1f) return
    val k = density
    val text = measurer.measure(
        "+1", TextStyle(color = s.color, fontSize = (s.size * (1f + 0.25f * (1f - age))).sp, fontWeight = FontWeight.Bold,
            shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1.5f * k), 3f * k)),
    )
    val alpha = if (age < 0.6f) 1f else 1f - (age - 0.6f) / 0.4f
    drawText(text, topLeft = Offset(c.x + s.x * k - text.size.width / 2, c.y + s.y * k - text.size.height / 2), alpha = alpha)
}

private fun DrawScope.drawRainbow(c: Offset, age: Float) {
    val k = density
    val grow = min(1f, age * 3f)
    val fade = if (age < 0.7f) 1f else 1f - (age - 0.7f) / 0.3f
    for ((i, color) in Rainbow.reversed().withIndex()) {
        val r = (95f + i * 7f) * k
        drawArc(
            color.copy(alpha = 0.75f * fade), startAngle = 180f, sweepAngle = 180f * grow, useCenter = false,
            topLeft = Offset(c.x - r, c.y - r + 20f * k), size = Size(r * 2, r * 2),
            style = Stroke(width = 6f * k, cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawSpark(s: Spark, c: Offset, now: Long) {
    val age = (now - s.born).toFloat() / s.life
    if (age < 0f || age > 1f) return
    val k = density
    val p = Offset(c.x + s.x * k, c.y + s.y * k)
    val fade = 1f - age
    when (s.kind) {
        Bit.Dot -> drawCircle(s.color.copy(alpha = fade), s.size * 0.6f * k * (0.5f + fade * 0.5f), p)
        Bit.Star, Bit.Gold -> {
            val r = s.size * (if (s.kind == Bit.Gold) 1.8f else 1.3f) * k * (0.4f + 0.6f * fade)
            rotate(age * 180f, pivot = p) { drawPath(sparkle(p, r), s.color.copy(alpha = fade)) }
            if (s.kind == Bit.Gold) drawCircle(Color.White.copy(alpha = fade * 0.8f), r * 0.25f, p)
        }
        Bit.Heart -> drawPath(heart(p, s.size * k * (0.8f + 0.4f * (1f - fade))), s.color.copy(alpha = min(1f, fade * 1.5f)))
        Bit.Steam -> drawCircle(Color.White.copy(alpha = 0.45f * fade), s.size * k * (0.6f + age * 1.4f), p)
        Bit.Ring -> drawCircle(
            s.color.copy(alpha = 0.8f * fade), radius = (40f + age * 120f) * k, center = c,
            style = Stroke(width = 4f * k * fade + 1f),
        )
        Bit.Confetti -> rotate(s.spin * age, pivot = p) {
            val w = s.size * 1.6f * k
            drawRect(s.color.copy(alpha = fade), Offset(p.x - w / 2, p.y - w / 4), Size(w, w / 2))
        }
        Bit.Flake -> {
            val r = s.size * 1.4f * k
            rotate(s.spin * age, pivot = p) {
                for (i in 0 until 3) rotate(i * 60f, pivot = p) {
                    drawLine(s.color.copy(alpha = fade), Offset(p.x - r, p.y), Offset(p.x + r, p.y), 1.6f * k, StrokeCap.Round)
                }
            }
        }
        Bit.Note -> {
            val r = s.size * 0.55f * k
            val col = s.color.copy(alpha = min(1f, fade * 1.4f))
            drawOval(col, Offset(p.x - r * 1.2f, p.y - r * 0.8f), Size(r * 2.2f, r * 1.6f))
            drawLine(col, Offset(p.x + r, p.y), Offset(p.x + r, p.y - r * 4f), 1.8f * k)
            drawLine(col, Offset(p.x + r, p.y - r * 4f), Offset(p.x + r * 2.6f, p.y - r * 3f), 1.8f * k, StrokeCap.Round)
        }
        Bit.Plus -> {}
        Bit.Comet -> {
            // Хвост тянется против движения.
            val a = atan2(s.vy, s.vx)
            for (i in 1..10) {
                val q = Offset(p.x - cos(a) * i * 6f * k, p.y - sin(a) * i * 6f * k)
                drawCircle(s.color.copy(alpha = fade * (1f - i / 11f) * 0.8f), s.size * k * (1f - i / 12f), q)
            }
            drawCircle(Color.White.copy(alpha = fade), s.size * 0.7f * k, p)
            rotate(age * 360f, pivot = p) { drawPath(sparkle(p, s.size * 2f * k), Gold.copy(alpha = fade)) }
        }
    }
}

/** Четырёхлучевая звёздочка-блёстка. */
private fun sparkle(p: Offset, r: Float) = Path().apply {
    val i = r * 0.28f
    moveTo(p.x, p.y - r)
    quadraticTo(p.x + i * 0.3f, p.y - i * 0.3f, p.x + r, p.y)
    quadraticTo(p.x + i * 0.3f, p.y + i * 0.3f, p.x, p.y + r)
    quadraticTo(p.x - i * 0.3f, p.y + i * 0.3f, p.x - r, p.y)
    quadraticTo(p.x - i * 0.3f, p.y - i * 0.3f, p.x, p.y - r)
    close()
}

private fun heart(p: Offset, r: Float) = Path().apply {
    moveTo(p.x, p.y + r * 0.9f)
    cubicTo(p.x - r * 1.6f, p.y - r * 0.2f, p.x - r * 0.7f, p.y - r * 1.4f, p.x, p.y - r * 0.45f)
    cubicTo(p.x + r * 0.7f, p.y - r * 1.4f, p.x + r * 1.6f, p.y - r * 0.2f, p.x, p.y + r * 0.9f)
    close()
}
