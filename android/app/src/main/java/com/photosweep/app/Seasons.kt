package com.photosweep.app

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/*
 * Сезоны. Каждые три месяца в мир Огонька приходит новое время года, и мир снова засыпает под снегом.
 * Отогретое не пропадает: прошлый сезон становится звездой на небе над пейзажем, и чем больше мест
 * тогда оттаяло, тем ярче она светит. За годы над миром собирается своё созвездие.
 */

val SeasonKind.icon: ImageVector
    get() = when (this) {
        SeasonKind.Winter -> Icons.Filled.AcUnit
        SeasonKind.Spring -> Icons.Filled.LocalFlorist
        SeasonKind.Summer -> Icons.Filled.WbSunny
        SeasonKind.Autumn -> Icons.Filled.Eco
    }

/** Цвет звезды и сезонной жизни. */
val SeasonKind.tint: Color
    get() = when (this) {
        SeasonKind.Winter -> Color(0xFFBFE3FF)
        SeasonKind.Spring -> Color(0xFFFFB7D0)
        SeasonKind.Summer -> Color(0xFFFFD66B)
        SeasonKind.Autumn -> Color(0xFFFF9F5A)
    }

/** «Пришла весна!» — с правильным родом для каждого времени года. */
val SeasonKind.arrived: String
    get() = when (this) {
        SeasonKind.Winter -> t("Пришла зима!")
        SeasonKind.Spring -> t("Пришла весна!")
        SeasonKind.Summer -> t("Пришло лето!")
        SeasonKind.Autumn -> t("Пришла осень!")
    }

val SeasonKind.greet: String
    get() = when (this) {
        SeasonKind.Winter -> t("Встретить зиму")
        SeasonKind.Spring -> t("Встретить весну")
        SeasonKind.Summer -> t("Встретить лето")
        SeasonKind.Autumn -> t("Встретить осень")
    }

/** Как называется звезда сезона. */
val SeasonStar.name: String
    get() = when (glow) {
        3 -> t("Сияющая звезда")
        2 -> t("Яркая звезда")
        1 -> t("Звезда")
        else -> t("Искорка")
    }

/** Подпись на празднике: какая звезда загорелась. */
val SeasonStar.lit: String
    get() = when (glow) {
        3 -> t("Сияющая звезда сезона загорелась на небе Огонька и останется там навсегда.")
        2 -> t("Яркая звезда сезона загорелась на небе Огонька и останется там навсегда.")
        1 -> t("Звезда сезона загорелась на небе Огонька и останется там навсегда.")
        else -> t("Искорка сезона загорелась на небе Огонька и останется там навсегда.")
    }

/** Где на небе стоит звезда сезона: место у каждой своё и не меняется (доли ширины и высоты неба). */
fun starSpot(id: Int): Offset {
    fun frac(v: Double) = (v - kotlin.math.floor(v)).toFloat()
    val x = 0.07f + 0.86f * frac(id * 0.6180339887 + 0.137)
    val y = 0.12f + 0.76f * frac(id * 0.7548776662 + 0.41)
    return Offset(x, y)
}

/** Звезда сезона: искорка, звезда, большая звезда или сияющая золотая с лучами. */
fun DrawScope.drawSeasonStar(c: Offset, star: SeasonStar, time: Float, scale: Float = 1f, alpha: Float = 1f) {
    val k = density * scale
    val kind = Season(star.season).kind
    val twinkle = 0.75f + 0.25f * sin(time * (1.3f + (star.season % 5) * 0.31f) + star.season)
    val color = if (star.glow == 3) Color(0xFFFFD54A) else kind.tint
    val r = when (star.glow) { 3 -> 11f; 2 -> 8f; 1 -> 6f; else -> 2.6f } * k
    // Ореол
    drawCircle(
        Brush.radialGradient(
            0f to color.copy(alpha = 0.55f * alpha * twinkle), 1f to color.copy(alpha = 0f), center = c, radius = r * 3.2f,
        ),
        radius = r * 3.2f, center = c,
    )
    if (star.glow == 0) {
        drawCircle(Color.White.copy(alpha = alpha * twinkle), r, c)
        return
    }
    if (star.glow == 3) {
        // Длинные лучи медленно вращаются.
        rotate(time * 12f, pivot = c) {
            for (i in 0 until 8) {
                val a = i * PI.toFloat() / 4
                val len = r * (if (i % 2 == 0) 3.1f else 2.1f) * (0.85f + 0.15f * twinkle)
                drawLine(
                    color.copy(alpha = 0.7f * alpha), c, Offset(c.x + cos(a) * len, c.y + sin(a) * len),
                    1.6f * k, StrokeCap.Round,
                )
            }
        }
    }
    drawPath(sparklePath(c, r * (0.9f + 0.15f * twinkle)), color.copy(alpha = alpha))
    drawCircle(Color.White.copy(alpha = 0.9f * alpha), r * 0.28f, c)
}

