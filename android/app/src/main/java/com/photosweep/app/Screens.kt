package com.photosweep.app

import android.provider.MediaStore
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.filled.Crop169
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Слой поверх экрана: касания не проходят к тому, что под ним. */
fun Modifier.blockTouches() = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent().changes.forEach { it.consume() }
    }
}

/** Касание отмечает, долгое нажатие открывает крупно. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tapOrHold(onTap: () -> Unit, onHold: () -> Unit) = combinedClickable(onClick = onTap, onLongClick = onHold)

// MARK: Тяжёлые видео

@Composable
fun VideosScreen(model: AppModel) {
    var onlyRecordings by remember { mutableStateOf(false) }
    val rows = model.videos.filter { !onlyRecordings || it.recording }.sortedByDescending { it.size }
    Page(model, t("Тяжёлые видео")) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Только записи экрана"), Modifier.weight(1f), fontSize = 17.sp)
                    Switch(onlyRecordings, { onlyRecordings = it }, colors = switchColors())
                }
            }
            items(rows, key = { it.id }) { m ->
                val on = m.id in model.marked
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tile(m, Modifier.size(84.dp).clip(RoundedCornerShape(8.dp)).clickable { model.preview = m })
                    Row(
                        Modifier.weight(1f).clickable { model.toggle(m.id) }.testTag("videoRow").padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(fileSize(m.size), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                            Text(m.dateText, fontSize = 12.sp, color = P.secondary)
                        }
                        Icon(
                            if (on) Icons.Filled.Delete else Icons.Filled.RadioButtonUnchecked, null,
                            tint = if (on) Danger else P.secondary, modifier = Modifier.size(30.dp),
                        )
                    }
                }
            }
        }
        if (rows.isEmpty()) OgonekNote(t("Здесь пусто"), Modifier.padding(top = 100.dp), mood = Mood.Sleepy)
    }
}

@Composable
fun switchColors() = SwitchDefaults.colors(checkedTrackColor = P.clay, checkedThumbColor = Color.White)

// MARK: Похожие и копии

@Composable
fun GroupsScreen(model: AppModel, copies: Boolean) {
    val scanner = model.scanner
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { if (!scanner.ready) scanner.refresh(model.items) }
    // Группы, по которым решение уже принято, прячем.
    val groups = (if (copies) scanner.copies else scanner.similar).mapNotNull { g ->
        if (g.ids.all { it in model.settled }) return@mapNotNull null
        val alive = g.items.mapNotNull { model.byId[it.id] }
        if (alive.size < 2) null else if (alive.size == g.items.size) g else PhotoGroup(g.id, alive)
    }
    Page(model, if (copies) t("Копии") else t("Похожие кадры")) {
        LazyColumn(
            Modifier.fillMaxSize().testTag("groups"),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            item {
                ScanPanel(model, copies) { scope.launch { scanner.refresh(model.items) } }
            }
            if (groups.isEmpty() && scanner.ready && !scanner.running && scanner.done > 0) {
                item { OgonekNote(t("Всё разобрано"), text = t("Здесь тепло и порядок."), mood = Mood.Cheer) }
            }
            items(groups, key = { it.id }) { g ->
                GroupCard(model, g, copies) { model.preview = it }
            }
        }
    }
}

@Composable
private fun ScanPanel(model: AppModel, copies: Boolean, onLimit: () -> Unit) {
    val scanner = model.scanner
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (scanner.running) {
            Ogonek(Modifier.size(130.dp).align(Alignment.CenterHorizontally), mood = Mood.Busy)
            Text(t("Проверено {0} из {1}", number(scanner.done.toLong()), number(scanner.total.toLong())))
            LinearProgressIndicator(
                progress = { scanner.done.toFloat() / maxOf(scanner.total, 1) }, color = P.clay, trackColor = P.line,
                modifier = Modifier.fillMaxWidth(), drawStopIndicator = {},
            )
            Text(t("Держите программу открытой. Можно остановить и продолжить позже."), fontSize = 13.sp, color = P.secondary)
            OutlinedButton(onClick = { scanner.stop() }) { Text(t("Остановить"), color = P.clay) }
        } else if (scanner.done < scanner.total) {
            Text(
                if (scanner.done == 0) t("Программа один раз просмотрит все фото прямо на телефоне. На большой галерее это займёт время, лучше поставить телефон на зарядку.")
                else t("Проверено {0} из {1}.", number(scanner.done.toLong()), number(scanner.total.toLong())),
            )
            if (scanner.skipped > 0) {
                Text(t("Пропущено {0}: их не удалось прочитать. Они остаются на месте.", files(scanner.skipped)),
                    fontSize = 13.sp, color = P.secondary)
            }
            scanner.failed?.let { Text(t("Проверка прервалась: {0}", it), fontSize = 13.sp, color = Danger) }
            BigButton(if (scanner.done == 0) t("Начать проверку") else t("Продолжить проверку"), Modifier.testTag("startScan")) {
                model.startScan()
            }
        }
        if (!copies && scanner.done > 0) {
            Text(t("Насколько похожие искать"), fontSize = 15.sp)
            var value by remember { mutableStateOf(scanner.limit) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("почти одно"), fontSize = 12.sp, color = P.secondary)
                Slider(
                    value, { value = it }, Modifier.weight(1f).padding(horizontal = 8.dp),
                    valueRange = Scanner.MIN_LIMIT..Scanner.MAX_LIMIT,
                    onValueChangeFinished = { scanner.changeLimit(value); onLimit() },
                    colors = SliderDefaults.colors(thumbColor = P.clay, activeTrackColor = P.clay),
                )
                Text(t("свободнее"), fontSize = 12.sp, color = P.secondary)
            }
        }
    }
}

@Composable
private fun GroupCard(model: AppModel, group: PhotoGroup, copies: Boolean, onPreview: (Media) -> Unit) {
    val scanner = model.scanner
    // Лучший выбираем среди тех, что ещё не в корзине.
    val free = group.items.filter { it.id !in model.marked }
    val best = scanner.best(free.ifEmpty { group.items }, copies)
    val anyMarked = free.size < group.items.size
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(t("{0} · {1} шт.", group.items.first().dateText, group.items.size), fontSize = 14.sp, color = P.secondary,
            modifier = Modifier.padding(horizontal = 16.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(group.items, key = { it.id }) { m ->
                Tile(
                    m, Modifier.size(150.dp).clip(RoundedCornerShape(10.dp))
                        .tapOrHold({ model.toggle(m.id) }, { onPreview(m) }),
                    marked = m.id in model.marked, best = m.id == best?.id,
                )
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Число на кнопке честно говорит, сколько уйдёт в корзину.
            BigButton(t("Лучший, {0} в корзину", group.items.size - 1), Modifier.testTag("keepBest")) {
                best?.let { model.keepBest(it.id, group.ids) }
            }
            OutlinedButton(
                onClick = { model.keepUnmarked(group.ids) }, enabled = free.isNotEmpty(),
                modifier = Modifier.height(54.dp), shape = RoundedCornerShape(16.dp),
            ) { Text(if (anyMarked) t("Готово") else t("Оставить все"), color = P.clay, fontSize = 16.sp) }
        }
        Text(t("Касание отмечает на удаление, долгое нажатие открывает крупно."), fontSize = 11.sp, color = P.secondary,
            modifier = Modifier.padding(horizontal = 16.dp))
    }
}

// MARK: Скриншоты

@Composable
fun ScreenshotsScreen(model: AppModel) {
    val grid = model.shotsGrid
    Page(
        model, t("Скриншоты"), trashBar = grid,
        actions = {
            if (!grid) TrashButton(model)
            if (model.screenshots.isNotEmpty()) {
                TextButton(onClick = { model.changeShotsGrid(!grid) }, modifier = Modifier.testTag("shotsMode")) {
                    Icon(if (grid) Icons.Filled.Crop169 else Icons.Filled.GridView, null, tint = P.clay, modifier = Modifier.padding(end = 4.dp))
                    Text(if (grid) t("Крупно") else t("Сеткой"), color = P.clay, fontSize = 15.sp)
                }
            }
        },
    ) {
        if (model.screenshots.isEmpty()) {
            OgonekNote(t("Скриншотов нет"), Modifier.padding(top = 100.dp))
        } else if (!grid) {
            SwipeDeck(
                model, model.screenshots, reset = "shots",
                doneTitle = t("Все скриншоты просмотрены"), doneText = t("Отмеченное ждёт в корзине. Сеткой можно выбрать сразу много."),
            )
        } else ScreenshotsGrid(model)
    }
}

@Composable
private fun ScreenshotsGrid(model: AppModel) {
    run {
        LazyVerticalGrid(
            GridCells.Fixed(4), Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (month in model.screenshotMonths) {
                item(key = "h" + month.id, span = { GridItemSpan(maxLineSpan) }) {
                    // «Избранное» общей кнопкой не трогаем.
                    val ids = month.items.filter { !it.favorite }.map { it.id }
                    val all = ids.isNotEmpty() && ids.all { it in model.marked }
                    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(month.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        TextButton(onClick = { if (all) model.unmark(ids) else model.mark(ids) }, enabled = ids.isNotEmpty()) {
                            Text(if (all) t("Снять") else t("Отметить все"), color = P.clay)
                        }
                    }
                }
                items(month.items, key = { it.id }) { m ->
                    Tile(m, Modifier.tapOrHold({ model.toggle(m.id) }, { model.preview = m }), marked = m.id in model.marked)
                }
            }
        }
    }
}

// MARK: Корзина

@Composable
fun TrashScreen(model: AppModel) {
    val list = model.markedItems
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val request = rememberSystemRequest()
    val resolver = LocalContext.current.contentResolver

    Page(
        model, t("Корзина"),
        bottom = {
            if (list.isEmpty()) {
                Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
            } else {
                BottomPanel {
                    if (working) {
                        Text(t("Подтвердите в окне Android…"), fontSize = 13.sp, color = P.secondary)
                    } else if (model.rawWaits) {
                        Text(t("Снимки RAW удаляются отдельно, следующим нажатием."), fontSize = 13.sp, color = P.secondary)
                    }
                    BigButton(
                        t("Удалить {0}{1}", files(model.nextBatch.size), sizeSuffix(model.nextBatchBytes)),
                        Modifier.fillMaxWidth().testTag("deleteButton"), color = Danger, icon = Icons.Filled.Delete,
                        enabled = !working,
                    ) {
                        working = true
                        scope.launch {
                            try {
                                // Android сам покажет окно подтверждения. Файлы уходят в корзину телефона на 30 дней.
                                model.deleted = model.deleteMarked { batch ->
                                    request(MediaStore.createTrashRequest(resolver, batch.map { it.uri }, true))
                                }
                            } catch (e: Throwable) {
                                message = t("Не получилось удалить: {0}", e.message ?: e)
                            }
                            working = false
                        }
                    }
                }
            }
        },
    ) {
        LazyVerticalGrid(
            GridCells.Fixed(4), Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(bottom = 8.dp)) {
                    Text(t("Это ещё не удаление: фото лежат здесь, пока вы не нажмёте «Удалить» внизу."),
                        fontSize = 15.sp, modifier = Modifier.padding(horizontal = 16.dp))
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RestoreBadge(Modifier.padding(end = 8.dp))
                        Text(t("— не удалять, вернуть на место. Нажмите на фото, чтобы рассмотреть крупно."),
                            fontSize = 13.sp, color = P.secondary)
                    }
                    Card(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(t("Пробный режим"), fontSize = 17.sp)
                                Text(t("За один раз удаляется не больше {0} файлов", AppModel.TRIAL_LIMIT), fontSize = 13.sp, color = P.secondary)
                            }
                            Switch(model.trial, { model.changeTrial(it) }, Modifier.testTag("trial"), colors = switchColors())
                        }
                    }
                }
            }
            items(list, key = { it.id }) { m ->
                // Пока открыто окно Android, список менять нельзя: запрос уже отправлен.
                Box(Modifier.clickable { model.preview = m }.testTag("trashTile")) {
                    Tile(m)
                    RestoreBadge(
                        Modifier.align(Alignment.BottomEnd).padding(4.dp)
                            .clickable(enabled = !working) { model.unmark(listOf(m.id)) }
                            .testTag("restoreOne"),
                    )
                }
            }
        }
        if (list.isEmpty()) OgonekNote(t("Корзина пуста"), Modifier.padding(top = 160.dp), mood = Mood.Sleepy)
    }
        message?.let {
        AlertDialog(
            onDismissRequest = { message = null },
            confirmButton = { TextButton(onClick = { message = null }) { Text(t("Понятно"), color = P.clay) } },
            title = { Text(t("Корзина")) }, text = { Text(it) },
        )
    }
}

// MARK: Корзина телефона

/** Удалённое лежит здесь 30 дней: можно вернуть или стереть сразу, чтобы освободить место. */
@Composable
fun PhoneTrashScreen(model: AppModel) {
    val scope = rememberCoroutineScope()
    val request = rememberSystemRequest()
    val resolver = LocalContext.current.contentResolver
    var chosen by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var working by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { model.loadPhoneTrash() }
    val list = model.phoneTrash
    val target = if (chosen.isEmpty()) list else list.filter { it.id in chosen }
    val bytes = target.sumOf { it.size }

    fun run(forever: Boolean) {
        working = true
        scope.launch {
            val uris = target.map { it.uri }
            runCatching {
                request(
                    if (forever) MediaStore.createDeleteRequest(resolver, uris)
                    else MediaStore.createTrashRequest(resolver, uris, false),
                )
            }
            chosen = emptySet()
            model.loadPhoneTrash()
            model.reload()
            working = false
        }
    }

    Page(
        model, t("Корзина телефона"), trashBar = false,
        bottom = {
            if (list.isEmpty()) Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
            else BottomPanel {
                BigButton(
                    (if (chosen.isEmpty()) t("Удалить всё навсегда") else t("Удалить навсегда {0}", chosen.size)) + sizeSuffix(bytes),
                    Modifier.fillMaxWidth().testTag("eraseButton"), color = Danger, icon = Icons.Filled.DeleteForever,
                    enabled = !working,
                ) { run(forever = true) }
                OutlinedButton(
                    onClick = { run(forever = false) }, enabled = !working,
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("restoreButton"), shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Filled.RestoreFromTrash, null, tint = P.clay, modifier = Modifier.padding(end = 8.dp))
                    Text(if (chosen.isEmpty()) t("Вернуть всё в галерею") else t("Вернуть {0} в галерею", chosen.size), color = P.clay)
                }
            }
        },
    ) {
        LazyVerticalGrid(
            GridCells.Fixed(4), Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    t("Удалённое хранится здесь до 30 дней, потом Android сотрёт его сам. Место освободится сразу, если удалить навсегда. Касание выбирает отдельные файлы."),
                    fontSize = 13.sp, color = P.secondary, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                )
            }
            items(list, key = { it.id }) { m ->
                Box(Modifier.clickable { chosen = if (m.id in chosen) chosen - m.id else chosen + m.id }) {
                    Tile(m)
                    if (m.id in chosen) {
                        Box(Modifier.matchParentSize().background(P.clay.copy(alpha = 0.35f)))
                        Icon(Icons.Filled.CheckCircle, null, tint = Color.White,
                            modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(24.dp))
                    }
                }
            }
        }
        if (list.isEmpty()) OgonekNote(t("Корзина телефона пуста"), Modifier.padding(top = 160.dp), mood = Mood.Sleepy)
    }
}

