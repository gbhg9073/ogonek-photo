package com.photosweep.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Первый экран: выбор языка. Язык телефона уже отмечен, достаточно нажать «Продолжить». */
@Composable
fun LanguageScreen(model: AppModel) {
    Column(
        Modifier.fillMaxSize().background(P.paper).windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Ogonek(Modifier.padding(top = 12.dp).size(110.dp), mood = Mood.Happy)
        Text(
            t("Выберите язык"), fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 22.sp,
            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp),
        )
        Text(
            t("Его можно поменять потом в настройках."), fontSize = 15.sp, color = P.secondary,
            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
        )
        Card(Modifier.weight(1f).padding(horizontal = 20.dp, vertical = 8.dp)) {
            LanguageList(I18n.lang) { I18n.use(it) }
        }
        BigButton(
            t("Продолжить"),
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp).testTag("langDone"),
        ) { model.changeLanguage(I18n.lang) }
    }
}

@Composable
fun LanguageList(current: String, onPick: (String) -> Unit) {
    LazyColumn {
        items(I18n.languages, key = { it.code }) { lang ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onPick(lang.code) }.testTag("lang_${lang.code}")
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    lang.name, fontSize = 18.sp, modifier = Modifier.weight(1f),
                    fontWeight = if (lang.code == current) FontWeight.SemiBold else FontWeight.Normal,
                )
                if (lang.code == current) Icon(Icons.Filled.Check, null, tint = P.clay)
            }
            HorizontalDivider(Modifier.padding(start = 16.dp), color = P.line)
        }
    }
}

/** Выбор языка из настроек. */
@Composable
fun LanguageDialog(model: AppModel, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("langClose")) { Text(t("Готово"), color = P.clay) } },
        title = { Text(t("Язык"), fontFamily = Display) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).clip(RoundedCornerShape(12.dp))) {
                LanguageList(I18n.lang) { model.changeLanguage(it) }
            }
        },
    )
}
