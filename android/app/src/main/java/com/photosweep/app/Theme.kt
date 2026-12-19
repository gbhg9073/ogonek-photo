package com.photosweep.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

// MARK: Цвета

class Palette(
    val paper: Color, val card: Color, val clay: Color, val sage: Color, val sky: Color, val plum: Color,
    val text: Color, val secondary: Color, val line: Color,
)

val LightPalette = Palette(
    paper = Color(0xFFFAF7F0), card = Color(0xFFFFFFFF), clay = Color(0xFFB9573A), sage = Color(0xFF7C9A78),
    sky = Color(0xFF6F96B0), plum = Color(0xFF9A7596), text = Color(0xFF2B2622), secondary = Color(0xFF8A827A),
    line = Color(0x14000000),
)
val DarkPalette = Palette(
    paper = Color(0xFF1C1A18), card = Color(0xFF2A2724), clay = Color(0xFFC9694B), sage = Color(0xFF8FAE8A),
    sky = Color(0xFF83A9C2), plum = Color(0xFFB08BAC), text = Color(0xFFF2ECE4), secondary = Color(0xFFA69D93),
    line = Color(0x22FFFFFF),
)

// Цвета Огонька - те же, что в игре.
val Coral = Color(0xFFD97757)
val Ember = Color(0xFFB4553A)
val Cream = Color(0xFFF8E6D2)
val Face = Color(0xFF3A2420)
val Smile = Color(0xFF8A3A2A)
val Blush = Color(0xFFFF7864)
val Danger = Color(0xFFD64535)

lateinit var P: Palette
    private set

// Шрифты: Unbounded для заголовков (широкий, с характером), Onest для текста и цифр. Оба OFL, лицензии в assets/licenses.
/** Заголовки. Unbounded широкий, поэтому заголовки чуть мельче обычного; 400 и 500 рисуются одним начертанием. */
val Display = FontFamily(
    Font(R.font.unbounded_500, FontWeight.Normal),
    Font(R.font.unbounded_500, FontWeight.Medium),
    Font(R.font.unbounded_600, FontWeight.SemiBold),
    Font(R.font.unbounded_600, FontWeight.Bold),
)

/** Основной текст, кнопки, цифры. */
val Body = FontFamily(
    Font(R.font.onest_400, FontWeight.Normal),
    Font(R.font.onest_500, FontWeight.Medium),
    Font(R.font.onest_600, FontWeight.SemiBold),
    Font(R.font.onest_700, FontWeight.Bold),
)

private val typography = Typography().let { t ->
    fun TextStyle.body() = copy(fontFamily = Body)
    t.copy(
        displayLarge = t.displayLarge.copy(fontFamily = Display), displayMedium = t.displayMedium.copy(fontFamily = Display),
        displaySmall = t.displaySmall.copy(fontFamily = Display), headlineLarge = t.headlineLarge.copy(fontFamily = Display),
        headlineMedium = t.headlineMedium.copy(fontFamily = Display), headlineSmall = t.headlineSmall.copy(fontFamily = Display, fontSize = 20.sp),
        titleLarge = t.titleLarge.body(), titleMedium = t.titleMedium.body(), titleSmall = t.titleSmall.body(),
        bodyLarge = t.bodyLarge.body(), bodyMedium = t.bodyMedium.body(), bodySmall = t.bodySmall.body(),
        labelLarge = t.labelLarge.body(), labelMedium = t.labelMedium.body(), labelSmall = t.labelSmall.body(),
    )
}

/** Подпись раздела в деловом стиле: мелкие прописные с разрядкой. */
@Composable
fun Overline(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), modifier = modifier, fontFamily = Body, fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp, letterSpacing = 1.6.sp, color = P.secondary,
    )
}

@Composable
fun OgonekTheme(mode: ThemeMode = ThemeMode.System, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    P = if (dark) DarkPalette else LightPalette
    // Значки строки состояния и навигации - под цвет выбранной темы, а не системной.
    val activity = LocalContext.current as? ComponentActivity
    LaunchedEffect(dark) {
        val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        activity?.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
    val scheme: ColorScheme = if (dark) darkColorScheme(
        primary = P.clay, onPrimary = Color.White, background = P.paper, surface = P.paper,
        onBackground = P.text, onSurface = P.text, surfaceVariant = P.card, onSurfaceVariant = P.secondary,
        secondaryContainer = P.card, surfaceContainer = P.card, surfaceContainerHigh = P.card,
        outline = P.secondary, outlineVariant = P.line,
    ) else lightColorScheme(
        primary = P.clay, onPrimary = Color.White, background = P.paper, surface = P.paper,
        onBackground = P.text, onSurface = P.text, surfaceVariant = P.card, onSurfaceVariant = P.secondary,
        secondaryContainer = Color(0xFFF1E6DC), surfaceContainer = P.card, surfaceContainerHigh = P.card,
        outline = P.secondary, outlineVariant = P.line,
    )
    MaterialTheme(colorScheme = scheme, typography = typography) {
        // P - не состояние Compose: при смене темы экраны строятся заново.
        key(dark) { CompositionLocalProvider(LocalContentColor provides P.text, content = content) }
    }
}

/** Время в секундах для анимаций; стоит на месте, если анимации в системе выключены. */
@Composable
fun clock(): Float {
    var t by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { t = it - start }
    }
    return t / 1000f
}

// MARK: Огонёк

enum class Mood { Happy, Busy, Sleepy, Cheer }

