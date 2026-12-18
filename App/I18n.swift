import SwiftUI

/*
 * Переводы. Ключ — русский текст прямо из кода, перевод лежит в App/i18n/<язык>.json
 * (общие файлы с Android, источник — папка i18n/ в корне проекта). Нет перевода — показывается русский.
 */

struct Language: Identifiable {
    let code: String
    let name: String
    var rtl = false
    var id: String { code }
}

enum I18n {
    static let languages: [Language] = [
        Language(code: "ru", name: "Русский"),
        Language(code: "en", name: "English"),
        Language(code: "es", name: "Español"),
        Language(code: "pt", name: "Português"),
        Language(code: "fr", name: "Français"),
        Language(code: "de", name: "Deutsch"),
        Language(code: "it", name: "Italiano"),
        Language(code: "pl", name: "Polski"),
        Language(code: "uk", name: "Українська"),
        Language(code: "tr", name: "Türkçe"),
        Language(code: "ar", name: "العربية", rtl: true),
        Language(code: "hi", name: "हिन्दी"),
        Language(code: "id", name: "Bahasa Indonesia"),
        Language(code: "zh", name: "简体中文"),
        Language(code: "ja", name: "日本語"),
        Language(code: "ko", name: "한국어"),
    ]

    nonisolated(unsafe) static private(set) var lang = "ru"
    nonisolated(unsafe) static private var table: [String: Any] = [:]

    static var language: Language { languages.first { $0.code == lang } ?? languages[0] }

    /** Цифры всегда латинские: так понятнее рядом с размерами файлов и временем. */
    static var locale: Locale { Locale(identifier: lang + "@numbers=latn") }

    /// Язык телефона, если он есть среди наших, иначе английский.
    static var systemLanguage: String {
        let code = Locale.preferredLanguages.first.map { Locale(identifier: $0).language.languageCode?.identifier ?? "en" } ?? "en"
        return languages.contains { $0.code == code } ? code : "en"
    }

    static func use(_ code: String) {
        let known = languages.contains { $0.code == code } ? code : "ru"
        table = known == "ru" ? [:] : load(known)
        lang = known
    }

    private static func load(_ code: String) -> [String: Any] {
        let url = Bundle.main.url(forResource: code, withExtension: "json", subdirectory: "i18n")
            ?? Bundle.main.url(forResource: code, withExtension: "json")
        guard let url, let data = try? Data(contentsOf: url),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return [:] }
        return json
    }

    static func lookup(_ key: String) -> Any? { table[key] }

    /// Категория множественного числа по правилам CLDR (упрощённо, для целых чисел).
    static func category(_ n: Int, _ code: String = lang) -> String {
        let a = n % 10, b = n % 100
        switch code {
        case "ru", "uk":
            if a == 1 && b != 11 { return "one" }
            if (2...4).contains(a) && !(12...14).contains(b) { return "few" }
            return "many"
        case "pl":
            if n == 1 { return "one" }
            if (2...4).contains(a) && !(12...14).contains(b) { return "few" }
            return "many"
        case "ar":
            if n == 0 { return "zero" }
            if n == 1 { return "one" }
            if n == 2 { return "two" }
            if (3...10).contains(b) { return "few" }
            if (11...99).contains(b) { return "many" }
            return "other"
        case "fr", "pt", "hi": return n == 0 || n == 1 ? "one" : "other"
        case "tr", "id", "zh", "ja", "ko": return "other"
        default: return n == 1 ? "one" : "other"
        }
    }

    static func monthTitle(_ key: Int) -> String {
        guard key != 0 else { return t("Без даты") }
        var parts = DateComponents()
        parts.year = key / 100
        parts.month = key % 100
        parts.day = 1
        guard let date = Calendar.current.date(from: parts) else { return t("Без даты") }
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.setLocalizedDateFormatFromTemplate("LLLLyyyy")
        return formatter.string(from: date).capitalizedFirst
    }
}

/// Текущий язык для экранов: при смене всё перерисовывается.
@MainActor
final class LanguageStore: ObservableObject {
    @Published private(set) var code: String
    /// Язык уже выбран. При первом запуске программа сначала спрашивает язык.
    @Published private(set) var chosen: Bool

