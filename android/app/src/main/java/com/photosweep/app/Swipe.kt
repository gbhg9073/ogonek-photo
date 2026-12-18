package com.photosweep.app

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

// MARK: Список месяцев

@Composable
fun MonthsScreen(model: AppModel) {
    Page(model, "По месяцам") {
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
                            if (left == 0) "Разобрано" else "Осталось ${number(left.toLong())} из ${number(month.items.size.toLong())}",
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

// MARK: Разбор свайпами

@Composable
fun SwipeScreen(model: AppModel, month: Month) {
    var queue by remember { mutableStateOf(month.items.filter { model.isNew(it) }) }
    var position by remember { mutableIntStateOf(0) }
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

    Page(
        model, month.title, trashBar = false,
        actions = {
            if (model.marked.isNotEmpty()) {
                TextButton(onClick = { model.open(Route.Trash) }, modifier = Modifier.testTag("openTrash")) {
                    Icon(Icons.Filled.Delete, null, tint = P.clay)
                    Text(number(model.marked.size.toLong()), color = P.clay, modifier = Modifier.padding(start = 4.dp))
                }
            }
        },
    ) {
        Column(
            Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (current != null) {
                Text("${position + 1} из ${queue.size} · ${current.dateText}", fontSize = 14.sp, color = P.secondary)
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
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(36.dp), verticalAlignment = Alignment.CenterVertically) {
                    Round(Icons.Filled.Delete, P.clay, "Удалить") { decide(true) }
                    Round(Icons.AutoMirrored.Filled.Undo, Color.Gray, "Отменить", enabled = position > 0 && !flying) { undo() }
                    Round(Icons.Filled.Check, P.sage, "Оставить") { decide(false) }
                }
            } else {
                OgonekNote("Месяц разобран", text = "Отмеченное ждёт в корзине.", mood = Mood.Cheer) {
                    if (position > 0) TextButton(onClick = { undo() }) { Text("Отменить последнее", color = P.clay) }
                    TextButton(onClick = {
                        model.reset(month.items.map { it.id }.filter { it in model.kept })
                        queue = (model.months.firstOrNull { it.id == month.id } ?: month).items.filter { model.isNew(it) }
                        position = 0
                    }) { Text("Просмотреть заново", color = P.clay) }
                }
            }
        }
    }
}

@Composable
private fun SwipeCard(m: Media, shift: Float, top: Boolean, onTap: () -> Unit) {
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(P.card).then(if (top) Modifier.clickable(onClick = onTap) else Modifier)
            .testTag(if (top) "topCard" else "nextCard")
            .semantics { contentDescription = if (m.video) "Видео" else "Фото" },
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

@Composable
private fun Round(icon: ImageVector, color: Color, title: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(
        onClick = onClick, enabled = enabled,
        modifier = Modifier.size(64.dp).background(if (enabled) color else color.copy(alpha = 0.4f), CircleShape)
            .semantics { contentDescription = title },
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(28.dp))
    }
}
