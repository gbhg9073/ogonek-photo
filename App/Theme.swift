import SwiftUI

// MARK: - Цвета

extension Color {
    private static func pair(_ light: UInt32, _ dark: UInt32) -> Color {
        func make(_ v: UInt32) -> UIColor {
            UIColor(red: CGFloat(v >> 16 & 255) / 255, green: CGFloat(v >> 8 & 255) / 255,
                    blue: CGFloat(v & 255) / 255, alpha: 1)
        }
        return Color(uiColor: UIColor { $0.userInterfaceStyle == .dark ? make(dark) : make(light) })
    }

    static let paper = pair(0xFAF7F0, 0x1C1A18)
    static let card = pair(0xFFFFFF, 0x2A2724)
    static let clay = pair(0xB9573A, 0xC9694B)
    static let sage = pair(0x7C9A78, 0x8FAE8A)
    static let sky = pair(0x6F96B0, 0x83A9C2)
    static let plum = pair(0x9A7596, 0xB08BAC)
    // Цвета Огонька - те же, что в игре.
    static let coral = pair(0xD97757, 0xD97757)
    static let ember = pair(0xB4553A, 0xB4553A)
    static let cream = pair(0xF8E6D2, 0xF8E6D2)
    static let face = pair(0x3A2420, 0x3A2420)
    static let smile = pair(0x8A3A2A, 0x8A3A2A)
    static let blush = pair(0xFF7864, 0xFF7864)
}

enum Theme {
    /// Заголовки экранов - шрифтом Unbounded, как на Android.
    @MainActor static func apply() {
        func display(_ size: CGFloat, _ style: UIFont.TextStyle) -> UIFont {
            let base = UIFont(name: "Unbounded-Medium", size: size) ?? .systemFont(ofSize: size, weight: .semibold)
            return UIFontMetrics(forTextStyle: style).scaledFont(for: base)
        }
        UINavigationBar.appearance().largeTitleTextAttributes = [.font: display(26, .largeTitle)]
        UINavigationBar.appearance().titleTextAttributes = [.font: display(16, .headline)]
    }
}

// MARK: - Шрифты

/// Начертания Onest, которые есть в программе.
enum Ink: String {
    case regular = "Regular", medium = "Medium", semibold = "SemiBold", bold = "Bold"
}

extension Font.TextStyle {
    /// Размеры по умолчанию, как у системного шрифта. Дальше их растягивает «Крупный текст».
    var points: CGFloat {
        switch self {
        case .largeTitle: 34
        case .title: 28
        case .title2: 22
        case .title3: 20
        case .headline, .body: 17
        case .callout: 16
        case .subheadline: 15
        case .footnote: 13
        case .caption: 12
        case .caption2: 11
        default: 17
        }
    }
}

extension Font {
    /// Основной текст: Onest. Подписи растут вместе с системным размером текста.
    static func og(_ style: Font.TextStyle = .body, _ ink: Ink? = nil) -> Font {
        let ink = ink ?? (style == .headline ? .semibold : .regular)
        return .custom("Onest-" + ink.rawValue, size: style.points, relativeTo: style)
    }

    /// Заголовки: Unbounded. Он широкий, поэтому мельче системного.
    static func display(_ style: Font.TextStyle = .title, _ ink: Ink = .medium) -> Font {
        let size: CGFloat
        switch style {
        case .largeTitle: size = 26
        case .title: size = 23
        case .title2: size = 20
        case .title3: size = 18
        default: size = 16
        }
        return .custom(ink == .semibold ? "Unbounded-SemiBold" : "Unbounded-Medium", size: size, relativeTo: style)
    }
}

/// Маленький заголовок раздела прописными буквами с разрядкой.
struct Overline: View {
    let text: String
    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text.uppercased())
            .font(.og(.footnote, .semibold))
            .tracking(1.6)
            .foregroundStyle(.secondary)
            .accessibilityAddTraits(.isHeader)
    }
}

/// Светлое или тёмное оформление.
enum ThemeMode: String, CaseIterable {
    case system, light, dark