    init() {
        let store = UserDefaults.standard
        if let forced = store.string(forKey: "lang") {
            // Запуск с -lang en (проверки) или сохранённый выбор.
            I18n.use(forced)
            chosen = true
        } else if store.string(forKey: "screen") != nil {
            // Тесты идут на русском.
            I18n.use("ru")
            chosen = true
        } else {
            I18n.use(I18n.systemLanguage)
            chosen = false
        }
        code = I18n.lang
    }

    /// Выбрать язык (при первом запуске — ещё не окончательно).
    func preview(_ code: String) {
        I18n.use(code)
        self.code = I18n.lang
    }

    func choose(_ code: String) {
        preview(code)
        UserDefaults.standard.set(I18n.lang, forKey: "lang")
        chosen = true
    }
}

/// Перевод строки. {0}, {1}… заменяются аргументами.
func t(_ key: String, _ args: Any...) -> String {
    var text = key
    if I18n.lang != "ru", let value = I18n.lookup(key) as? String { text = value }
    for (i, a) in args.enumerated() { text = text.replacingOccurrences(of: "{\(i)}", with: "\(a)") }
    return text
}

/// 1 файл, 2 файла, 5 файлов. Русские формы — ключ перевода; у перевода свои формы:
/// {"one": "{0} file", "other": "{0} files"}.
func plural(_ n: Int, _ one: String, _ few: String, _ many: String) -> String {
    let num = n.formatted(.number.locale(I18n.locale))
    func russian() -> String {
        switch I18n.category(n, "ru") {
        case "one": "\(num) \(one)"
        case "few": "\(num) \(few)"
        default: "\(num) \(many)"
        }
    }
    guard I18n.lang != "ru", let forms = I18n.lookup("{0} \(one)|{0} \(few)|{0} \(many)") as? [String: String] else {
        return russian()
    }
    let form = forms[I18n.category(n)] ?? forms["other"] ?? forms.values.first ?? russian()
    return form.replacingOccurrences(of: "{0}", with: num)
}

// MARK: - Выбор языка

/// Первый экран: выбор языка. Язык телефона уже отмечен, достаточно нажать «Продолжить».
struct LanguageView: View {
    @EnvironmentObject private var language: LanguageStore

    var body: some View {
        VStack(spacing: 6) {
            Ogonek().frame(width: 110, height: 110).padding(.top, 12)
            Text(t("Выберите язык")).font(.display(.title2)).multilineTextAlignment(.center)
            Text(t("Его можно поменять потом в настройках."))
                .font(.og(.subheadline)).foregroundStyle(.secondary).multilineTextAlignment(.center)
            LanguageList(current: language.code) { language.preview($0) }
                .background(Color.card, in: RoundedRectangle(cornerRadius: 22))
                .padding(.horizontal, 20).padding(.vertical, 8)
            Button {
                language.choose(language.code)
            } label: {
                Text(t("Продолжить")).font(.og(.headline)).frame(maxWidth: .infinity).padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent).tint(.clay).controlSize(.large)
            .padding(.horizontal, 20).padding(.bottom, 12)
            .accessibilityIdentifier("langDone")
        }
        .padding(.horizontal, 4)
        .background(Color.paper.ignoresSafeArea())
    }
}

struct LanguageList: View {
    let current: String
    let onPick: (String) -> Void

    var body: some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                ForEach(I18n.languages) { lang in
                    Button { onPick(lang.code) } label: {
                        HStack {
                            Text(lang.name)
                                .font(.og(.title3, lang.code == current ? .semibold : .regular))
                                .foregroundStyle(.primary)
                            Spacer()
                            if lang.code == current { Image(systemName: "checkmark").foregroundStyle(Color.clay) }
                        }
                        .padding(.horizontal, 16).padding(.vertical, 13)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(lang.code == current ? .isSelected : [])
                    .accessibilityIdentifier("lang_\(lang.code)")
                    Divider().padding(.leading, 16)
                }
            }
        }
    }
}

/// Выбор языка из настроек.
struct LanguageSheet: View {
    @EnvironmentObject private var language: LanguageStore
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            LanguageList(current: language.code) { language.choose($0) }
                .paper()
                .navigationTitle(t("Язык"))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button(t("Готово")) { dismiss() }.font(.og(.headline))
                    }
                }
        }
    }
}
