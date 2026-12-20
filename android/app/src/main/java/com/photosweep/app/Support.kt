package com.photosweep.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * «Огонёк Бизнес»: как поддержать Огонька. Всё бесплатно и без ограничений, поддержка — по желанию:
 * «Огонёк+» без рекламы (месяц, год или навсегда), угощения (чаевые, ничего не открывают),
 * ролик за искорку, рассказать друзьям, внешние донаты.
 * biz — тестовый режим (BuildConfig.PAY_TEST): покупки понарошку. rustore — настоящая оплата RuStore Pay SDK
 * (Billing.kt своего варианта); пока монетизация в консоли не подключена, платные разделы скрыты.
 * Предложение поддержать само появляется только после того, как оттаяло целое место, и не чаще раза в две недели.
 */

/** Коды товаров (productId) должны совпадать с консолью магазина. rank — что «старше», если куплено несколько. */
enum class Plan(val productId: String, val rank: Int, private val ru: String, val rub: String, val usd: String, private val noteRu: String) {
    Month("plus_month", 1, "На месяц", "99 ₽", "$1.99", "Можно отменить в любой момент"),
    Year("plus_year", 2, "На год", "490 ₽", "$9.99", "Как 41 ₽ в месяц — выгоднее всего"),
    Forever("plus_forever", 3, "Навсегда", "890 ₽", "$19.99", "Одна покупка, без подписки");

    val title: String get() = t(ru)
    val note: String get() = t(noteRu)
    /** Цена из магазина, а пока её нет — ориентир. */
    val price: String get() = Billing.price(productId) ?: if (I18n.lang == "ru") rub else usd
}

enum class Treat(val productId: String, private val ru: String, val emoji: String, val rub: String, val usd: String) {
    Log("treat_log", "Полено", "🪵", "99 ₽", "$0.99"),
    Armful("treat_armful", "Охапка", "🔥", "249 ₽", "$2.99"),
    Bonfire("treat_bonfire", "Костёр", "🏕️", "499 ₽", "$4.99");

    val title: String get() = t(ru)
    val price: String get() = Billing.price(productId) ?: if (I18n.lang == "ru") rub else usd
}

enum class PayResult { Ok, Cancelled, Failed }

object Support {
    /** Тестовый режим (biz): покупки понарошку, предложение можно увидеть и в первый день. */
    val TEST: Boolean get() = BuildConfig.PAY_TEST
    private const val DAY = 24 * 60 * 60 * 1000L

    private var prefs: SharedPreferences? = null
    var plan by mutableStateOf<Plan?>(null)
        private set
    var treats by mutableIntStateOf(0)
        private set
    var sparks by mutableIntStateOf(0)
        private set
    private var firstRun = 0L
    private var lastOffer = 0L
    /** До какого времени оплачена подписка (по данным магазина); 0 — не знаем или «навсегда». */
    var plusUntil = 0L
        private set

    val plus: Boolean get() = plan != null

    /** Показывать ли рекламу: только в бизнес-варианте и только без «Огонёк+». */
    val ads: Boolean get() = BuildConfig.BIZ && BuildConfig.AD_BANNER.isNotEmpty() && !plus

    /** Реклама вообще настроена (есть номер хотя бы одного блока) — тогда нужен вопрос о согласии. */
    val adsConfigured: Boolean get() = BuildConfig.BIZ && (BuildConfig.AD_BANNER.isNotEmpty() || BuildConfig.AD_REWARDED.isNotEmpty())

    /** Ролик за искорку: только если настроен блок rewarded. */
    val rewardedOn: Boolean get() = BuildConfig.BIZ && BuildConfig.AD_REWARDED.isNotEmpty()