    var title: String {
        switch self {
        case .system: t("Как в телефоне")
        case .light: t("Светлое")
        case .dark: t("Тёмное")
        }
    }

    var scheme: ColorScheme? {
        switch self {
        case .system: nil
        case .light: .light
        case .dark: .dark
        }
    }
}

extension View {
    func paper() -> some View {
        scrollContentBackground(.hidden).background(Color.paper.ignoresSafeArea())
    }
}

// MARK: - Огонёк

/// Герой нашей игры: коралловая звёздочка с кремовым лицом. Рисуется в квадрате 200×200.
struct Ogonek: View {
    enum Mood { case happy, busy, sleepy, cheer }
    var mood: Mood = .happy
    var glow: Double = 0.6
    /// Дополнительный поворот лучей (градусы): Огонёк раскручивается, когда его гладят.
    var turn: Double = 0
    /// Насколько вытянуть лучи.
    var boost: Double = 0

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        TimelineView(.animation(minimumInterval: 1 / 30, paused: reduceMotion)) { timeline in
            let time = reduceMotion ? 1 : timeline.date.timeIntervalSinceReferenceDate
            Canvas { context, size in
                let k = min(size.width, size.height) / 200
                context.translateBy(x: size.width / 2, y: size.height / 2)
                context.scaleBy(x: k, y: k)
                drawGlow(&context, time)
                drawRays(&context, time)
                drawFace(&context, time)
            }
        }
        .aspectRatio(1, contentMode: .fit)
        .accessibilityHidden(true)
    }

    private func drawGlow(_ context: inout GraphicsContext, _ time: Double) {
        let power = (mood == .sleepy ? 0.25 : glow) * (0.92 + 0.08 * sin(time * 1.7))
        let warm = Color(red: 1, green: 0.68, blue: 0.36)
        context.fill(Path(ellipseIn: CGRect(x: -100, y: -100, width: 200, height: 200)),
                     with: .radialGradient(Gradient(colors: [warm.opacity(power), warm.opacity(0)]),
                                           center: .zero, startRadius: 20, endRadius: 100))
    }

    private func drawRays(_ context: inout GraphicsContext, _ time: Double) {
        let turn: Double
        switch mood {
        case .busy: turn = (time * 45).truncatingRemainder(dividingBy: 360)
        case .sleepy: turn = 17
        default: turn = 17 + sin(time * 0.9) * 5
        }
        for i in 0..<8 {
            var ray = context
            ray.rotate(by: .degrees(Double(i) * 45 + turn + self.turn))
            let wave = mood == .sleepy ? -4 : sin(time * 2.2 + Double(i)) * 1.8
            let long = (i % 2 == 0 ? 66.0 : 57.0) + wave + (mood == .cheer ? 5 : 0) + boost
            var shape = Path()
            shape.move(to: CGPoint(x: -19, y: -20))
            shape.addLine(to: CGPoint(x: -10.5, y: -long))
            shape.addLine(to: CGPoint(x: 10.5, y: -long))
            shape.addLine(to: CGPoint(x: 19, y: -20))
            shape.closeSubpath()
            ray.fill(shape, with: .color(.coral))
            ray.fill(Path(ellipseIn: CGRect(x: -10.5, y: -long - 10.5, width: 21, height: 21)), with: .color(.ember))
        }
    }

    private func drawFace(_ context: inout GraphicsContext, _ time: Double) {
        context.fill(Path(ellipseIn: CGRect(x: -38, y: -38, width: 76, height: 76)), with: .color(.coral))
        context.fill(Path(ellipseIn: CGRect(x: -31, y: -31, width: 62, height: 62)), with: .color(.cream))
        for x in [-20.0, 20.0] {
            context.fill(Path(ellipseIn: CGRect(x: x - 5.5, y: 4, width: 11, height: 6)),
                         with: .color(.blush.opacity(0.75)))
        }
        let line = StrokeStyle(lineWidth: 3.4, lineCap: .round)
        // Моргает примерно раз в четыре секунды.
        let blink = time.truncatingRemainder(dividingBy: 4) < 0.14
        for x in [-11.0, 11.0] {
            if mood == .sleepy || mood == .cheer || blink {
                let bend = mood == .cheer ? -6.0 : 5.0
                var eye = Path()
                eye.move(to: CGPoint(x: x - 5, y: -3))
                eye.addQuadCurve(to: CGPoint(x: x + 5, y: -3), control: CGPoint(x: x, y: -3 + bend))
                context.stroke(eye, with: .color(.face), style: line)
            } else {
                context.fill(Path(ellipseIn: CGRect(x: x - 5, y: -11, width: 10, height: 14)), with: .color(.face))
                context.fill(Path(ellipseIn: CGRect(x: x - 1.5, y: -9, width: 4, height: 4)), with: .color(.white))
            }
        }
        var mouth = Path()
        if mood == .cheer {
            mouth.move(to: CGPoint(x: -8, y: 7))
            mouth.addQuadCurve(to: CGPoint(x: 8, y: 7), control: CGPoint(x: 0, y: 25))
            mouth.closeSubpath()
            context.fill(mouth, with: .color(.smile))
        } else {
            let w = mood == .sleepy ? 4.0 : 7.0
            mouth.move(to: CGPoint(x: -w, y: 9))
            mouth.addQuadCurve(to: CGPoint(x: w, y: 9), control: CGPoint(x: 0, y: 9 + w))
            context.stroke(mouth, with: .color(.smile), style: line)
        }
    }
}

