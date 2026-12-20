package com.photosweep.app

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider

/** Настройки запуска для проверок: --ez reset true, --es screen similar, --ef warm 0.6 */
object Launch {
    var screen: String? = null
    /** Отметить все файлы, чьё имя начинается так (только для проверок). */
    var mark: String? = null
    var warm = 0f
    /** Позвать Огонька сразу и держать на экране (только для проверок). */
    var buddy = false
}

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()

    private fun dark() = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES

    // Возврат из приложения банка после оплаты (только версия для RuStore; в остальных ничего не делает).
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Billing.handleIntent(intent, dark())
    }

    override fun onResume() {
        super.onResume()
        Billing.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Support.init(this)
        // Рекламный SDK запускается, только если настроен хотя бы один блок.
        if (BuildConfig.BIZ && (BuildConfig.AD_BANNER.isNotEmpty() || BuildConfig.AD_REWARDED.isNotEmpty())) Ads.init(this, model.adsPersonal == true)
        Billing.init(this)
        if (savedInstanceState == null) Billing.handleIntent(intent, dark())
        // Настройки запуска для проверок работают только в отладочной сборке:
        // чужая программа не сможет сбросить отметки, открыв «Огонёк» с параметром.
        val debug = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (savedInstanceState == null && debug) {
            if (intent.getBooleanExtra("reset", false)) model.resetAll()
            if (intent.getBooleanExtra("skipGuide", true)) model.finishGuide()
            // Проверки идут на русском, если не задан другой язык: --es lang en
            val lang = intent.getStringExtra("lang")
            if (lang != null) model.changeLanguage(lang)
            else if (!model.langChosen && intent.getBooleanExtra("skipGuide", true)) model.changeLanguage("ru")
            Launch.screen = intent.getStringExtra("screen")
            Launch.mark = intent.getStringExtra("mark")
            Launch.warm = intent.getFloatExtra("warm", 0f)
            Launch.buddy = intent.getBooleanExtra("buddy", false)
            // --ei deletedDemo 12: показать итог удаления (12 файлов, 1,3 ГБ) — для снимков рекламы и приглашения
            intent.getIntExtra("deletedDemo", 0).takeIf { it > 0 }?.let { model.deleted = Deletion(it, 1_300_000_000L) }
            // --ei seasonDemo 17 --ei stars 6: будто сезон сменился (17 ГБ в прошлом) и на небе уже шесть звёзд
            val demo = intent.getIntExtra("seasonDemo", -1)
            if (demo >= 0) model.demoSeason(demo, intent.getIntExtra("stars", 0))
            if (Launch.buddy) { model.buddy.testHold = 60_000; model.buddy.changeEnabled(true) }
            // --ez quiet true: выключить компаньона (снимки для витрины без его фраз)
            if (intent.getBooleanExtra("quiet", false)) model.buddy.changeEnabled(false)
        }
        model.keepAwake = { on ->
            if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        setContent {
            OgonekTheme(model.theme) {
                // Арабский пишется справа налево: экраны зеркалятся, свайпы остаются как были.
                val dir = if (I18n.language.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                // «Размер текста» в настройках: увеличивает шрифт поверх системного, но не больше чем вдвое.
                val base = LocalDensity.current
                val font = (base.fontScale * model.textScale).coerceAtMost(2f)
                CompositionLocalProvider(LocalLayoutDirection provides dir, LocalDensity provides Density(base.density, font)) { Root(model) }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        model.saveNow()
        model.scanner.saveNow()
    }
}

// MARK: Доступ к фото

val readPermissions: Array<String>
    get() = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

fun currentAccess(activity: Activity): Access {
    fun has(p: String) = ContextCompat.checkSelfPermission(activity, p) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= 33 && has(Manifest.permission.READ_MEDIA_IMAGES) && has(Manifest.permission.READ_MEDIA_VIDEO) -> Access.Full
        Build.VERSION.SDK_INT < 33 && has(Manifest.permission.READ_EXTERNAL_STORAGE) -> Access.Full
        Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.Partial
        Build.VERSION.SDK_INT >= 33 && has(Manifest.permission.READ_MEDIA_IMAGES) -> Access.Partial
        else -> Access.None
    }
}

/** Системное окно Android: удалить, вернуть из корзины и т. п. Возвращает true, если человек согласился. */
@Composable
fun rememberSystemRequest(): suspend (PendingIntent) -> Boolean {
    val waiting = remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        waiting.value?.complete(it.resultCode == Activity.RESULT_OK)
    }
    return remember {
        val ask: suspend (PendingIntent) -> Boolean = { intent ->
            val done = CompletableDeferred<Boolean>()
            waiting.value = done
            launcher.launch(IntentSenderRequest.Builder(intent.intentSender).build())
            done.await()
        }
        ask
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Root(model: AppModel) {
    val activity = LocalContext.current as Activity
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        model.access = currentAccess(activity)
        model.refreshAfterResume()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { model.buddy.foreground = false }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.buddy.foreground = true }
    Box(Modifier.fillMaxSize().background(P.paper).semantics { testTagsAsResourceId = true }) {
        when {
            !model.langChosen -> LanguageScreen(model)
            !model.guided -> GuideScreen { model.finishGuide() }
            model.access == Access.None -> AccessScreen(model)
            else -> Navigation(model)
        }
        // Огонёк гуляет поверх экранов, но не поверх крупного просмотра и итога удаления.
        if (model.guided && model.access != Access.None && model.preview == null && model.deleted == null &&
            model.stack.lastOrNull() != Route.Guide) {
            val top = model.stack.lastOrNull()
            val swiping = top is Route.OneMonth || top == Route.AllPhotos || (top == Route.Screenshots && !model.shotsGrid)
            BuddyLayer(model, onSwipeScreen = swiping)
        }
        model.deleted?.let { DeletedDialog(model, it) { model.deleted = null } }
        // Согласие на персональную рекламу спрашиваем один раз и только там, где реклама вообще есть.
        if (Support.adsConfigured && model.adsPersonal == null && model.guided && model.access != Access.None &&
            model.deleted == null && model.seasonFinale == null && model.stack.lastOrNull() != Route.Privacy) AdsConsentDialog(model)
        // Праздник нового сезона — когда человек уже в программе, а не на экране языка или доступа.
        val finale = model.seasonFinale
        if (finale != null && model.guided && model.access != Access.None && model.deleted == null) {
            SeasonFinale(model, finale) {
                model.seasonFinale = null
                model.buddy.later(Moment.NewSeason, 1_200)
            }
        }
        model.preview?.let { PreviewDialog(model, it) { model.preview = null } }
    }
}

@Composable
fun AccessScreen(model: AppModel) {
    val activity = LocalContext.current as Activity
    val prefs = remember { activity.getSharedPreferences("settings", Activity.MODE_PRIVATE) }
    var asked by remember { mutableStateOf(prefs.getBoolean("asked", false)) }
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        prefs.edit().putBoolean("asked", true).apply()
        asked = true
        model.access = currentAccess(activity)
        scope.launch { model.reload() }
    }
    // Если Android больше не показывает окно запроса, остаются только настройки.
    val blocked = asked && readPermissions.none { activity.shouldShowRequestPermissionRationale(it) }
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        Ogonek(Modifier.size(190.dp))
        Text(t("Привет! Я Огонёк"), fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, textAlign = TextAlign.Center)
        Text(t("Наведём порядок и станет теплее"), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, textAlign = TextAlign.Center)
        Text(
            t("Выберите доступ ко всем фото и видео. Все снимки обрабатываются на телефоне и никуда не отправляются. Без вашего подтверждения ничего не удаляется."),
            color = P.secondary, textAlign = TextAlign.Center,
        )
        if (!blocked) {
            BigButton(t("Разрешить доступ"), Modifier.testTag("allow")) { launcher.launch(readPermissions) }
        } else {
            BigButton(t("Открыть настройки")) {
                activity.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)),
                )
            }
            Text(t("Разрешения → «Фото и видео» → доступ ко всем фото и видео"), color = P.secondary, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }
}