    fun init(context: Context) {
        val p = context.getSharedPreferences("support", Context.MODE_PRIVATE)
        prefs = p
        plan = p.getString("plan", null)?.let { name -> Plan.entries.firstOrNull { it.name == name } }
        treats = p.getInt("treats", 0)
        sparks = p.getInt("sparks", 0)
        firstRun = p.getLong("firstRun", 0L).takeIf { it > 0 } ?: System.currentTimeMillis().also { p.edit().putLong("firstRun", it).apply() }
        lastOffer = p.getLong("lastOffer", 0L)
        plusUntil = p.getLong("plusUntil", 0L)
    }

    /** Состояние «Огонёк+» по данным магазина (Billing.refresh). */
    fun setPlan(p: Plan?, until: Long = 0L) {
        plan = p; plusUntil = until
        prefs?.edit()?.apply { if (p == null) remove("plan") else putString("plan", p.name) }?.putLong("plusUntil", until)?.apply()
    }

    fun buy(p: Plan) { plan = p; prefs?.edit()?.putString("plan", p.name)?.apply() }
    fun treat() { treats += 1; prefs?.edit()?.putInt("treats", treats)?.apply() }
    fun spark() { sparks += 1; prefs?.edit()?.putInt("sparks", sparks)?.apply() }

    /** Мягкое предложение после оттаявшего места: не в первый день, не чаще раза в две недели. */
    fun shouldOffer(): Boolean {
        if (!BuildConfig.BIZ || plus) return false
        val now = System.currentTimeMillis()
        return now - lastOffer > 14 * DAY && (TEST || now - firstRun > DAY)
    }

    fun offered() { lastOffer = System.currentTimeMillis(); prefs?.edit()?.putLong("lastOffer", lastOffer)?.apply() }

    fun reset() {
        plan = null; treats = 0; sparks = 0; lastOffer = 0L; plusUntil = 0L
        prefs?.edit()?.remove("plan")?.remove("plusUntil")?.remove("treats")?.remove("sparks")?.remove("lastOffer")?.apply()
    }
}

// MARK: Экран «Поддержать Огонька»

