package com.photosweep.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Политика конфиденциальности внутри программы (правила RuStore: ссылка в карточке и в самой программе,
 * на русском). Текст лежит в res/raw/privacy_ru.txt и privacy_en.txt: строки «# …» — заголовки.
 * Имя разработчика, связь и дата берутся из signing/store.properties (developerName, developerContact, policyDate).
 * Тот же текст нужно опубликовать на странице privacyUrl — её адрес указывается в консоли RuStore.
 */

private fun policyText(context: android.content.Context): String {
    val res = if (I18n.lang == "ru") R.raw.privacy_ru else R.raw.privacy_en
    val ru = res == R.raw.privacy_ru
    val raw = context.resources.openRawResource(res).bufferedReader(Charsets.UTF_8).use { it.readText() }
    return raw
        .replace("{DEV}", BuildConfig.DEV_NAME.ifEmpty { if (ru) "автор программы «Огонёк»" else "the author of Ogonek" })
        .replace("{CONTACT}", BuildConfig.DEV_CONTACT.ifEmpty { if (ru) "через страницу программы в магазине" else "via the app's store page" })
        .replace("{DATE}", BuildConfig.POLICY_DATE.ifEmpty { "20.12.2026" })
}

@Composable
fun PrivacyScreen(model: AppModel) {
    val context = LocalContext.current
    val text = remember(I18n.lang) { policyText(context) }
    Page(model, t("Политика конфиденциальности"), trashBar = false) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 12.dp)
                .testTag("privacyText"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (block in text.split(Regex("\\r?\\n")).map { it.trim() }.filter { it.isNotEmpty() }) {
                if (block.startsWith("# ")) {
                    Text(block.removePrefix("# "), fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 19.sp,
                        modifier = Modifier.padding(top = 12.dp))
                } else {
                    Text(block, fontSize = 15.sp, lineHeight = 22.sp, color = P.text.copy(alpha = 0.88f))
                }
            }
            if (BuildConfig.PRIVACY_URL.isNotEmpty()) {
                TextButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.PRIVACY_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text(t("Открыть на сайте"), color = P.clay, fontSize = 16.sp) }
            }
        }
    }
}

/** Отдельное согласие на персональную рекламу (152-ФЗ, правила RuStore). Закрыть окно без ответа нельзя. */
@Composable
fun AdsConsentDialog(model: AppModel) {
    AlertDialog(
        onDismissRequest = {},
        icon = { Ogonek(Modifier.size(64.dp), mood = Mood.Happy) },
        title = { Text(t("Про рекламу"), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    t("Огонёк бесплатный. Реклама показывается только после удаления — никогда во время разбора фото."),
                    fontSize = 16.sp,
                )
                Text(
                    t("Разрешить Яндексу подбирать рекламу по вашим интересам? Ваши фото рекламе не передаются. Решение можно поменять в настройках."),
                    fontSize = 15.sp, color = P.secondary,
                )
                TextButton(onClick = { model.open(Route.Privacy) }, modifier = Modifier.testTag("consentPolicy")) {
                    Text(t("Политика конфиденциальности"), color = P.clay, fontSize = 14.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { model.changeAdsPersonal(true) }, modifier = Modifier.testTag("consentYes")) {
                Text(t("Разрешить"), color = P.clay, fontSize = 16.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = { model.changeAdsPersonal(false) }, modifier = Modifier.testTag("consentNo")) {
                Text(t("Не разрешать"), color = P.secondary, fontSize = 16.sp)
            }
        },
    )
}