/** Значок «вернуть»: круглая стрелка назад. */
@Composable
fun RestoreBadge(modifier: Modifier = Modifier) {
    Box(
        modifier.size(34.dp).background(P.sage, CircleShape).semantics { contentDescription = t("Не удалять") },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.AutoMirrored.Filled.Undo, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
}

private fun Modifier.matchParentSize() = this.then(Modifier.fillMaxSize())

// MARK: Итог удаления

@Composable
fun DeletedDialog(model: AppModel, result: Deletion, onClose: () -> Unit) {
    // Картинка начинает с прежнего тепла и теплеет на глазах.
    val before = Journey(maxOf(0, model.seasonFreed - result.bytes))
    val after = Journey(model.seasonFreed)
    val moved = after.index > before.index || (after.finished && !before.finished)
    val target = if (moved) 1f else after.warmth.toFloat()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(400); shown = true }
    val warmth by animateFloatAsState(if (shown) target else before.warmth.toFloat(), tween(2500), label = "warmth")

    run {
        Column(Modifier.fillMaxSize().blockTouches().background(P.paper).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(380.dp), contentAlignment = Alignment.BottomCenter) {
                Scenery(before.place, warmth, Modifier.fillMaxSize())
                Ogonek(Modifier.size(150.dp).padding(bottom = 8.dp), mood = Mood.Cheer, glow = 0.8f)
            }
            Column(
                Modifier.fillMaxWidth().padding(24.dp).windowInsetsPadding(WindowInsets.navigationBars),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(if (moved) before.place.thawed else t("Стало теплее"), fontFamily = Display, fontWeight = FontWeight.Medium,
                    fontSize = 22.sp, textAlign = TextAlign.Center)
                Text(t("Освобождено {0} · {1}", fileSize(result.bytes), files(result.count)), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag(if (result.exact) "exact" else "notExact")) {
                    Icon(if (result.exact) Icons.Filled.Shield else Icons.Filled.Warning, null, tint = P.clay,
                        modifier = Modifier.padding(end = 8.dp).size(20.dp))
                    Text(
                        if (result.exact) t("Проверено: удалено только отмеченное")
                        else t("Галерея изменилась не только из-за удаления. Загляните в «Корзину телефона»."),
                        fontSize = 15.sp,
                    )
                }
                Text(
                    t("Файлы 30 дней лежат в корзине телефона, их можно вернуть. Чтобы место освободилось сразу, откройте на главном экране «Корзина телефона» и удалите их навсегда."),
                    color = P.secondary, textAlign = TextAlign.Center,
                )
                BigButton(t("Спасибо, Огонёк"), Modifier.padding(top = 8.dp).testTag("thanks")) {
                    onClose()
                    model.buddy.later(Moment.Freed, 1_500)
                }
                TextButton(onClick = { onClose(); model.open(Route.PhoneTrash) }) {
                    Text(t("Открыть корзину телефона"), color = P.clay)
                }
                DeletedExtras(model, moved, onClose)
            }
        }
    }
}