@Composable
fun SupportScreen(model: AppModel) {
    val activity = LocalContext.current as Activity
    var chosen by remember { mutableStateOf(Plan.Year) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var thanks by remember { mutableStateOf<String?>(null) }
    var link by remember { mutableStateOf<String?>(null) }
    var watching by remember { mutableStateOf(false) }

    // Покупка: в тестовом варианте — окно «Купить (тест)», в магазинном — окно оплаты RuStore.
    fun pay(what: String, productId: String, done: String, grant: () -> Unit) {
        if (Support.TEST) { confirm = what to { grant(); thanks = done }; return }
        Billing.buy(activity, productId) { result ->
            when (result) {
                PayResult.Ok -> { grant(); thanks = done }
                PayResult.Failed -> Toast.makeText(activity, t("Оплата не прошла. Деньги не списаны — попробуйте ещё раз позже."), Toast.LENGTH_LONG).show()
                PayResult.Cancelled -> {}
            }
        }
    }
    // Внешние донаты: до двух ссылок из store.properties (название сервиса и адрес); в тестовом варианте — образцы.
    val links = if (Support.TEST) listOf(
        Triple("Boosty", t("Поддержка по подписке или разово"), ""),
        Triple("CloudTips", t("Разовый перевод с карты"), ""),
    ) else listOfNotNull(
        BuildConfig.DONATE1_URL.takeIf { it.isNotEmpty() }?.let { Triple(BuildConfig.DONATE1_NAME, t("Поддержать разово или регулярно"), it) },
        BuildConfig.DONATE2_URL.takeIf { it.isNotEmpty() }?.let { Triple(BuildConfig.DONATE2_NAME, t("Поддержать разово или регулярно"), it) },
    )

    Page(model, t("Поддержать Огонька"), trashBar = false) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            if (Support.TEST) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(P.sage.copy(alpha = 0.16f)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Science, null, tint = P.sage, modifier = Modifier.padding(end = 10.dp).size(22.dp))
                    Text(t("Тестовая версия: покупки не списывают деньги, реклама — пробная от Яндекса."), fontSize = 13.sp)
                }
            }

            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Ogonek(Modifier.size(110.dp), mood = if (Support.plus || Support.treats > 0) Mood.Cheer else Mood.Happy, glow = 0.7f)
                Text(t("Огонёк бесплатный — и таким останется"), fontFamily = Display, fontWeight = FontWeight.Medium,
                    fontSize = 22.sp, textAlign = TextAlign.Center)
                Text(
                    t("Все функции открыты всем, без ограничений. Если Огонёк вам помог, его можно поддержать — как вам удобно."),
                    color = P.secondary, textAlign = TextAlign.Center, fontSize = 15.sp,
                )
            }

            // «Огонёк+»
            val plan = Support.plan
            if (plan != null) {
                Card(Modifier.testTag("plusActive")) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Favorite, null, tint = Coral, modifier = Modifier.padding(end = 12.dp).size(28.dp))
                        Column {
                            Text(t("Огонёк+ · {0}", plan.title.lowercase(I18n.locale)), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Text(t("Рекламы нет. Спасибо, что греете Огонька!"), fontSize = 14.sp, color = P.secondary)
                        }
                    }
                }
            } else if (Billing.ready) {
                SupportGroup(t("Огонёк+ — без рекламы")) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (line in listOf(t("Никакой рекламы"), t("Вы помогаете делать новые функции"))) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("✦", color = Coral, modifier = Modifier.padding(end = 10.dp))
                                Text(line, fontSize = 15.sp)
                            }
                        }
                        Spacer(Modifier.size(2.dp))
                        for (p in Plan.entries) PlanRow(p, p == chosen) { chosen = p }
                        BigButton(t("Оформить {0} за {1}", chosen.title.lowercase(I18n.locale), chosen.price), Modifier.fillMaxWidth().testTag("buyPlus")) {
                            val p = chosen
                            pay(t("«Огонёк+» {0} за {1}", p.title.lowercase(I18n.locale), p.price), p.productId,
                                t("Спасибо! Реклама выключена, а Огонёк сияет для вас.")) { Support.buy(p) }
                        }
                        // Условия до оплаты (правила RuStore): цена, период, первое списание, автопродление, как отменить.
                        Text(
                            when (chosen) {
                                Plan.Month -> t("{0} спишется сразу и дальше будет списываться раз в месяц, пока вы не отмените подписку.", chosen.price)
                                Plan.Year -> t("{0} спишется сразу и дальше будет списываться раз в год, пока вы не отмените подписку.", chosen.price)
                                Plan.Forever -> t("{0} — одна покупка: без подписки и повторных списаний.", chosen.price)
                            } + if (chosen != Plan.Forever) " " + t("Отменить можно в любой момент в приложении RuStore: «Моё» → «Подписки». Без рекламы останется до конца оплаченного срока.") else "",
                            fontSize = 13.sp, color = P.secondary, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().testTag("planTerms"),
                        )
                        TextButton(onClick = { model.open(Route.Privacy) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text(t("Политика конфиденциальности"), color = P.clay, fontSize = 14.sp)
                        }
                    }
                }
            }

            // Угощения
            if (Billing.ready) SupportGroup(t("Угостить Огонька")) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(t("Просто спасибо: ничего не открывает, но Огонёк очень радуется."), fontSize = 14.sp, color = P.secondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (tr in Treat.entries) {
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).border(1.5.dp, Coral.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                    .clickable {
                                        pay(t("Угощение «{0}» за {1}", tr.title, tr.price), tr.productId,
                                            t("Ням! Огонёк разгорелся ярче. Спасибо за угощение!")) { Support.treat() }
                                    }
                                    .testTag("treat_${tr.name}").padding(vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(tr.emoji, fontSize = 26.sp)
                                Text(tr.title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text(tr.price, fontSize = 13.sp, color = P.secondary)
                            }
                        }
                    }
                    if (Support.treats > 0) Text(t("Вы угостили Огонька: {0}", Support.treats), fontSize = 13.sp, color = P.clay)
                }
            }

            // Без денег
            SupportGroup(t("Без денег")) {
                if (Support.rewardedOn) SupportRow(
                    Icons.Filled.PlayCircle, t("Посмотреть ролик"),
                    if (watching) t("Загружаю ролик…")
                    else if (Support.sparks > 0) t("Огонёк получит искорку ✦ · от вас уже {0}", Support.sparks)
                    else t("Огонёк получит искорку ✦"),
                    "watchAd",
                ) {
                    if (watching) return@SupportRow
                    watching = true
                    Ads.rewarded(
                        activity,
                        onReward = { watching = false; Support.spark(); thanks = t("Спасибо! Огонёк поймал искорку ✦") },
                        onFail = {
                            watching = false
                            Toast.makeText(activity, t("Ролик сейчас не загрузился. Проверьте интернет."), Toast.LENGTH_SHORT).show()
                        },
                    )
                }
                if (Support.rewardedOn) HorizontalDivider(Modifier.padding(start = 56.dp), color = P.line)
                SupportRow(Icons.Filled.Share, t("Рассказать друзьям"), t("Лучшая помощь — если Огонёк выручит кого-то ещё"), "share") {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, t("Огонёк помогает разобрать галерею и освободить место — бесплатно, фото не покидают телефон."))
                    activity.startActivity(Intent.createChooser(send, null))
                }
            }

            // Внешние донаты: только в сборке для RuStore (Google Play и App Store такие ссылки запрещают)
            if (links.isNotEmpty()) SupportGroup(t("Другие способы")) {
                links.forEachIndexed { i, (name, note, url) ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = P.line)
                    SupportRow(null, name, note, "donate$i") {
                        if (Support.TEST) link = name
                        else runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                    }
                }
            }

            if (!Support.TEST && Billing.ready) {
                TextButton(
                    onClick = {
                        Billing.refresh()
                        Toast.makeText(activity, t("Проверяю покупки в RuStore…"), Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally).testTag("restore"),
                ) { Text(t("Восстановить покупки"), color = P.secondary, fontSize = 14.sp) }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Overline(t("Кто делает Огонька"), Modifier.padding(start = 6.dp))
                Text(
                    t("Огонька делает один человек — без инвесторов и без сбора данных. Деньги идут на новые функции, переводы и на то, чтобы Огонёк оставался бесплатным для всех."),
                    fontSize = 14.sp, color = P.secondary, modifier = Modifier.padding(horizontal = 6.dp),
                )
            }

            if (Support.TEST) {
                TextButton(onClick = { Support.reset() }, modifier = Modifier.align(Alignment.CenterHorizontally).testTag("resetSupport")) {
                    Text(t("Сбросить тестовые покупки"), color = P.secondary, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.size(8.dp))
        }
    }

    confirm?.let { (what, action) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(t("Тестовая покупка")) },
            text = { Text(t("{0}. Это проба: деньги не спишутся. В версии для магазина здесь откроется окно оплаты RuStore или Google Play.", what)) },
            confirmButton = {
                TextButton(onClick = { confirm = null; action() }, modifier = Modifier.testTag("confirmBuy")) { Text(t("Купить (тест)"), color = P.clay) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(t("Отмена"), color = P.secondary) } },
        )
    }
    thanks?.let { text ->
        AlertDialog(
            onDismissRequest = { thanks = null },
            icon = { Ogonek(Modifier.size(72.dp), mood = Mood.Cheer, glow = 0.9f) },
            text = { Text(text, textAlign = TextAlign.Center, fontSize = 17.sp, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { thanks = null }, modifier = Modifier.testTag("thanksOk")) { Text(t("Пожалуйста!"), color = P.clay) } },
        )
    }
    link?.let { name ->
        AlertDialog(
            onDismissRequest = { link = null },
            title = { Text(name) },
            text = { Text(t("Здесь будет ссылка на страницу {0}. В версии для Google Play и App Store внешних ссылок на оплату не будет: там правила разрешают только покупки через магазин.", name)) },
            confirmButton = { TextButton(onClick = { link = null }) { Text(t("Понятно"), color = P.clay) } },
        )
    }
}