/** Герой нашей игры: коралловая звёздочка с кремовым лицом. Рисуется в квадрате 200×200. */
@Composable
fun Ogonek(modifier: Modifier = Modifier, mood: Mood = Mood.Happy, glow: Float = 0.6f, turn: Float = 0f, boost: Float = 0f) {
    val time = clock()
    Canvas(modifier.aspectRatio(1f)) {
        val k = minOf(size.width, size.height) / 200f
        translate(size.width / 2, size.height / 2) {
            scale(k, k, pivot = Offset.Zero) {
                drawGlow(time, mood, glow)
                drawRays(time, mood, turn, boost)
                drawFace(time, mood)
            }
        }
    }
}

private fun DrawScope.drawGlow(time: Float, mood: Mood, glow: Float) {
    val power = (if (mood == Mood.Sleepy) 0.25f else glow) * (0.92f + 0.08f * sin(time * 1.7f))
    val warm = Color(1f, 0.68f, 0.36f)
    drawCircle(
        Brush.radialGradient(
            0f to warm.copy(alpha = power), 0.2f to warm.copy(alpha = power), 1f to warm.copy(alpha = 0f),
            center = Offset.Zero, radius = 100f,
        ),
        radius = 100f, center = Offset.Zero,
    )
}

private fun DrawScope.drawRays(time: Float, mood: Mood, extra: Float = 0f, boost: Float = 0f) {
    val turn = extra + when (mood) {
        Mood.Busy -> (time * 45f) % 360f
        Mood.Sleepy -> 17f
        else -> 17f + sin(time * 0.9f) * 5f
    }
    for (i in 0 until 8) {
        rotate(i * 45f + turn, pivot = Offset.Zero) {
            val wave = if (mood == Mood.Sleepy) -4f else sin(time * 2.2f + i) * 1.8f
            val long = (if (i % 2 == 0) 66f else 57f) + wave + (if (mood == Mood.Cheer) 5f else 0f) + boost
            val shape = Path().apply {
                moveTo(-19f, -20f); lineTo(-10.5f, -long); lineTo(10.5f, -long); lineTo(19f, -20f); close()
            }
            drawPath(shape, Coral)
            drawCircle(Ember, radius = 10.5f, center = Offset(0f, -long))
        }
    }
}

private fun DrawScope.drawFace(time: Float, mood: Mood) {
    drawCircle(Coral, 38f, Offset.Zero)
    drawCircle(Cream, 31f, Offset.Zero)
    for (x in listOf(-20f, 20f)) drawOval(Blush.copy(alpha = 0.75f), Offset(x - 5.5f, 4f), Size(11f, 6f))
    val line = Stroke(width = 3.4f, cap = StrokeCap.Round)
    // Моргает примерно раз в четыре секунды.
    val blink = time % 4f < 0.14f && time > 0f
    for (x in listOf(-11f, 11f)) {
        if (mood == Mood.Sleepy || mood == Mood.Cheer || blink) {
            val bend = if (mood == Mood.Cheer) -6f else 5f
            val eye = Path().apply { moveTo(x - 5, -3f); quadraticTo(x, -3f + bend, x + 5, -3f) }
            drawPath(eye, Face, style = line)
        } else {
            drawOval(Face, Offset(x - 5, -11f), Size(10f, 14f))
            drawOval(Color.White, Offset(x - 1.5f, -9f), Size(4f, 4f))
        }
    }
    if (mood == Mood.Cheer) {
        val mouth = Path().apply { moveTo(-8f, 7f); quadraticTo(0f, 25f, 8f, 7f); close() }
        drawPath(mouth, Smile)
    } else {
        val w = if (mood == Mood.Sleepy) 4f else 7f
        val mouth = Path().apply { moveTo(-w, 9f); quadraticTo(0f, 9f + w, w, 9f) }
        drawPath(mouth, Smile, style = line)
    }
}

// MARK: Пейзаж из «Огонька». Холод и снег тают вместе с ростом тепла.

fun coldFilter(warmth: Float): ColorFilter {
    val cold = 1f - warmth
    val m = ColorMatrix().apply { setToSaturation(1f - 0.7f * cold) }
    val tint = ColorMatrix(floatArrayOf(
        1f - 0.36f * cold, 0f, 0f, 0f, 0f,
        0f, 1f - 0.20f * cold, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    ))
    m.timesAssign(tint)
    return ColorFilter.colorMatrix(m)
}

@Composable
fun Scenery(place: Place, warmth: Float, modifier: Modifier = Modifier, season: SeasonKind? = null) {
    Box(modifier) {
        Image(
            painterResource(place.image), contentDescription = null,
            contentScale = ContentScale.Crop, colorFilter = coldFilter(warmth),
            modifier = Modifier.fillMaxSize(),
        )
        val cold = 1f - warmth
        if (cold > 0.02f) Snow(cold, Modifier.fillMaxSize())
        if (season != null) SeasonLife(season, warmth, Modifier.fillMaxSize())
    }
}

@Composable
private fun Snow(cold: Float, modifier: Modifier) {
    val time = clock()
    Canvas(modifier) {
        for (i in 0 until (70 * cold).toInt()) {
            val seed = i.toFloat()
            val near = (seed * 0.37f) % 1f
            val fall = (seed * 0.618f + time * (0.03f + 0.05f * near)) % 1f
            val x = (seed * 0.7548f) % 1f * size.width + sin(time * 0.7f + seed) * 9f * density
            val r = (1f + near * 2.2f) * density
            drawCircle(Color.White.copy(alpha = 0.45f + 0.45f * near), r, Offset(x, fall * size.height))
        }
    }
}

// MARK: Пустые экраны

@Composable
fun OgonekNote(
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    mood: Mood = Mood.Happy,
    actions: @Composable () -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Ogonek(Modifier.size(150.dp), mood = mood)
        Text(title, fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 20.sp, textAlign = TextAlign.Center)
        if (text != null) Text(text, color = P.secondary, textAlign = TextAlign.Center)
        actions()
    }
}