private fun sparklePath(p: Offset, r: Float) = Path().apply {
    val i = r * 0.09f
    moveTo(p.x, p.y - r)
    quadraticTo(p.x + i, p.y - i, p.x + r, p.y)
    quadraticTo(p.x + i, p.y + i, p.x, p.y + r)
    quadraticTo(p.x - i, p.y + i, p.x - r, p.y)
    quadraticTo(p.x - i, p.y - i, p.x, p.y - r)
    close()
}

/** Небо сезонов над пейзажем: звёзды всех прошлых сезонов. */
@Composable
fun SeasonSky(stars: List<SeasonStar>, modifier: Modifier = Modifier) {
    if (stars.isEmpty()) return
    val time = clock()
    Canvas(modifier) {
        for (s in stars) {
            val f = starSpot(s.season)
            drawSeasonStar(Offset(f.x * size.width, f.y * size.height), s, time, scale = 0.8f)
        }
    }
}

/**
 * Жизнь сезона на пейзаже: появляется по мере того, как место оттаивает.
 * Весной летят лепестки, летом светлячки, осенью падают листья, зимой на солнце искрится иней.
 */
@Composable
fun SeasonLife(kind: SeasonKind, warmth: Float, modifier: Modifier = Modifier) {
    if (warmth < 0.05f) return
    val time = clock()
    Canvas(modifier) {
        val n = (34 * warmth).toInt().coerceAtLeast(3)
        val k = density
        for (i in 0 until n) {
            val seed = i.toFloat()
            val near = (seed * 0.37f) % 1f
            when (kind) {
                SeasonKind.Spring -> {
                    val fall = (seed * 0.618f + time * (0.025f + 0.03f * near)) % 1f
                    val x = ((seed * 0.7548f) % 1f + time * 0.02f * (0.5f + near)) % 1f * size.width + sin(time * 1.1f + seed) * 14f * k
                    val p = Offset(x, fall * size.height)
                    rotate(time * 60f * (0.5f + near) + seed * 40f, pivot = p) {
                        val w = (5f + near * 4f) * k
                        drawOval(
                            Color(0xFFFFC2D6).copy(alpha = 0.55f + 0.4f * near),
                            Offset(p.x - w / 2, p.y - w / 4), Size(w, w / 2),
                        )
                    }
                }
                SeasonKind.Summer -> {
                    // Светлячки бродят в нижней половине и мерцают.
                    val x = ((seed * 0.7548f) % 1f) * size.width + sin(time * (0.3f + near * 0.4f) + seed * 2f) * 30f * k
                    val y = (0.45f + 0.5f * ((seed * 0.5698f) % 1f)) * size.height + cos(time * (0.4f + near * 0.3f) + seed) * 18f * k
                    val blink = (0.5f + 0.5f * sin(time * (2f + near * 2f) + seed * 3f)).let { it * it }
                    val c = Offset(x, y)
                    drawCircle(
                        Brush.radialGradient(0f to Color(0xFFFFF59D).copy(alpha = 0.8f * blink), 1f to Color.Transparent, center = c, radius = 9f * k),
                        radius = 9f * k, center = c,
                    )
                    drawCircle(Color(0xFFFFFDE7).copy(alpha = blink), 1.8f * k, c)
                }
                SeasonKind.Autumn -> {
                    val fall = (seed * 0.618f + time * (0.03f + 0.03f * near)) % 1f
                    val x = (seed * 0.7548f) % 1f * size.width + sin(time * 0.9f + seed) * 22f * k
                    val p = Offset(x, fall * size.height)
                    val leaf = listOf(Color(0xFFE07A2E), Color(0xFFC94F2B), Color(0xFFE8B23A))[i % 3]
                    rotate(sin(time * 1.6f + seed) * 70f + seed * 30f, pivot = p) {
                        val w = (7f + near * 5f) * k
                        val path = Path().apply {
                            moveTo(p.x - w / 2, p.y)
                            quadraticTo(p.x, p.y - w * 0.45f, p.x + w / 2, p.y)
                            quadraticTo(p.x, p.y + w * 0.45f, p.x - w / 2, p.y)
                            close()
                        }
                        drawPath(path, leaf.copy(alpha = 0.6f + 0.35f * near))
                    }
                }
                SeasonKind.Winter -> {
                    // Иней искрится: короткие крестики-блёстки вспыхивают и гаснут.
                    val x = ((seed * 0.7548f) % 1f) * size.width
                    val y = (0.35f + 0.6f * ((seed * 0.5698f) % 1f)) * size.height
                    val flash = sin(time * (0.8f + near) + seed * 5f).coerceAtLeast(0f).let { it * it * it }
                    if (flash > 0.05f) {
                        val r = (3f + near * 4f) * k * flash
                        val c = Offset(x, y)
                        drawLine(Color.White.copy(alpha = flash), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.3f * k, StrokeCap.Round)
                        drawLine(Color.White.copy(alpha = flash), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.3f * k, StrokeCap.Round)
                    }
                }
            }
        }
    }
}