@Composable
private fun SupportGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Overline(title, Modifier.padding(start = 6.dp))
        Card { content() }
    }
}

@Composable
private fun PlanRow(plan: Plan, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) P.clay else P.line), RoundedCornerShape(14.dp))
            .background(if (selected) P.clay.copy(alpha = 0.07f) else Color.Transparent)
            .clickable(onClick = onClick).testTag("plan_${plan.name}").padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(plan.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (plan == Plan.Year) {
                    Spacer(Modifier.width(8.dp))
                    Text(t("выгодно"), fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Coral).padding(horizontal = 8.dp, vertical = 2.dp))
                }
            }
            Text(plan.note, fontSize = 13.sp, color = P.secondary)
        }
        Text(plan.price, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SupportRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).testTag(tag).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = P.clay, modifier = Modifier.padding(end = 14.dp).size(26.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp)
            Text(subtitle, fontSize = 13.sp, color = P.secondary)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = P.secondary.copy(alpha = 0.6f))
    }
}

/** Карточка-приглашение в настройках бизнес-варианта. */
@Composable
fun SupportEntry(model: AppModel) {
    Card(Modifier.clickable { model.open(Route.Support) }.testTag("openSupport")) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Favorite, null, tint = Coral, modifier = Modifier.padding(end = 14.dp).size(26.dp))
            Column(Modifier.weight(1f)) {
                Text(t("Поддержать Огонька"), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Text(
                    Support.plan?.let { t("Огонёк+ · {0}", it.title.lowercase(I18n.locale)) }
                        ?: if (Billing.ready) t("Без рекламы, угощения, ролик за искорку") else if (Support.rewardedOn) t("Ролик за искорку, рассказать друзьям") else t("Рассказать друзьям"),
                    fontSize = 13.sp, color = P.secondary,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = P.secondary.copy(alpha = 0.6f))
        }
    }
}

