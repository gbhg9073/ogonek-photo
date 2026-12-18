package com.photosweep.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/*
 * Переводы. Ключ — русский текст прямо из кода, перевод лежит в assets/i18n/<язык>.json
 * (общие файлы с iPhone, папка i18n/ в корне проекта). Нет перевода — показывается русский.
 * Язык меняется сразу, без перезапуска: t() читает состояние Compose.
 */

/** Язык: код, название на самом языке и пишется ли справа налево. */
class Language(val code: String, val name: String, val rtl: Boolean = false)

object I18n {
    val languages = listOf(
        Language("ru", "Русский"),
        Language("en", "English"),
        Language("es", "Español"),
        Language("pt", "Português"),
        Language("fr", "Français"),
        Language("de", "Deutsch"),
        Language("it", "Italiano"),
        Language("pl", "Polski"),
        Language("uk", "Українська"),
        Language("tr", "Türkçe"),
        Language("ar", "العربية", rtl = true),
        Language("hi", "हिन्दी"),
        Language("id", "Bahasa Indonesia"),
        Language("zh", "简体中文"),
        Language("ja", "日本語"),
        Language("ko", "한국어"),
    )

    /** Текущий язык. Чтение внутри Compose подписывает экран на смену языка. */
    var lang by mutableStateOf("ru")
        private set

    private var table: Map<String, Any> = emptyMap()
    private var appContext: Context? = null

    val language: Language get() = languages.firstOrNull { it.code == lang } ?: languages[0]

    /** Цифры всегда латинские: так понятнее рядом с размерами файлов и временем. */
    val locale: Locale get() = Locale.forLanguageTag("$lang-u-nu-latn")

    /** Язык телефона, если он есть среди наших, иначе английский. */
    fun systemLanguage(): String {
        val code = Locale.getDefault().language.let { if (it == "in") "id" else it }
        return languages.firstOrNull { it.code == code }?.code ?: "en"
    }

    fun init(context: Context, code: String) {
        appContext = context.applicationContext
        use(code)
    }

    fun use(code: String) {
        val known = languages.firstOrNull { it.code == code }?.code ?: "ru"
        table = if (known == "ru") emptyMap() else load(known)
        lang = known
    }

    private fun load(code: String): Map<String, Any> = runCatching {
        val text = appContext!!.assets.open("i18n/$code.json").bufferedReader().use { it.readText() }
        val json = JSONObject(text)
        val out = HashMap<String, Any>(json.length() * 2)
        for (key in json.keys()) {
            val value = json.get(key)
            out[key] = if (value is JSONObject) value.keys().asSequence().associateWith { value.getString(it) } else value.toString()
        }
        out
    }.getOrDefault(emptyMap())

    fun lookup(key: String): Any? = table[key]

    /** Категория множественного числа по правилам CLDR (упрощённо, для целых чисел). */
    fun category(n: Int, code: String = lang): String {
        val a = n % 10
        val b = n % 100
        return when (code) {
            "ru", "uk" -> when {
                a == 1 && b != 11 -> "one"
                a in 2..4 && b !in 12..14 -> "few"
                else -> "many"
            }
            "pl" -> when {
                n == 1 -> "one"
                a in 2..4 && b !in 12..14 -> "few"
                else -> "many"
            }
            "ar" -> when {
                n == 0 -> "zero"
                n == 1 -> "one"
                n == 2 -> "two"
                b in 3..10 -> "few"
                b in 11..99 -> "many"
                else -> "other"
            }
            "fr", "pt", "hi" -> if (n == 0 || n == 1) "one" else "other"
            "tr", "id", "zh", "ja", "ko" -> "other"
            else -> if (n == 1) "one" else "other"
        }
    }

    fun monthTitle(key: Int): String {
        if (key == 0) return t("Без даты")
        val text = DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(java.time.YearMonth.of(key / 100, key % 100))
        return text.replaceFirstChar { it.titlecase(locale) }
    }

    fun dateText(millis: Long): String {
        if (millis <= 0) return t("Без даты")
        val time = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT).withLocale(locale).format(time)
            .replace(" г. в ", " г., ")
    }
}

/** Перевод строки. {0}, {1}… заменяются аргументами. */
fun t(key: String, vararg args: Any?): String {
    if (I18n.lang == "ru") return fill(key, args)
    val value = I18n.lookup(key) as? String ?: key
    return fill(value, args)
}

private fun fill(text: String, args: Array<out Any?>): String {
    if (args.isEmpty()) return text
    var out = text
    for ((i, a) in args.withIndex()) out = out.replace("{$i}", a.toString())
    return out
}

/**
 * Число со словом: 1 файл, 2 файла, 5 файлов. Русские формы — это ключ перевода,
 * в других языках у перевода свои формы: {"one": "{0} file", "other": "{0} files"}.
 */
fun plural(n: Int, one: String, few: String, many: String): String {
    val num = number(n.toLong())
    if (I18n.lang == "ru") {
        val word = when (I18n.category(n, "ru")) {
            "one" -> one
            "few" -> few
            else -> many
        }
        return "$num $word"
    }
    @Suppress("UNCHECKED_CAST")
    val forms = I18n.lookup("{0} $one|{0} $few|{0} $many") as? Map<String, String>
        ?: return "$num ${when (I18n.category(n, "ru")) { "one" -> one; "few" -> few; else -> many }}"
    val form = forms[I18n.category(n)] ?: forms["other"] ?: forms.values.first()
    return form.replace("{0}", num)
}
