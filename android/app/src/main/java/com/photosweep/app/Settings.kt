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
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Shield
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(model: AppModel) {
    val buddy = model.buddy
    Page(model, t("Настройки"), trashBar = false) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            if (BuildConfig.BIZ) SupportEntry(model)
            Card(Modifier.clickable { model.open(Route.Guide) }.testTag("openGuide")) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.HelpOutline, null, tint = P.clay, modifier = Modifier.padding(end = 14.dp).size(26.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t("Как пользоваться"), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        Text(t("Короткая инструкция с картинками"), fontSize = 13.sp, color = P.secondary)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = P.secondary.copy(alpha = 0.6f))
                }
            }

            var langOpen by remember { mutableStateOf(false) }
            Group(t("Язык")) {
                Row(
                    Modifier.fillMaxWidth().clickable { langOpen = true }.testTag("language").padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Language, null, tint = P.clay, modifier = Modifier.padding(end = 14.dp).size(24.dp))
                    Text(I18n.language.name, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = P.secondary.copy(alpha = 0.6f))
                }
            }
            if (langOpen) LanguageDialog(model) { langOpen = false }

            Group(t("Оформление")) {
                val names = mapOf(
                    ThemeMode.System to t("Как в телефоне"),
                    ThemeMode.Light to t("Светлое"),
                    ThemeMode.Dark to t("Тёмное"),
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

            Group(t("Размер текста")) {
                val sizes = listOf(1f to t("Как в телефоне"), 1.15f to t("Крупный"), 1.3f to t("Очень крупный"))
                for ((i, pair) in sizes.withIndex()) {
                    val (value, name) = pair
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 56.dp), color = P.line)
                    Row(
                        Modifier.fillMaxWidth().clickable { model.changeTextScale(value) }.testTag("text_$i")
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            model.textScale == value, { model.changeTextScale(value) },
                            colors = RadioButtonDefaults.colors(selectedColor = P.clay),
                        )
                        Text(name, fontSize = (17 * value).sp, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }

            Group(t("Огонёк")) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Ogonek(Modifier.size(44.dp).padding(end = 10.dp), mood = if (buddy.enabled) Mood.Happy else Mood.Sleepy)
                    Column(Modifier.weight(1f)) {
                        Text(t("Огонёк заглядывает в гости"), fontSize = 17.sp)
                        Text(
                            t("Иногда выглядывает из-за края экрана и говорит доброе слово. Нажмите на него, чтобы он отдохнул."),
                            fontSize = 13.sp, color = P.secondary,
                        )
                    }
                    Switch(buddy.enabled, { buddy.changeEnabled(it) }, Modifier.testTag("buddySwitch"), colors = switchColors())
                }
                if (buddy.enabled && buddy.sleepUntil > System.currentTimeMillis()) {
                    HorizontalDivider(color = P.line)
                    Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            t("Отдыхает до {0}", DateFormat.getTimeInstance(DateFormat.SHORT, I18n.locale).format(Date(buddy.sleepUntil))),
                            fontSize = 15.sp, color = P.secondary, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { buddy.wake() }) { Text(t("Разбудить"), color = P.clay, fontSize = 15.sp) }
                    }
                }
            }

            Group(t("Удаление")) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t("Пробный режим"), fontSize = 17.sp)
                        Text(t("За один раз удаляется не больше {0} файлов", AppModel.TRIAL_LIMIT), fontSize = 13.sp, color = P.secondary)
                    }
                    Switch(model.trial, { model.changeTrial(it) }, colors = switchColors())
                }
                HorizontalDivider(color = P.line)
                Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Подсказка «как листать»"), fontSize = 17.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { model.changeSwipeHint(true) }, enabled = !model.swipeHint) {
                        Text(if (model.swipeHint) t("Покажется") else t("Показать снова"), fontSize = 15.sp,
                            color = if (model.swipeHint) P.secondary else P.clay)
                    }
                }
            }

            if (Support.adsConfigured) Group(t("Реклама")) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t("Персональная реклама"), fontSize = 17.sp)
                        Text(t("Яндекс подбирает рекламу по интересам. Если выключить, реклама останется, но обычная."),
                            fontSize = 13.sp, color = P.secondary)
                    }
                    Switch(model.adsPersonal == true, { model.changeAdsPersonal(it) }, Modifier.testTag("adsPersonal"), colors = switchColors())
                }
            }

            Card(Modifier.clickable { model.open(Route.Privacy) }.testTag("openPrivacy")) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Shield, null, tint = P.clay, modifier = Modifier.padding(end = 14.dp).size(26.dp))
                    Text(t("Политика конфиденциальности"), fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = P.secondary.copy(alpha = 0.6f))
                }
            }

            Text(
                t("Версия {0}", BuildConfig.VERSION_NAME) + (if (BuildConfig.DEV_CONTACT.isNotEmpty()) " · " + BuildConfig.DEV_CONTACT else ""),
                fontSize = 13.sp, color = P.secondary,
            )

            Text(
                t("Фото не покидают телефон: всё проверяется прямо на нём. Без вашего подтверждения ничего не удаляется, а удалённое ещё 30 дней можно вернуть из корзины телефона."),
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