// MARK: Навигация

@Composable
fun Navigation(model: AppModel) {
    val top = model.stack.lastOrNull()
    BackHandler(enabled = top != null || model.preview != null || model.deleted != null) { model.back() }
    LaunchedEffect(Unit) { model.reload() }
    LaunchedEffect(model.items.size, model.loadedOnce) {
        if (!model.loadedOnce) return@LaunchedEffect
        model.scanner.refresh(model.items)
        Launch.mark?.let { prefix -> model.mark(model.items.filter { it.name.startsWith(prefix) }.map { it.id }) }
        Launch.mark = null
        if (Launch.buddy) { Launch.buddy = false; model.buddy.moment(Moment.Idle, force = true) }
        // Для проверок: запуск сразу на нужном экране.
        val name = Launch.screen ?: return@LaunchedEffect
        Launch.screen = null
        val route = when (name) {
            "videos" -> Route.Videos
            "similar" -> Route.Similar
            "copies" -> Route.Copies
            "screenshots" -> Route.Screenshots
            "months" -> Route.Months
            "trash" -> Route.Trash
            "phonetrash" -> Route.PhoneTrash
            "all" -> Route.AllPhotos
            "settings" -> Route.Settings
            "support" -> Route.Support
            "guide" -> Route.Guide
            else -> null
        } ?: return@LaunchedEffect
        model.open(route)
        if (route == Route.Similar || route == Route.Copies) model.startScan()
    }
    when (top) {
        null -> HomeScreen(model)
        Route.Videos -> VideosScreen(model)
        Route.Similar -> GroupsScreen(model, copies = false)
        Route.Copies -> GroupsScreen(model, copies = true)
        Route.Screenshots -> ScreenshotsScreen(model)
        Route.Months -> MonthsScreen(model)
        Route.Trash -> TrashScreen(model)
        Route.PhoneTrash -> PhoneTrashScreen(model)
        Route.AllPhotos -> AllPhotosScreen(model)
        Route.Settings -> SettingsScreen(model)
        Route.Support -> SupportScreen(model)
        Route.Guide -> GuideScreen { model.back() }
        Route.Privacy -> PrivacyScreen(model)
        is Route.OneMonth -> {
            val month = model.months.firstOrNull { it.id == top.id }
            if (month != null) SwipeScreen(model, month)
            else Page(model, t("Месяц"), trashBar = false) {
                OgonekNote(t("Месяц разобран"), text = t("Здесь больше ничего нет."), mood = Mood.Cheer)
            }
        }
    }
}