/** Строка под прогрессом: какой сейчас сезон и сколько дней до следующего. */
@Composable
fun SeasonLine(model: AppModel, finished: Boolean) {
    val season = model.season
    val days = season.daysLeft(LocalDate.now()).coerceAtLeast(1)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("seasonLine")) {
        Icon(season.kind.icon, null, tint = P.clay, modifier = Modifier.size(16.dp).padding(end = 4.dp))
        Text(
            t("{0} · ещё {1}", season.title, plural(days, "день", "дня", "дней")),
            color = P.secondary, fontSize = 13.sp,
        )
    }
    if (days <= 14 && !finished) {
        Text(
            t("Скоро новый сезон, и мир снова уснёт под снегом. Успейте отогреть ещё место!"),
            color = P.clay, fontSize = 14.sp, textAlign = TextAlign.Center,
        )
    }
}

/**
 * Праздник смены сезона: на ночном небе загораются звёзды прошлых сезонов,
 * Огонёк запускает новую звезду, она взлетает и вспыхивает на своём месте.
 */
@Composable
fun SeasonFinale(model: AppModel, star: SeasonStar, onClose: () -> Unit) {
    var ms by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { ms = it - start }
    }
    val time = ms / 1000f
    val old = Season(star.season)
    val now = model.season
    val others = model.seasons.stars.filter { it.season != star.season }
    val launch = 1.1f
    val flight = 1.5f
    val k = ((time - launch) / flight).coerceIn(0f, 1f)
    val eased = FastOutSlowInEasing.transform(k)
    val textIn = ((time - launch - flight + 0.2f) / 0.8f).coerceIn(0f, 1f)

    // На ночном небе значки строки состояния светлые.
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as android.app.Activity).window
        val bars = WindowCompat.getInsetsController(window, view)
        val light = bars.isAppearanceLightStatusBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = light
            bars.isAppearanceLightNavigationBars = light
        }
    }
    Box(
        Modifier.fillMaxSize().blockTouches()
            .background(Brush.verticalGradient(listOf(Color(0xFF0E1433), Color(0xFF26204A), Color(0xFF4A2B4F))))
            .testTag("seasonFinale"),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = maxWidth.value
            val h = maxHeight.value
            val skyH = h * 0.42f
            val from = Offset(w / 2, h * 0.36f)
            val spot = starSpot(star.season)
            val to = Offset(spot.x * w, 28f + spot.y * (skyH - 28f))
            Canvas(Modifier.fillMaxSize()) {
                val d = density
                // Мелкие звёзды фона.
                for (i in 0 until 60) {
                    val x = ((i * 0.7548f) % 1f) * size.width
                    val y = ((i * 0.5698f) % 1f) * size.height * 0.7f
                    val a = (0.25f + 0.25f * sin(time * 1.5f + i)) * min(1f, time)
                    drawCircle(Color.White.copy(alpha = a), (0.7f + (i % 3) * 0.4f) * d, Offset(x, y))
                }
                // Звёзды прошлых сезонов загораются по очереди.
                for ((i, s) in others.withIndex()) {
                    val f = starSpot(s.season)
                    val a = ((time - 0.2f - i * 0.08f) / 0.5f).coerceIn(0f, 1f)
                    drawSeasonStar(Offset(f.x * size.width, (28f + f.y * (skyH - 28f)) * d), s, time, alpha = a)
                }
                // Новая звезда: взлёт с хвостом, вспышка, потом светит на своём месте.
                if (time > launch) {
                    val p = Offset((from.x + (to.x - from.x) * eased) * d, (from.y + (to.y - from.y) * eased - sin(k * PI.toFloat()) * 40f) * d)
                    if (k < 1f) {
                        for (j in 1..14) {
                            val back = (k - j * 0.018f).coerceAtLeast(0f)
                            val e = FastOutSlowInEasing.transform(back)
                            val q = Offset((from.x + (to.x - from.x) * e) * d, (from.y + (to.y - from.y) * e - sin(back * PI.toFloat()) * 40f) * d)
                            drawCircle(Color(0xFFFFE08A).copy(alpha = 0.6f * (1f - j / 15f)), (5f - j * 0.3f) * d, q)
                        }
                        drawCircle(Color.White, 5f * d, p)
                    } else {
                        val since = time - launch - flight
                        if (since < 1.2f) {
                            val ring = since / 1.2f
                            drawCircle(
                                Color(0xFFFFE08A).copy(alpha = 0.8f * (1f - ring)), radius = (14f + ring * 90f) * d, center = p,
                                style = Stroke(width = 3f * d * (1f - ring) + 1f),
                            )
                        }
                        val grow = (1f + 0.8f * (1f - (since / 0.6f).coerceIn(0f, 1f)))
                        drawSeasonStar(p, star, time, scale = 1.5f * grow)
                    }
                }
            }
            Ogonek(
                Modifier.offset((from.x - 55f).dp, (from.y - 55f + 60f).dp).size(110.dp)
                    .graphicsLayer { translationY = if (time in launch - 0.3f..launch + 0.2f) -sin(((time - launch + 0.3f) / 0.5f) * PI.toFloat()) * 18.dp.toPx() else 0f },
                mood = Mood.Cheer, glow = 0.9f,
            )
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 28.dp, vertical = 20.dp)
                .graphicsLayer { alpha = textIn; translationY = (1f - textIn) * 24.dp.toPx() },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                t("Сезон завершён").uppercase(), color = Color.White.copy(alpha = 0.6f), fontFamily = Body,
                fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 1.6.sp,
            )
            Text(old.title, color = Color.White, fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 26.sp, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatPill(t("Отогрето мест"), "\u2066${star.places} / ${Place.COUNT}\u2069")
                StatPill(t("Освобождено"), fileSize(star.freed))
            }
            Text(
                star.lit,
                color = Color(0xFFFFE08A), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            )
            Text(
                now.kind.arrived + " " + t("Мир Огонька снова уснул под снегом — начинается новое путешествие. Каждый сезон добавляет на небо новую звезду."),
                color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            BigButton(now.kind.greet, Modifier.fillMaxWidth().testTag("seasonGo"), color = Coral, icon = now.kind.icon) { onClose() }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String) {
    Column(
        Modifier.background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, color = Color.White, fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text(label, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
    }
}
