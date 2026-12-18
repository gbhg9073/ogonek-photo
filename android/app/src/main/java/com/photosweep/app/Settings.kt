package com.photosweep.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(model: AppModel) {
    val buddy = model.buddy
    Page(model, "Настройки", trashBar = false) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Card(Modifier.clickable { model.open(Route.Guide) }.testTag("openGuide")) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.HelpOutline, null, tint = P.clay, modifier = Modifier.padding(end = 14.dp).size(26.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Как пользоваться", fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        Text("Короткая инструкция с картинками", fontSize = 13.sp, color = P.secondary)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = P.secondary.copy(alpha = 0.6f))
                }
            }

            Group("Оформление") {
                val names = mapOf(
                    ThemeMode.System to "Как в телефоне",
                    ThemeMode.Light to "Светлое",
                    ThemeMode.Dark to "Тёмное",
                )
                for ((i, mode) in ThemeMode.entries.withIndex()) {
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 56.dp), color = P.line)
                    Row(
                        Modifier.fillMaxWidth().clickable { model.changeTheme(mode) }.testTag("theme_${mode.name}")
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            model.theme == mode, { model.changeTheme(mode) },
                            colors = RadioButtonDefaults.colors(selectedColor = P.clay),
                        )
                        Text(names.getValue(mode), fontSize = 17.sp, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }

            Group("Огонёк") {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Ogonek(Modifier.size(44.dp).padding(end = 10.dp), mood = if (buddy.enabled) Mood.Happy else Mood.Sleepy)
                    Column(Modifier.weight(1f)) {
                        Text("Огонёк заглядывает в гости", fontSize = 17.sp)
                        Text(
                            "Иногда выглядывает из-за края экрана и говорит доброе слово. " +
                                "Нажмите на него, чтобы он отдохнул.",
                            fontSize = 13.sp, color = P.secondary,
                        )
                    }
                    Switch(buddy.enabled, { buddy.changeEnabled(it) }, Modifier.testTag("buddySwitch"), colors = switchColors())
                }
                if (buddy.enabled && buddy.sleepUntil > System.currentTimeMillis()) {
                    HorizontalDivider(color = P.line)
                    Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Отдыхает до ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(buddy.sleepUntil))}",
                            fontSize = 15.sp, color = P.secondary, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { buddy.wake() }) { Text("Разбудить", color = P.clay, fontSize = 15.sp) }
                    }
                }
            }

            Group("Удаление") {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Пробный режим", fontSize = 17.sp)
                        Text("За один раз удаляется не больше ${AppModel.TRIAL_LIMIT} файлов", fontSize = 13.sp, color = P.secondary)
                    }
                    Switch(model.trial, { model.changeTrial(it) }, colors = switchColors())
                }
                HorizontalDivider(color = P.line)
                Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Подсказка «как листать»", fontSize = 17.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { model.changeSwipeHint(true) }, enabled = !model.swipeHint) {
                        Text(if (model.swipeHint) "Покажется" else "Показать снова", fontSize = 15.sp,
                            color = if (model.swipeHint) P.secondary else P.clay)
                    }
                }
            }

            Text(
                "Фото не покидают телефон: всё проверяется прямо на нём. Без вашего подтверждения ничего не удаляется, " +
                    "а удалённое ещё 30 дней можно вернуть из корзины телефона.",
                fontSize = 13.sp, color = P.secondary,
            )
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Overline(title, Modifier.padding(start = 6.dp))
        Card { content() }
    }
}