/** Реклама и мягкое приглашение на итоге удаления (только бизнес-вариант). */
@Composable
fun DeletedExtras(model: AppModel, placeThawed: Boolean, onClose: () -> Unit) {
    if (!BuildConfig.BIZ) return
    // Решаем один раз, когда итог открылся, и сразу запоминаем показ.
    val offer = remember { placeThawed && Support.shouldOffer() }
    var hidden by remember { mutableStateOf(false) }
    if (offer && !hidden) {
        androidx.compose.runtime.LaunchedEffect(Unit) { Support.offered() }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Coral.copy(alpha = 0.10f)).padding(16.dp).testTag("supportOffer"),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(t("Целое место оттаяло! Огонёк делает это бесплатно. Если он вам помогает — его можно поддержать."),
                textAlign = TextAlign.Center, fontSize = 15.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { onClose(); model.open(Route.Support) }) { Text(t("Поддержать"), color = P.clay) }
                TextButton(onClick = { hidden = true }) { Text(t("Не сейчас"), color = P.secondary) }
            }
        }
    }
    if (Support.ads) {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Подпись «убрать» — только когда баннер действительно показан (без интернета его нет).
            var shown by remember { mutableStateOf(false) }
            Ads.Banner(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))) { shown = true }
            if (shown) TextButton(onClick = { onClose(); model.open(Route.Support) }, modifier = Modifier.testTag("removeAds")) {
                Text(t("Реклама помогает Огоньку оставаться бесплатным · убрать"), color = P.secondary, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
        }
    }
}