// MARK: - Мир, который отогревает Огонёк

struct Place {
    let image: String
    let ruName: String
    /// Что случилось, когда место оттаяло.
    let ruThawed: String

    var name: String { t(ruName) }
    var thawed: String { t(ruThawed) }

    static let all = [
        Place(image: "place1", ruName: "Замёрзший лес", ruThawed: "Лес проснулся"),
        Place(image: "place2", ruName: "Старая мельница", ruThawed: "Мельница снова крутится"),
        Place(image: "place3", ruName: "Ледяное море", ruThawed: "На море вернулась весна"),
        Place(image: "place4", ruName: "Спящий городок", ruThawed: "В городке зажглись окна"),
        Place(image: "place5", ruName: "Маяк", ruThawed: "Маяк снова светит"),
        Place(image: "place6", ruName: "Долина звездопада", ruThawed: "Над долиной рассвет"),
        Place(image: "place7", ruName: "Город над облаками", ruThawed: "В небе снова фонарики"),
        Place(image: "place8", ruName: "Небесная лестница", ruThawed: "Весь мир согрет"),
    ]

    /// Каждые 5 ГБ освобождённого места отогревают одно место.
    static let step: Int64 = 5_000_000_000
}

struct Journey {
    let index: Int
    /// 0 - зима, 1 - всё оттаяло.
    let warmth: Double
    let left: Int64
    let finished: Bool

    init(freed: Int64) {
        let passed = Int(freed / Place.step)
        finished = passed >= Place.all.count
        index = min(passed, Place.all.count - 1)
        let inside = freed % Place.step
        warmth = finished ? 1 : Double(inside) / Double(Place.step)
        left = finished ? 0 : Place.step - inside
    }

    var place: Place { Place.all[index] }
}