// MARK: Общие части экранов

/** Экран с заголовком, кнопкой «назад» и корзиной внизу. */
@Composable
fun Page(
    model: AppModel,
    title: String,
    trashBar: Boolean = true,
    actions: @Composable () -> Unit = {},
    bottom: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(P.paper)) {
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(start = 4.dp, end = 12.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { model.back() }, modifier = Modifier.testTag("back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Назад"), tint = P.clay)
            }
            // Длинный заголовок (немецкий, турецкий…) сначала уменьшается до 15 sp, и лишь потом обрезается.
            var size by remember(title) { mutableFloatStateOf(21f) }
            Text(
                title, fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = size.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                onTextLayout = { if (it.hasVisualOverflow && size > 15f) size -= 1.5f },
            )
            actions()
        }
        // Пустые экраны рисуются поверх списка, а не под ним.
        Box(Modifier.weight(1f).fillMaxWidth(), content = content)
        if (bottom != null) bottom()
        else if (trashBar) TrashBar(model)
        else Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
    }
}

@Composable
fun TrashBar(model: AppModel) {
    if (model.marked.isEmpty()) {
        Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
        return
    }
    BottomPanel {
        BigButton(
            t("В корзине {0}{1}", files(model.marked.size), sizeSuffix(model.markedBytes)),
            Modifier.fillMaxWidth().testTag("trashBar"), icon = Icons.Filled.Delete,
        ) { model.open(Route.Trash) }
    }
}

@Composable
fun BottomPanel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(0f to P.paper.copy(alpha = 0f), 0.3f to P.paper))
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
fun BigButton(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = P.clay,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.height(54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp))
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(P.card), content = content)
}

// MARK: Главный экран

