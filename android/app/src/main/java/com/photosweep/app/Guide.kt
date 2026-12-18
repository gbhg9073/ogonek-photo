package com.photosweep.app

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Короткая инструкция: пять страниц с живыми картинками.
 * Показывается при первом запуске и открывается из настроек («Как пользоваться»).
 * Картинки нарисованы, а не взяты из галереи: до разрешения доступа фото ещё не видны.
 */

private class GuidePage(val title: String, val text: String, val picture: @Composable () -> Unit)

private val pages = listOf(
    GuidePage(
        "Освободим место на телефоне",
        "Огонёк находит лишние фото и видео: копии, похожие кадры, скриншоты, тяжёлые ролики. " +
            "Всё проверяется прямо на телефоне, фото никуда не отправляются.",
    ) { StoragePicture() },
    GuidePage(
        "Листайте фото по одному",
        "Влево — в корзину, вправо — оставить. Если свайпать неудобно, внизу есть кнопки с подписями. " +
            "Так работают «Все фото подряд», «По месяцам» и «Скриншоты».",
    ) { SwipePicture() },
    GuidePage(
        "Похожие кадры и копии",
        "Серии похожих снимков и одинаковые копии Огонёк находит сам и отмечает лучший. " +
            "Одно нажатие — лучший остаётся, остальные в корзину.",
    ) { SimilarPicture() },
    GuidePage(
        "Корзина — это ещё не удаление",
        "Передумали — нажмите зелёную стрелку, и фото вернётся. Удаляется только после кнопки «Удалить» и вашего «да» в окне телефона. " +
            "Ещё 30 дней удалённое можно вернуть из корзины телефона.",
    ) { TrashPicture() },
    GuidePage(
        "Мир Огонька",
        "Каждые 5 ГБ освобождённого места отогревают одно из восьми мест. " +
            "А самого Огонька на главном экране можно гладить: нажимайте и смотрите, что будет.",
    ) { WorldPicture() },
)

@Composable
fun GuideScreen(onDone: () -> Unit) {
    val pager = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex
    Column(
        Modifier.fillMaxSize().background(P.paper).windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Overline(t("{0} из {1}", pager.currentPage + 1, pages.size), Modifier.padding(start = 16.dp).weight(1f))
            TextButton(onClick = onDone, modifier = Modifier.testTag("skipGuide")) {
                Text(if (last) t("Закрыть") else t("Пропустить"), color = P.secondary, fontSize = 16.sp)
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
            val page = pages[i]
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.padding(top = 8.dp).fillMaxWidth().height(300.dp).clip(RoundedCornerShape(28.dp)).background(P.card),
                    contentAlignment = Alignment.Center,
                ) { page.picture() }
                Text(
                    t(page.title), fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 30.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 28.dp),
                )
                Text(
                    t(page.text), fontSize = 17.sp, lineHeight = 25.sp, color = P.text.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center) {
            for (i in pages.indices) {
                Box(
                    Modifier.padding(horizontal = 4.dp).size(width = if (i == pager.currentPage) 22.dp else 8.dp, height = 8.dp)
                        .background(if (i == pager.currentPage) P.clay else P.line.copy(alpha = 0.25f), CircleShape),
                )
            }
        }
        BigButton(
            if (last) t("Начать") else t("Дальше"),
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp).testTag("nextGuide"),
        ) {
            if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
        }
    }
}

// MARK: Картинки

