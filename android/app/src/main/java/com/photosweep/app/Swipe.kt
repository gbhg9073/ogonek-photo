package com.photosweep.app

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

// MARK: Список месяцев

@Composable
fun MonthsScreen(model: AppModel) {
    Page(model, t("По месяцам")) {
        LazyColumn(Modifier.fillMaxSize()) {
            items(model.months, key = { it.id }) { month ->
                val left = month.items.count { model.isNew(it) }
                Row(
                    Modifier.fillMaxWidth().clickable { model.open(Route.OneMonth(month.id)) }
                        .testTag("month").padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(month.title, fontSize = 17.sp)
                        Text(
                            if (left == 0) t("Разобрано") else t("Осталось {0} из {1}", number(left.toLong()), number(month.items.size.toLong())),
                            fontSize = 13.sp, color = P.secondary,
                        )
                    }
                    if (left == 0) Icon(Icons.Filled.CheckCircle, null, tint = P.sage)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = P.secondary.copy(alpha = 0.6f))
                }
                HorizontalDivider(Modifier.padding(start = 20.dp), color = P.line)
            }
        }
    }
}

// MARK: Все фото подряд

@Composable
fun AllPhotosScreen(model: AppModel) {
    var menu by remember { mutableStateOf(false) }
    val list = remember(model.items, model.order) { model.ordered(model.order) }
    Page(
        model, t("Все фото"), trashBar = false,
        actions = {
            TrashButton(model)
            Box {
                TextButton(onClick = { menu = true }, modifier = Modifier.testTag("order")) {
                    Text(model.order.title, color = P.clay, fontSize = 15.sp)
                    Icon(Icons.Filled.ArrowDropDown, null, tint = P.clay)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    for (o in Order.entries) {
                        DropdownMenuItem(
                            text = { Text(o.title, fontSize = 17.sp) },
                            leadingIcon = { if (o == model.order) Icon(Icons.Filled.Check, null, tint = P.clay) },
                            onClick = { model.changeOrder(o); menu = false },
                        )
                    }
                }
            }
        },
    ) {
        SwipeDeck(
            model, list, reset = model.order,
            doneTitle = t("Всё просмотрено"), doneText = t("Новых фото пока нет. Отмеченное ждёт в корзине."),
            showSize = model.order == Order.Biggest,
        )
    }
}

// MARK: Разбор одного месяца

@Composable
fun SwipeScreen(model: AppModel, month: Month) {
    Page(model, month.title, trashBar = false, actions = { TrashButton(model) }) {
        SwipeDeck(
            model, month.items, reset = month.id,
            doneTitle = t("Месяц разобран"), doneText = t("Отмеченное ждёт в корзине."),
        )
    }
}