// MARK: Просмотр на весь экран

@Composable
fun PreviewDialog(model: AppModel, m: Media, onClose: () -> Unit) {
    // На чёрном фоне значки строки состояния - светлые.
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
    run {
        Column(Modifier.fillMaxSize().background(Color.Black).blockTouches()) {
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(m.dateText, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text(t("Готово"), color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (m.video) VideoPlayer(m, Modifier.fillMaxSize()) else ZoomImage(m, Modifier.fillMaxSize())
            }
            val on = m.id in model.marked
            Column(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (on) {
                    Text(t("Это фото в корзине и будет удалено, когда вы нажмёте «Удалить»."),
                        color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    BigButton(t("Не удалять"), Modifier.fillMaxWidth().testTag("previewRestore"), color = P.sage,
                        icon = Icons.AutoMirrored.Filled.Undo) {
                        model.unmark(listOf(m.id))
                        onClose()
                    }
                    OutlinedButton(
                        onClick = onClose, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(16.dp),
                    ) { Text(t("Оставить в корзине"), color = Color.White, fontSize = 16.sp) }
                } else {
                    BigButton(t("В корзину"), Modifier.fillMaxWidth().testTag("previewMark"), color = Danger, icon = Icons.Filled.Delete) {
                        model.mark(listOf(m.id))
                        onClose()
                    }
                }
            }
        }
    }
}

@Composable
fun Busy() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = P.clay) }