/** Плавный шаг от 0 до 1 между a и b. */
private fun step(x: Float, a: Float, b: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** Нарисованное «фото»: небо, солнце, холмы. Разные seed дают разные цвета. */
private fun DrawScope.fakePhoto(topLeft: Offset, size: Size, seed: Int, radius: Float = 14f) {
    val skies = listOf(
        Color(0xFF9CC9F0) to Color(0xFFE9F3FB), Color(0xFFF7B39A) to Color(0xFFFCE3C8),
        Color(0xFFB9A7E6) to Color(0xFFF1E3F5), Color(0xFF8FD3C6) to Color(0xFFE5F6EF),
    )
    val hills = listOf(Color(0xFF6FA37A), Color(0xFF8E6E9B), Color(0xFF5E8FB3), Color(0xFFC07B57))
    val (a, b) = skies[seed % skies.size]
    val r = CornerRadius(radius * density)
    drawRoundRect(Brush.verticalGradient(listOf(a, b), startY = topLeft.y, endY = topLeft.y + size.height), topLeft, size, r)
    drawCircle(Color(0xFFFFE08A), size.minDimension * 0.11f, Offset(topLeft.x + size.width * 0.72f, topLeft.y + size.height * 0.3f))
    val hill = Path().apply {
        moveTo(topLeft.x, topLeft.y + size.height * 0.75f)
        quadraticTo(topLeft.x + size.width * 0.3f, topLeft.y + size.height * 0.45f, topLeft.x + size.width * 0.6f, topLeft.y + size.height * 0.72f)
        quadraticTo(topLeft.x + size.width * 0.8f, topLeft.y + size.height * 0.6f, topLeft.x + size.width, topLeft.y + size.height * 0.68f)
        lineTo(topLeft.x + size.width, topLeft.y + size.height - radius * density)
        quadraticTo(topLeft.x + size.width, topLeft.y + size.height, topLeft.x + size.width - radius * density, topLeft.y + size.height)
        lineTo(topLeft.x + radius * density, topLeft.y + size.height)
        quadraticTo(topLeft.x, topLeft.y + size.height, topLeft.x, topLeft.y + size.height - radius * density)
        close()
    }
    drawPath(hill, hills[(seed / 2 + seed) % hills.size])
}

/** Телефон, у которого память освобождается, и Огонёк рядом. */
@Composable
private fun StoragePicture() {
    val t = clock()
    val c = (t % 5f)
    val freed = step(c, 1.2f, 3.2f) * (1f - step(c, 4.4f, 5f))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(
            Modifier.size(width = 120.dp, height = 220.dp).clip(RoundedCornerShape(22.dp)).background(P.paper),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize().padding(12.dp)) {
                // Сетка «фото», часть исчезает.
                val cell = size.width / 3f
                for (i in 0 until 9) {
                    val gone = i % 3 != 1 && i != 4 && freed > (i % 4) / 4f
                    if (gone) continue
                    fakePhoto(Offset((i % 3) * cell + 2f, (i / 3) * cell + 2f), Size(cell - 4f, cell - 4f), i, 4f)
                }
                // Полоса памяти.
                val used = 0.92f - 0.42f * freed
                val y = size.height - 22.dp.toPx()
                drawRoundRect(Color.Gray.copy(alpha = 0.2f), Offset(0f, y), Size(size.width, 10.dp.toPx()), CornerRadius(5.dp.toPx()))
                drawRoundRect(
                    if (used > 0.75f) Danger else Color(0xFF7C9A78), Offset(0f, y),
                    Size(size.width * used, 10.dp.toPx()), CornerRadius(5.dp.toPx()),
                )
            }
            Text(
                t("Занято {0}%", ((0.92f - 0.42f * freed) * 100).roundToInt()), fontSize = 11.sp, color = P.secondary,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Ogonek(Modifier.size(100.dp), mood = if (freed > 0.8f) Mood.Cheer else Mood.Happy, glow = 0.5f + 0.4f * freed)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Icon(Icons.Filled.Lock, null, tint = P.sage, modifier = Modifier.size(16.dp))
                Text(t(" Только на телефоне"), fontSize = 13.sp, color = P.secondary)
            }
        }
    }
}

/** Карточка улетает влево в корзину, следующая — вправо и остаётся. */
@Composable
private fun SwipePicture() {
    val t = clock()
    val c = t % 4.4f
    val left = step(c, 0.5f, 1.3f)
    val right = step(c, 2.7f, 3.5f)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val w = maxWidth
        Box(Modifier.size(width = 170.dp, height = 210.dp)) {
            val top = if (c < 2.2f) 0 else 1
            // Нижняя карточка.
            Canvas(Modifier.fillMaxSize()) { fakePhoto(Offset.Zero, size, top + 1, 18f) }
            val shift = if (top == 0) -left else right
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    translationX = shift * w.toPx() * 0.75f
                    rotationZ = shift * 14f
                    alpha = 1f - 0.6f * kotlin.math.abs(shift)
                },
            ) {
                Canvas(Modifier.fillMaxSize()) { fakePhoto(Offset.Zero, size, top, 18f) }
                val badge = min(1f, kotlin.math.abs(shift) * 3f)
                if (badge > 0f) {
                    Box(
                        Modifier.align(Alignment.Center).size(64.dp).graphicsLayer { alpha = badge }
                            .background(if (top == 0) P.clay else P.sage, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (top == 0) Icons.Filled.Delete else Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                }
            }
        }
        // Палец показывает движение.
        val finger = if (c < 2.2f) -left else right
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)
                .offset { IntOffset((finger * 90.dp.toPx()).roundToInt(), 0) },
        ) {
            Text("👆", fontSize = 34.sp)
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.align(Alignment.TopCenter).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(70.dp)) {
            Text(t("← В корзину"), color = P.clay, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.graphicsLayer { alpha = 0.35f + 0.65f * left * (1f - step(c, 2.2f, 2.4f)) })
            Text(t("Оставить →"), color = P.sage, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.graphicsLayer { alpha = 0.35f + 0.65f * right })
        }
        }
    }
}