@Composable
fun TrashButton(model: AppModel) {
    if (model.marked.isNotEmpty()) {
        TextButton(onClick = { model.open(Route.Trash) }, modifier = Modifier.testTag("openTrash")) {
            Icon(Icons.Filled.Delete, t("Корзина"), tint = P.clay)
            Text(number(model.marked.size.toLong()), color = P.clay, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

// MARK: Разбор по одному: влево в корзину, вправо оставить

/**
 * Карточки по одной. Уже просмотренное (оставленное или отмеченное) пропускается,
 * поэтому разбор продолжается с того места, где остановились.
 */
@Composable
fun SwipeDeck(
    model: AppModel,
    source: List<Media>,
    reset: Any,
    doneTitle: String,
    doneText: String,
    showSize: Boolean = false,
) {
    val latest by rememberUpdatedState(source)
    var queue by remember(reset) { mutableStateOf(source.filter { model.isNew(it) }) }
    var position by remember(reset) { mutableIntStateOf(0) }
    var flying by remember { mutableStateOf(false) }
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val current = queue.getOrNull(position)

    fun decide(delete: Boolean) {
        val m = current ?: return
        if (flying) return
        flying = true
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (model.swipeHint) model.changeSwipeHint(false)
        model.buddy.onSwipe(delete)
        scope.launch {
            offsetX.animateTo(with(density) { (if (delete) -700 else 700).dp.toPx() }, tween(180))
            if (delete) model.mark(listOf(m.id)) else model.keep(listOf(m.id))
            position += 1
            offsetX.snapTo(0f)
            offsetY.snapTo(0f)
            flying = false
        }
    }

    fun undo() {
        if (position == 0 || flying) return
        // Уже удалённое вернуть нельзя.
        if (model.byId[queue[position - 1].id] == null) return
        position -= 1
        model.reset(listOf(queue[position].id))
    }

    // Всё разобрано: Огонёк радуется вместе с человеком.
    LaunchedEffect(current == null, position) {
        if (current == null && position > 0) model.buddy.later(Moment.Done, 600)
    }

    Column(
        Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (current != null) {
            Text(
                t("{0} из {1} · {2}", number((position + 1).toLong()), number(queue.size.toLong()), current.dateText) +
                    if (showSize) " · ${fileSize(current.size)}" else "",
                fontSize = 15.sp, color = P.secondary,
            )
            val decideNow by rememberUpdatedState<(Boolean) -> Unit>({ decide(it) })
            val flyingNow by rememberUpdatedState(flying)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val limit = constraints.maxWidth * 0.3f
                // Жест висит на самом поле, а не на карточке: обработчик создаётся один раз
                // и не теряет первый свайп, пока карточка перестраивается.
                Box(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        // Сдвиг считаем от точки касания до точки отпускания: если кадры
                        // запаздывают и движения склеиваются, решение всё равно верное.
                        val tracker = VelocityTracker()
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            tracker.resetTracking()
                            tracker.addPosition(down.uptimeMillis, down.position)
                            var dragging = false
                            var dx = 0f
                            var dy = 0f
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                tracker.addPosition(change.uptimeMillis, change.position)
                                dx = change.position.x - down.position.x
                                dy = change.position.y - down.position.y
                                if (!dragging && hypot(dx, dy) > slop && !flyingNow) dragging = true
                                if (dragging) {
                                    change.consume()
                                    if (!flyingNow) scope.launch { offsetX.snapTo(dx); offsetY.snapTo(dy) }
                                }
                                if (!change.pressed) break
                            }
                            if (dragging && !flyingNow) {
                                val x = dx + tracker.calculateVelocity().x * 0.15f
                                when {
                                    x < -limit -> decideNow(true)
                                    x > limit -> decideNow(false)
                                    else -> scope.launch {
                                        launch { offsetX.animateTo(0f, spring()) }
                                        offsetY.animateTo(0f, spring())
                                    }
                                }
                            }
                        }
                    },
                ) {
                    // Следующие карточки уже загружаются под верхней.
                    val visible = queue.subList(position, min(position + 3, queue.size)).reversed()
                    for (m in visible) {
                        key(m.id) {
                            val top = m.id == current.id
                            Box(
                                Modifier.fillMaxSize().graphicsLayer {
                                    if (top) {
                                        translationX = offsetX.value
                                        translationY = offsetY.value
                                        rotationZ = offsetX.value / density.density / 25f
                                    }
                                    alpha = if (top || offsetX.value != 0f) 1f else 0f
                                },
                            ) {
                                SwipeCard(m, if (top) offsetX.value / density.density else 0f, top) { model.preview = m }
                            }
                        }
                    }
                    if (model.swipeHint && offsetX.value == 0f) SwipeHint()
                }
            }
            // Кнопки стоят как свайпы: корзина слева, «оставить» справа — и в арабском тоже.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Bottom) {
                Round(Icons.Filled.Delete, P.clay, t("В корзину"), "swipeDelete") { decide(true) }
                Round(Icons.AutoMirrored.Filled.Undo, Color.Gray, t("Отменить"), "swipeUndo", enabled = position > 0 && !flying, small = true) { undo() }
                Round(Icons.Filled.Check, P.sage, t("Оставить"), "swipeKeep") { decide(false) }
            }
            }
        } else {
            OgonekNote(doneTitle, text = doneText, mood = Mood.Cheer) {
                if (position > 0) TextButton(onClick = { undo() }) { Text(t("Отменить последнее"), color = P.clay, fontSize = 16.sp) }
                if (model.marked.isNotEmpty()) BigButton(t("Открыть корзину"), icon = Icons.Filled.Delete) { model.open(Route.Trash) }
                TextButton(onClick = {
                    model.reset(latest.map { it.id }.filter { it in model.kept })
                    queue = latest.filter { model.isNew(it) }
                    position = 0
                }) { Text(t("Просмотреть заново"), color = P.clay, fontSize = 16.sp) }
            }
        }
    }
}

/** Подсказка для первого раза: рука водит по фото, стрелки объясняют, что куда. Касания не ловит. */
@Composable
private fun SwipeHint() {
    val t = clock()
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(t("Проведите пальцем по фото"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Icon(
                Icons.Filled.TouchApp, null, tint = Color.White,
                modifier = Modifier.size(64.dp).graphicsLayer { translationX = sin(t * 2.2f) * 70.dp.toPx() },
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HintPill(t("← В корзину"), P.clay)
                    HintPill(t("Оставить →"), P.sage)
                }
            }
        }
    }
}

@Composable
private fun HintPill(text: String, color: Color) {
    Text(
        text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.background(color, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun SwipeCard(m: Media, shift: Float, top: Boolean, onTap: () -> Unit) {
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(P.card).then(if (top) Modifier.clickable(onClick = onTap) else Modifier)
            .testTag(if (top) "topCard" else "nextCard")
            .semantics { contentDescription = if (m.video) t("Видео") else t("Фото") },
        contentAlignment = Alignment.Center,
    ) {
        MediaImage(m, Modifier.fillMaxSize(), side = 1600, crop = false)
        if (m.video) {
            Row(
                Modifier.background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White)
                Text(durationText(m.duration), color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
        if (top && shift != 0f) {
            val delete = shift < 0
            Box(
                Modifier.size(96.dp).graphicsLayer { alpha = min(1f, abs(shift) / 120f) }
                    .background(if (delete) P.clay else P.sage, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (delete) Icons.Filled.Delete else Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(52.dp))
            }
        }
    }
}

/** Круглая кнопка с подписью снизу: понятно и без свайпов. */
@Composable
private fun Round(
    icon: ImageVector, color: Color, title: String, tag: String,
    enabled: Boolean = true, small: Boolean = false, onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val side = if (small) 52.dp else 64.dp
        IconButton(
            onClick = onClick, enabled = enabled,
            modifier = Modifier.size(side).background(if (enabled) color else color.copy(alpha = 0.4f), CircleShape)
                .testTag(tag).semantics { contentDescription = title },
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(if (small) 24.dp else 28.dp))
        }
        Text(title, fontSize = 13.sp, color = if (enabled) P.text else P.secondary)
    }
}