@Composable
fun HomeScreen(model: AppModel) {
    val scanner = model.scanner
    val activity = LocalContext.current as Activity
    val askAgain = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        model.access = currentAccess(activity)
        model.refreshAfterResume()
    }
    LaunchedEffect(model.loadedOnce) { if (model.loadedOnce) model.loadPhoneTrash() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Box {
                WorldHero(model)
                IconButton(
                    onClick = { model.open(Route.Settings) },
                    modifier = Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.statusBars)
                        .padding(8.dp).background(P.paper.copy(alpha = 0.75f), CircleShape).testTag("settings"),
                ) { Icon(Icons.Filled.Settings, t("Настройки"), tint = P.text) }
                if (BuildConfig.BIZ) IconButton(
                    onClick = { model.open(Route.Support) },
                    modifier = Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.statusBars)
                        .padding(top = 8.dp, end = 60.dp).background(P.paper.copy(alpha = 0.75f), CircleShape).testTag("support"),
                ) { Icon(Icons.Filled.Favorite, t("Поддержать Огонька"), tint = Coral) }
            }
            Column(Modifier.padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                if (model.access == Access.Partial) {
                    // Android снова покажет окно доступа: там можно выбрать «Разрешить все».
                    Card(Modifier.clickable { askAgain.launch(readPermissions) }.testTag("partial")) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Warning, null, tint = P.clay, modifier = Modifier.padding(end = 12.dp))
                            Text(
                                t("Открыта только часть фото. Нажмите сюда и выберите доступ ко всем фото и видео. Если окно не появится: Настройки → Приложения → Огонёк → Разрешения → «Фото и видео»."),
                                fontSize = 15.sp,
                            )
                        }
                    }
                }
                Section(t("Разобрать по одному")) {
                    MenuRow(
                        t("Все фото подряд"), t("← в корзину · оставить →"), Icons.Filled.PhotoLibrary, P.clay,
                        model.items.count { model.isNew(it) }.takeIf { model.loadedOnce }, "all",
                    ) { model.open(Route.AllPhotos) }
                    Line()
                    MenuRow(t("По месяцам"), t("Сначала выбрать месяц"), Icons.Filled.CalendarMonth, P.sky, null, "months") {
                        model.open(Route.Months)
                    }
                    if (model.phoneTrash.isNotEmpty()) {
                        Line()
                        MenuRow(
                            t("Корзина телефона"), t("Вернуть или удалить навсегда"), Icons.Filled.DeleteSweep, P.secondary,
                            model.phoneTrash.size, "phonetrash",
                        ) { model.open(Route.PhoneTrash) }
                    }
                }
                Section(t("Освободить место")) {
                    MenuRow(t("Тяжёлые видео"), t("Самые большие сверху"), Icons.Filled.Videocam, P.plum, model.videos.size, "videos") {
                        model.open(Route.Videos)
                    }
                    Line()
                    MenuRow(
                        t("Похожие кадры"), t("Оставить лучший из серии"), Icons.Filled.FilterNone, P.clay,
                        if (scanner.ready && scanner.done > 0) scanner.similar.size else null, "similar",
                    ) { model.open(Route.Similar) }
                    Line()
                    MenuRow(
                        t("Копии"), t("Одинаковые снимки"), Icons.Filled.ContentCopy, P.sky,
                        if (scanner.ready && scanner.done > 0) scanner.copies.size else null, "copies",
                    ) { model.open(Route.Copies) }
                    Line()
                    MenuRow(t("Скриншоты"), t("Смотреть крупно по одному"), Icons.Filled.PhoneAndroid, P.sage, model.screenshots.size, "screenshots") {
                        model.open(Route.Screenshots)
                    }
                }
            }
        }
        TrashBar(model)
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Overline(title, Modifier.padding(start = 6.dp))
        Card(content = content)
    }
}

@Composable
private fun Line() = HorizontalDivider(Modifier.padding(start = 68.dp), color = P.line)

@Composable
private fun MenuRow(
    title: String, hint: String, icon: ImageVector, color: Color, count: Int?, tag: String, onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).testTag("row_$tag").padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).background(color.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Text(hint, fontSize = 13.sp, color = P.secondary)
        }
        if (count != null) Text(number(count.toLong()), color = P.secondary)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = P.secondary.copy(alpha = 0.6f))
    }
}