/// Пейзаж из «Огонька». Холод и снег тают вместе с ростом тепла.
struct SceneryView: View {
    let place: Place
    var warmth: Double
    /// Сезонная жизнь поверх пейзажа (лепестки, светлячки, листья, иней) — только на главном экране.
    var season: SeasonKind?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let cold = 1 - warmth
        Color.clear
            .overlay {
                Image(place.image)
                    .resizable()
                    .scaledToFill()
                    .saturation(1 - 0.7 * cold)
                    .colorMultiply(Color(red: 1 - 0.36 * cold, green: 1 - 0.20 * cold, blue: 1))
            }
            .overlay { if cold > 0.02 { snow(cold) } }
            .overlay { if let season { SeasonLife(kind: season, warmth: warmth) } }
            .clipped()
            .accessibilityHidden(true)
    }

    private func snow(_ cold: Double) -> some View {
        TimelineView(.animation(minimumInterval: 1 / 30, paused: reduceMotion)) { timeline in
            let time = reduceMotion ? 0 : timeline.date.timeIntervalSinceReferenceDate
            Canvas { context, size in
                for i in 0..<Int(70 * cold) {
                    let seed = Double(i)
                    let near = (seed * 0.37).truncatingRemainder(dividingBy: 1)
                    let fall = (seed * 0.618 + time * (0.03 + 0.05 * near)).truncatingRemainder(dividingBy: 1)
                    let x = (seed * 0.7548).truncatingRemainder(dividingBy: 1) * size.width + sin(time * 0.7 + seed) * 9
                    let r = 1 + near * 2.2
                    context.fill(Path(ellipseIn: CGRect(x: x - r, y: fall * size.height - r, width: r * 2, height: r * 2)),
                                 with: .color(.white.opacity(0.45 + 0.45 * near)))
                }
            }
        }
        .allowsHitTesting(false)
    }
}

// MARK: - Пустые экраны и итоги

struct OgonekNote<Actions: View>: View {
    let title: String
    var text: String?
    var mood: Ogonek.Mood = .happy
    @ViewBuilder var actions: Actions

    var body: some View {
        VStack(spacing: 14) {
            Ogonek(mood: mood).frame(width: 150, height: 150)
            Text(title).font(.display(.title2))
            if let text { Text(text).font(.og(.body)).foregroundStyle(.secondary) }
            actions
        }
        .multilineTextAlignment(.center)
        .padding(32)
        .frame(maxWidth: .infinity)
    }
}

extension OgonekNote where Actions == EmptyView {
    init(title: String, text: String? = nil, mood: Ogonek.Mood = .happy) {
        self.init(title: title, text: text, mood: mood) { EmptyView() }
    }
}

struct DeletedSheet: View {
    let count: Int
    let bytes: Int64
    let exact: Bool
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var buddy: Buddy
    @Environment(\.dismiss) private var dismiss
    @State private var shown: Int64 = 0

    var body: some View {
        // Картинка начинает с прежнего тепла и теплеет на глазах.
        let before = Journey(freed: max(0, model.seasonFreed - bytes))
        let after = Journey(freed: model.seasonFreed)
        let moved = after.index > before.index || (after.finished && !before.finished)
        let target = moved ? 1 : after.warmth

        ScrollView {
            ZStack(alignment: .bottom) {
                SceneryView(place: before.place, warmth: shown > 0 ? target : before.warmth)
                Ogonek(mood: .cheer, glow: 0.8).frame(width: 150, height: 150).padding(.bottom, 8)
            }
            .frame(height: 330)

            VStack(spacing: 12) {
                Text(moved ? before.place.thawed : t("Стало теплее"))
                    .font(.display(.title))
                Text(t("Освобождено {0} · {1}", bytes.fileSize, files(count))).font(.og(.headline))
                Label(exact ? t("Проверено: удалено только отмеченное")
                            : t("Галерея изменилась не только из-за удаления. Загляните в «Недавно удалённые»."),
                      systemImage: exact ? "checkmark.shield" : "exclamationmark.triangle")
                    .font(.og(.subheadline))
                    .accessibilityIdentifier(exact ? "exact" : "notExact")
                Text(t("Чтобы место освободилось сразу, откройте «Фото» → «Недавно удалённые» и очистите альбом. Иначе файлы хранятся там до 30 дней."))
                    .foregroundStyle(.secondary)
                Button(t("Спасибо, Огонёк")) {
                    dismiss()
                    buddy.later(.freed, after: 1.5)
                }
                    .buttonStyle(.borderedProminent).controlSize(.large).padding(.top, 8)
            }
            .multilineTextAlignment(.center)
            .padding(24)
        }
        .paper()
        .onAppear { withAnimation(.easeInOut(duration: 2.5).delay(0.4)) { shown = 1 } }
    }
}