/** Три похожих кадра: лучший получает звезду, остальные уходят в корзину. */
@Composable
private fun SimilarPicture() {
    val t = clock()
    val c = t % 5f
    val star = step(c, 0.8f, 1.2f)
    val away = step(c, 2.0f, 2.8f) * (1f - step(c, 4.4f, 4.9f))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 3) {
            val best = i == 1
            Box(
                Modifier.size(if (best) 100.dp else 86.dp).graphicsLayer {
                    if (!best) { scaleX = 1f - 0.15f * away; scaleY = 1f - 0.15f * away }
                },
            ) {
                Canvas(Modifier.fillMaxSize()) { fakePhoto(Offset.Zero, size, 0, 12f) }
                if (best && star > 0f) {
                    Row(
                        Modifier.align(Alignment.TopStart).padding(5.dp).graphicsLayer { alpha = star; scaleX = star; scaleY = star }
                            .background(Color(0xFFFFD60A), RoundedCornerShape(50)).padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Star, null, tint = Color.Black, modifier = Modifier.size(12.dp))
                        Text(t("Лучший"), color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (!best && away > 0f) {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(Color.Red.copy(alpha = 0.35f * away)))
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(5.dp).graphicsLayer { alpha = away }
                            .background(Color.Red, CircleShape).padding(3.dp),
                    ) { Icon(Icons.Filled.Delete, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
                }
            }
        }
    }
}

/** Фото падает в корзину и возвращается по кнопке ↩. */
@Composable
private fun TrashPicture() {
    val t = clock()
    val c = t % 5.2f
    val down = step(c, 0.6f, 1.5f) * (1f - step(c, 3.0f, 3.9f))
    val undo = step(c, 2.4f, 2.7f) * (1f - step(c, 3.9f, 4.2f))
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(width = 200.dp, height = 210.dp), contentAlignment = Alignment.TopCenter) {
            Box(
                Modifier.size(110.dp).graphicsLayer {
                    translationY = down * 120.dp.toPx()
                    scaleX = 1f - 0.55f * down; scaleY = 1f - 0.55f * down
                },
            ) { Canvas(Modifier.fillMaxSize()) { fakePhoto(Offset.Zero, size, 2, 14f) } }
            Box(
                Modifier.align(Alignment.BottomCenter).size(76.dp).background(P.clay.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Delete, null, tint = P.clay, modifier = Modifier.size(40.dp)) }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(bottom = 18.dp).size(44.dp)
                    .graphicsLayer { alpha = undo; scaleX = 0.7f + 0.3f * undo; scaleY = 0.7f + 0.3f * undo }
                    .background(P.sage, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.Undo, null, tint = Color.White) }
        }
        Text(
            if (down > 0.5f) t("В корзине: можно вернуть") else t("Фото на месте"),
            fontSize = 14.sp, color = P.secondary, modifier = Modifier.padding(top = 10.dp),
        )
    }
}

/** Пейзаж оттаивает, Огонёк сияет. */
@Composable
private fun WorldPicture() {
    val t = clock()
    val warmth = (0.5f - 0.5f * cos(t * 2f * PI.toFloat() / 6f))
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Scenery(Place.all[0], warmth, Modifier.fillMaxSize())
        Ogonek(Modifier.padding(bottom = 6.dp).size(110.dp), mood = if (warmth > 0.7f) Mood.Cheer else Mood.Happy, glow = 0.4f + 0.5f * warmth)
        Text(
            if (warmth > 0.7f) t("Лес проснулся") else t("Замёрзший лес"),
            color = Color.White, fontFamily = Display, fontSize = 16.sp,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp)
                .background(Color.Black.copy(alpha = 0.3f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}