/** Мир Огонька: чем больше места освобождено, тем теплее пейзаж. Касание объясняет, что это. */
@Composable
fun WorldHero(model: AppModel) {
    val journey = Journey(if (Launch.warm > 0) (Launch.warm * Place.STEP).toLong() else model.seasonFreed)
    var explain by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(290.dp), contentAlignment = Alignment.BottomCenter) {
            Scenery(
                journey.place, journey.warmth.toFloat(), season = model.season.kind,
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(0.72f to Color.Black, 1f to Color.Transparent),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            )
            // Небо сезонов: звёзды прошлых сезонов над пейзажем.
            SeasonSky(model.seasons.stars, Modifier.fillMaxWidth().height(150.dp).align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars))
            // Пока Огонёк гуляет по краям экрана, в картинке его нет: он один, а не два.
            val away by animateFloatAsState(if (model.buddy.visit != null) 0f else 1f, tween(400), label = "away")
            PlayfulOgonek(
                model, glow = 0.45f + 0.4f * journey.warmth.toFloat(),
                modifier = Modifier.size(130.dp).graphicsLayer { alpha = away; scaleX = 0.6f + 0.4f * away; scaleY = 0.6f + 0.4f * away },
                enabled = away > 0.5f,
            )
        }
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (journey.finished) t("Весь мир Огонька согрет!")
                else t("Огонёк отогревает свой мир: место {0} из {1}", journey.index + 1, Place.COUNT),
                color = P.secondary, fontSize = 14.sp, textAlign = TextAlign.Center,
            )
            Text(
                if (journey.finished) journey.place.thawed else journey.place.name,
                fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 24.sp, textAlign = TextAlign.Center,
            )
            if (!journey.finished) {
                LinearProgressIndicator(
                    progress = { journey.warmth.toFloat() }, color = Coral, trackColor = P.line,
                    modifier = Modifier.width(200.dp), drawStopIndicator = {},
                )
                Text(
                    t("Освободите ещё {0} на телефоне, и это место оттает", fileSize(journey.left)),
                    fontSize = 15.sp, textAlign = TextAlign.Center,
                )
            }
            SeasonLine(model, journey.finished)
            TextButton(onClick = { explain = true }, modifier = Modifier.testTag("whatIsIt")) {
                Icon(Icons.Filled.Info, null, tint = P.clay, modifier = Modifier.size(18.dp).padding(end = 4.dp))
                Text(t("Что это?"), color = P.clay, fontSize = 15.sp)
            }
            Text(
                if (model.loading && !model.loadedOnce) t("Читаю галерею…")
                else t("{0} · свободно {1} из {2}", files(model.items.size), fileSize(model.freeSpace), fileSize(model.totalSpace)),
                color = P.secondary, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.testTag("summary"),
            )
        }
    }
    if (explain) WorldExplain(model, journey) { explain = false }
}

@Composable
private fun WorldExplain(model: AppModel, journey: Journey, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(t("Понятно"), color = P.clay, fontSize = 16.sp) } },
        title = { Text(t("Мир Огонька"), fontFamily = Display) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    t("Это просто игра для настроения. Мир Огонька замёрз. Когда вы удаляете ненужное и на телефоне освобождается место, становится теплее: каждые {0} оттаивает одно место.", fileSize(Place.STEP)),
                    fontSize = 16.sp,
                )
                Text(
                    t("Каждые три месяца приходит новый сезон, и мир снова засыпает под снегом. Отогретое не пропадает: прошлый сезон загорается звездой на небе над пейзажем. Чем больше мест оттаяло, тем ярче звезда, а за годы собирается целое созвездие."),
                    fontSize = 16.sp,
                )
                Text(t("{0}: освобождено {1}", model.season.title, fileSize(model.seasonFreed)), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(t("Всего освобождено: {0}", fileSize(model.freed)), color = P.secondary, fontSize = 15.sp)
                for ((i, place) in Place.all.withIndex()) {
                    val warm = i < journey.index || journey.finished
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (warm) Icons.Filled.CheckCircle else if (i == journey.index) Icons.Filled.Whatshot else Icons.Filled.AcUnit,
                            null, tint = if (warm) P.sage else if (i == journey.index) Coral else P.sky,
                            modifier = Modifier.padding(end = 10.dp).size(20.dp),
                        )
                        Text(if (warm) place.thawed else place.name, fontSize = 15.sp,
                            color = if (warm || i == journey.index) P.text else P.secondary)
                    }
                }
                if (model.seasons.stars.isNotEmpty()) {
                    Overline(t("Звёзды прошлых сезонов"), Modifier.padding(top = 6.dp))
                    for (s in model.seasons.stars.asReversed()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Season(s.season).kind.icon, null, tint = if (s.glow == 3) Color(0xFFE0A800) else P.clay,
                                modifier = Modifier.padding(end = 10.dp).size(20.dp))
                            Column {
                                Text(Season(s.season).title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    s.name + " · " + t("мест: {0} из {1}", s.places, Place.COUNT) + " · " + fileSize(s.freed),
                                    fontSize = 13.sp, color = P.secondary,
                                )
                            }
                        }
                    }
                }
            }
        },
    )
}
