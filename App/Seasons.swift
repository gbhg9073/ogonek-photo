import SwiftUI

/*
 * Сезоны. Каждые три месяца в мир Огонька приходит новое время года, и мир снова засыпает под снегом.
 * Отогретое не пропадает: прошлый сезон становится звездой на небе над пейзажем, и чем больше мест
 * тогда оттаяло, тем ярче она светит. За годы над миром собирается своё созвездие.
 * Логика та же, что в Android (Logic.kt), и проверяется теми же тестами.
 */

enum SeasonKind: Int, CaseIterable {
    case winter, spring, summer, autumn

    var title: String {
        switch self {
        case .winter: t("Зима")
        case .spring: t("Весна")
        case .summer: t("Лето")
        case .autumn: t("Осень")
        }
    }

    /// «Пришла весна!» — с правильным родом для каждого времени года.
    var arrived: String {
        switch self {
        case .winter: t("Пришла зима!")
        case .spring: t("Пришла весна!")
        case .summer: t("Пришло лето!")
        case .autumn: t("Пришла осень!")
        }
    }

    var greet: String {
        switch self {
        case .winter: t("Встретить зиму")
        case .spring: t("Встретить весну")
        case .summer: t("Встретить лето")
        case .autumn: t("Встретить осень")
        }
    }

    var icon: String {
        switch self {
        case .winter: "snowflake"
        case .spring: "camera.macro"
        case .summer: "sun.max.fill"
        case .autumn: "leaf.fill"
        }
    }

    /// Цвет звезды и сезонной жизни.
    var tint: Color {
        switch self {
        case .winter: Color(red: 0.75, green: 0.89, blue: 1)
        case .spring: Color(red: 1, green: 0.72, blue: 0.82)
        case .summer: Color(red: 1, green: 0.84, blue: 0.42)
        case .autumn: Color(red: 1, green: 0.62, blue: 0.35)
        }
    }
}

/// Время года по календарю: зима — декабрь, январь, февраль; весна — март–май и так далее.
/// Номер = год · 4 + время года. Декабрьская зима относится к следующему году: зима 2026–2027 — это 2027 · 4.
struct Season: Equatable {
    let id: Int

    private static var calendar: Calendar {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = .current
        return c
    }

    var kind: SeasonKind { SeasonKind(rawValue: ((id % 4) + 4) % 4)! }
    var year: Int { Int((Double(id) / 4).rounded(.down)) }

    /// Первый день сезона.
    var start: Date {
        let (y, m): (Int, Int) = switch kind {
        case .winter: (year - 1, 12)
        case .spring: (year, 3)
        case .summer: (year, 6)
        case .autumn: (year, 9)
        }
        return Season.calendar.date(from: DateComponents(year: y, month: m, day: 1))!
    }

    /// Первый день следующего сезона.
    var end: Date { Season(id: id + 1).start }

    var title: String { kind == .winter ? "\(kind.title) \(year - 1)–\(year)" : "\(kind.title) \(year)" }

    func daysLeft(_ today: Date = Date()) -> Int {
        let c = Season.calendar
        return c.dateComponents([.day], from: c.startOfDay(for: today), to: end).day ?? 0
    }

    func daysSinceStart(_ today: Date = Date()) -> Int {
        let c = Season.calendar
        return c.dateComponents([.day], from: start, to: c.startOfDay(for: today)).day ?? 0
    }

    static func of(_ date: Date) -> Season {
        let parts = calendar.dateComponents([.year, .month], from: date)
        let y = parts.year!, m = parts.month!
        let (year, k) = switch m {
        case 12: (y + 1, 0)
        case 1, 2: (y, 0)
        case 3...5: (y, 1)
        case 6...8: (y, 2)
        default: (y, 3)
        }
        return Season(id: year * 4 + k)
    }

    static var now: Season { of(Date()) }
}

/// Звезда прошедшего сезона: сколько тогда освободили. Чем больше мест отогрели, тем ярче она светит.
struct SeasonStar: Codable, Equatable, Identifiable {
    let season: Int
    let freed: Int64

    var id: Int { season }
    var places: Int { min(Int(freed / Place.step), Place.all.count) }

    /// 0 — искорка, 1 — звезда, 2 — большая звезда, 3 — сияющая (весь мир согрет).
    var glow: Int { places >= Place.all.count ? 3 : places >= 4 ? 2 : places >= 1 ? 1 : 0 }

    var name: String {
        switch glow {
        case 3: t("Сияющая звезда")
        case 2: t("Яркая звезда")
        case 1: t("Звезда")
        default: t("Искорка")
        }
    }

    /// Подпись на празднике: какая звезда загорелась.
    var lit: String {
        switch glow {
        case 3: t("Сияющая звезда сезона загорелась на небе Огонька и останется там навсегда.")
        case 2: t("Яркая звезда сезона загорелась на небе Огонька и останется там навсегда.")
        case 1: t("Звезда сезона загорелась на небе Огонька и останется там навсегда.")
        default: t("Искорка сезона загорелась на небе Огонька и останется там навсегда.")
        }
    }

    /// Где на небе стоит звезда: место у каждой своё и не меняется (доли ширины и высоты неба).
    var spot: CGPoint {
        func frac(_ v: Double) -> Double { v - v.rounded(.down) }
        return CGPoint(x: 0.07 + 0.86 * frac(Double(season) * 0.6180339887 + 0.137),
                       y: 0.12 + 0.76 * frac(Double(season) * 0.7548776662 + 0.41))
    }
}

/// Что хранится о сезонах: какой сейчас, сколько было освобождено к его началу и звёзды прошлых. id = 0 — ещё ни разу.
struct SeasonState: Codable, Equatable {
    var id: Int
    var base: Int64
    var stars: [SeasonStar]

    /// Освобождено в текущем сезоне.
    func freed(_ total: Int64) -> Int64 { max(0, total - base) }

    /// Пришёл ли новый сезон. Если да — прошлый становится звездой (если в нём что-то освободили),
    /// а отсчёт тепла начинается заново. При первом запуске уже освобождённое засчитывается текущему сезону.
    func rolled(total: Int64, now: Season) -> (SeasonState, SeasonStar?) {
        if id == now.id { return (self, nil) }
        if id == 0 { return (SeasonState(id: now.id, base: 0, stars: stars), nil) }
        let star = SeasonStar(season: id, freed: freed(total))
        let list = star.freed > 0 ? Array((stars + [star]).suffix(200)) : stars
        return (SeasonState(id: now.id, base: total, stars: list), star.freed > 0 ? star : nil)
    }
}

// MARK: - Рисование

/// Звезда сезона: искорка, звезда, большая звезда или сияющая золотая с лучами.
func drawSeasonStar(_ context: inout GraphicsContext, _ c: CGPoint, _ star: SeasonStar, _ time: Double,
                    scale: Double = 1, alpha: Double = 1) {
    let kind = Season(id: star.season).kind
    let twinkle = 0.75 + 0.25 * sin(time * (1.3 + Double(star.season % 5) * 0.31) + Double(star.season))
    let color = star.glow == 3 ? Color(red: 1, green: 0.84, blue: 0.29) : kind.tint
    let r = (star.glow == 3 ? 11 : star.glow == 2 ? 8 : star.glow == 1 ? 6 : 2.6) * scale
    let halo = r * 3.2
    context.fill(Path(ellipseIn: CGRect(x: c.x - halo, y: c.y - halo, width: halo * 2, height: halo * 2)),
                 with: .radialGradient(Gradient(colors: [color.opacity(0.55 * alpha * twinkle), color.opacity(0)]),
                                       center: c, startRadius: 0, endRadius: halo))
    if star.glow == 0 {
        context.fill(Path(ellipseIn: CGRect(x: c.x - r, y: c.y - r, width: r * 2, height: r * 2)), with: .color(.white.opacity(alpha * twinkle)))
        return
    }
    if star.glow == 3 {
        // Длинные лучи медленно вращаются.
        var g = context
        g.translateBy(x: c.x, y: c.y)
        g.rotate(by: .degrees(time * 12))
        for i in 0..<8 {
            let a = Double(i) * .pi / 4
            let len = r * (i % 2 == 0 ? 3.1 : 2.1) * (0.85 + 0.15 * twinkle)
            var ray = Path()
            ray.move(to: .zero)
            ray.addLine(to: CGPoint(x: cos(a) * len, y: sin(a) * len))
            g.stroke(ray, with: .color(color.opacity(0.7 * alpha)), style: StrokeStyle(lineWidth: 1.6, lineCap: .round))
        }
    }
    let rr = r * (0.9 + 0.15 * twinkle)
    let i = rr * 0.09
    var p = Path()
    p.move(to: CGPoint(x: c.x, y: c.y - rr))
    p.addQuadCurve(to: CGPoint(x: c.x + rr, y: c.y), control: CGPoint(x: c.x + i, y: c.y - i))
    p.addQuadCurve(to: CGPoint(x: c.x, y: c.y + rr), control: CGPoint(x: c.x + i, y: c.y + i))
    p.addQuadCurve(to: CGPoint(x: c.x - rr, y: c.y), control: CGPoint(x: c.x - i, y: c.y + i))
    p.addQuadCurve(to: CGPoint(x: c.x, y: c.y - rr), control: CGPoint(x: c.x - i, y: c.y - i))
    p.closeSubpath()
    context.fill(p, with: .color(color.opacity(alpha)))
    let w = r * 0.28
    context.fill(Path(ellipseIn: CGRect(x: c.x - w, y: c.y - w, width: w * 2, height: w * 2)), with: .color(.white.opacity(0.9 * alpha)))
}

/// Небо сезонов над пейзажем: звёзды всех прошлых сезонов.
struct SeasonSky: View {
    let stars: [SeasonStar]
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        if !stars.isEmpty {
            TimelineView(.animation(minimumInterval: 1 / 30, paused: reduceMotion)) { timeline in
                let time = reduceMotion ? 0 : timeline.date.timeIntervalSinceReferenceDate
                Canvas { context, size in
                    for s in stars {
                        drawSeasonStar(&context, CGPoint(x: s.spot.x * size.width, y: s.spot.y * size.height), s, time, scale: 0.8)
                    }
                }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
    }
}

/// Жизнь сезона на пейзаже: появляется по мере того, как место оттаивает.
/// Весной летят лепестки, летом светлячки, осенью падают листья, зимой на солнце искрится иней.
struct SeasonLife: View {
    let kind: SeasonKind
    let warmth: Double
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        if warmth >= 0.05 {
            TimelineView(.animation(minimumInterval: 1 / 30, paused: reduceMotion)) { timeline in
                let time = reduceMotion ? 0 : timeline.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 100_000)
                Canvas { context, size in draw(&context, size, time) }
            }
            .allowsHitTesting(false)
        }
    }

    private func frac(_ v: Double) -> Double { v - v.rounded(.down) }

    private func draw(_ context: inout GraphicsContext, _ size: CGSize, _ time: Double) {
        let n = max(3, Int(34 * warmth))
        for i in 0..<n {
            let seed = Double(i)
            let near = frac(seed * 0.37)
            switch kind {
            case .spring:
                let fall = frac(seed * 0.618 + time * (0.025 + 0.03 * near))
                let x = frac(frac(seed * 0.7548) + time * 0.02 * (0.5 + near)) * size.width + sin(time * 1.1 + seed) * 14
                var g = context
                g.translateBy(x: x, y: fall * size.height)
                g.rotate(by: .degrees(time * 60 * (0.5 + near) + seed * 40))
                let w = 5 + near * 4
                g.fill(Path(ellipseIn: CGRect(x: -w / 2, y: -w / 4, width: w, height: w / 2)),
                       with: .color(Color(red: 1, green: 0.76, blue: 0.84).opacity(0.55 + 0.4 * near)))
            case .summer:
                // Светлячки бродят в нижней половине и мерцают.
                let x = frac(seed * 0.7548) * size.width + sin(time * (0.3 + near * 0.4) + seed * 2) * 30
                let y = (0.45 + 0.5 * frac(seed * 0.5698)) * size.height + cos(time * (0.4 + near * 0.3) + seed) * 18
                let b = 0.5 + 0.5 * sin(time * (2 + near * 2) + seed * 3)
                let blink = b * b
                let c = CGPoint(x: x, y: y)
                context.fill(Path(ellipseIn: CGRect(x: x - 9, y: y - 9, width: 18, height: 18)),
                             with: .radialGradient(Gradient(colors: [Color(red: 1, green: 0.96, blue: 0.62).opacity(0.8 * blink), .clear]),
                                                   center: c, startRadius: 0, endRadius: 9))
                context.fill(Path(ellipseIn: CGRect(x: x - 1.8, y: y - 1.8, width: 3.6, height: 3.6)),
                             with: .color(Color(red: 1, green: 0.99, blue: 0.9).opacity(blink)))
            case .autumn:
                let fall = frac(seed * 0.618 + time * (0.03 + 0.03 * near))
                let x = frac(seed * 0.7548) * size.width + sin(time * 0.9 + seed) * 22
                let leaf = [Color(red: 0.88, green: 0.48, blue: 0.18), Color(red: 0.79, green: 0.31, blue: 0.17),
                            Color(red: 0.91, green: 0.7, blue: 0.23)][i % 3]
                var g = context
                g.translateBy(x: x, y: fall * size.height)
                g.rotate(by: .degrees(sin(time * 1.6 + seed) * 70 + seed * 30))
                let w = 7 + near * 5
                var p = Path()
                p.move(to: CGPoint(x: -w / 2, y: 0))
                p.addQuadCurve(to: CGPoint(x: w / 2, y: 0), control: CGPoint(x: 0, y: -w * 0.45))
                p.addQuadCurve(to: CGPoint(x: -w / 2, y: 0), control: CGPoint(x: 0, y: w * 0.45))
                g.fill(p, with: .color(leaf.opacity(0.6 + 0.35 * near)))
            case .winter:
                // Иней искрится: короткие крестики-блёстки вспыхивают и гаснут.
                let x = frac(seed * 0.7548) * size.width
                let y = (0.35 + 0.6 * frac(seed * 0.5698)) * size.height
                let s = max(0, sin(time * (0.8 + near) + seed * 5))
                let flash = s * s * s
                if flash > 0.05 {
                    let r = (3 + near * 4) * flash
                    var p = Path()
                    p.move(to: CGPoint(x: x - r, y: y)); p.addLine(to: CGPoint(x: x + r, y: y))
                    p.move(to: CGPoint(x: x, y: y - r)); p.addLine(to: CGPoint(x: x, y: y + r))
                    context.stroke(p, with: .color(.white.opacity(flash)), style: StrokeStyle(lineWidth: 1.3, lineCap: .round))
                }
            }
        }
    }
}

/// Строка под прогрессом: какой сейчас сезон и сколько дней до следующего.
struct SeasonLine: View {
    let season: Season
    let finished: Bool

    var body: some View {
        let days = max(1, season.daysLeft())
        VStack(spacing: 6) {
            Label(t("{0} · ещё {1}", season.title, plural(days, "день", "дня", "дней")), systemImage: season.kind.icon)
                .font(.og(.footnote)).foregroundStyle(.secondary)
                .accessibilityIdentifier("seasonLine")
            if days <= 14 && !finished {
                Text(t("Скоро новый сезон, и мир снова уснёт под снегом. Успейте отогреть ещё место!"))
                    .font(.og(.subheadline)).foregroundStyle(Color.clay)
            }
        }
    }
}

// MARK: - Праздник смены сезона

/// На ночном небе загораются звёзды прошлых сезонов, Огонёк запускает новую звезду,
/// она взлетает и вспыхивает на своём месте.
struct SeasonFinale: View {
    let star: SeasonStar
    let others: [SeasonStar]
    let now: Season
    let close: () -> Void

    @State private var shownAt = Date()

    private let launch = 1.1
    private let flight = 1.5

    private func ease(_ t: Double) -> Double {
        let x = min(max(t, 0), 1)
        return x < 0.5 ? 4 * x * x * x : 1 - pow(-2 * x + 2, 3) / 2
    }

    var body: some View {
        TimelineView(.animation) { timeline in
            let time = timeline.date.timeIntervalSince(shownAt)
            let k = min(max((time - launch) / flight, 0), 1)
            let textIn = min(max((time - launch - flight + 0.2) / 0.8, 0), 1)
            GeometryReader { geo in
                let w = geo.size.width, h = geo.size.height
                let skyH = h * 0.42
                let from = CGPoint(x: w / 2, y: h * 0.36)
                let to = CGPoint(x: star.spot.x * w, y: 28 + star.spot.y * (skyH - 28))
                ZStack {
                    Canvas { context, size in
                        // Мелкие звёзды фона.
                        for i in 0..<60 {
                            let x = (Double(i) * 0.7548).truncatingRemainder(dividingBy: 1) * size.width
                            let y = (Double(i) * 0.5698).truncatingRemainder(dividingBy: 1) * size.height * 0.7
                            let a = (0.25 + 0.25 * sin(time * 1.5 + Double(i))) * min(1, time)
                            let r = 0.7 + Double(i % 3) * 0.4
                            context.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)), with: .color(.white.opacity(a)))
                        }
                        // Звёзды прошлых сезонов загораются по очереди.
                        for (i, s) in others.enumerated() {
                            let a = min(max((time - 0.2 - Double(i) * 0.08) / 0.5, 0), 1)
                            drawSeasonStar(&context, CGPoint(x: s.spot.x * size.width, y: 28 + s.spot.y * (skyH - 28)), s, time, alpha: a)
                        }
                        // Новая звезда: взлёт с хвостом, вспышка, потом светит на своём месте.
                        guard time > launch else { return }
                        func at(_ q: Double) -> CGPoint {
                            let e = ease(q)
                            return CGPoint(x: from.x + (to.x - from.x) * e, y: from.y + (to.y - from.y) * e - sin(q * .pi) * 40)
                        }
                        let p = at(k)
                        if k < 1 {
                            for j in 1...14 {
                                let q = at(max(0, k - Double(j) * 0.018))
                                let r = 5 - Double(j) * 0.3
                                context.fill(Path(ellipseIn: CGRect(x: q.x - r, y: q.y - r, width: r * 2, height: r * 2)),
                                             with: .color(Color(red: 1, green: 0.88, blue: 0.54).opacity(0.6 * (1 - Double(j) / 15))))
                            }
                            context.fill(Path(ellipseIn: CGRect(x: p.x - 5, y: p.y - 5, width: 10, height: 10)), with: .color(.white))
                        } else {
                            let since = time - launch - flight
                            if since < 1.2 {
                                let ring = since / 1.2
                                let r = 14 + ring * 90
                                context.stroke(Path(ellipseIn: CGRect(x: p.x - r, y: p.y - r, width: r * 2, height: r * 2)),
                                               with: .color(Color(red: 1, green: 0.88, blue: 0.54).opacity(0.8 * (1 - ring))),
                                               lineWidth: 3 * (1 - ring) + 1)
                            }
                            let grow = 1 + 0.8 * (1 - min(max(since / 0.6, 0), 1))
                            drawSeasonStar(&context, p, star, time, scale: 1.5 * grow)
                        }
                    }
                    let jump = time > launch - 0.3 && time < launch + 0.2 ? -sin((time - launch + 0.3) / 0.5 * .pi) * 18 : 0
                    Ogonek(mood: .cheer, glow: 0.9)
                        .frame(width: 110, height: 110)
                        .position(x: from.x, y: from.y + 60 + jump)
                }
            }
            .overlay(alignment: .bottom) {
                text
                    .opacity(textIn)
                    .offset(y: (1 - textIn) * 24)
            }
        }
        .background(
            LinearGradient(colors: [Color(red: 0.05, green: 0.08, blue: 0.2), Color(red: 0.15, green: 0.13, blue: 0.29),
                                    Color(red: 0.29, green: 0.17, blue: 0.31)], startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea())
        // Ночное небо тёмное: строку состояния прячем, чтобы тёмные значки не терялись.
        .statusBarHidden(true)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("seasonFinale")
    }

    private var text: some View {
        let old = Season(id: star.season)
        return VStack(spacing: 10) {
            Text(t("Сезон завершён").uppercased())
                .font(.og(.footnote, .semibold)).tracking(1.6)
                .foregroundStyle(.white.opacity(0.6))
            Text(old.title).font(.display(.title)).foregroundStyle(.white)
            HStack(spacing: 10) {
                pill(t("Отогрето мест"), "\u{2066}\(star.places) / \(Place.all.count)\u{2069}")
                pill(t("Освобождено"), star.freed.fileSize)
            }
            Text(star.lit)
                .font(.og(.body, .semibold))
                .foregroundStyle(Color(red: 1, green: 0.88, blue: 0.54))
            Text(now.kind.arrived + " " + t("Мир Огонька снова уснул под снегом — начинается новое путешествие. Каждый сезон добавляет на небо новую звезду."))
                .font(.og(.subheadline))
                .foregroundStyle(.white.opacity(0.85))
            Button(action: close) {
                Label(now.kind.greet, systemImage: now.kind.icon)
                    .font(.og(.headline)).frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent).tint(.coral).controlSize(.large)
            .padding(.top, 4)
            .accessibilityIdentifier("seasonGo")
        }
        .multilineTextAlignment(.center)
        .padding(.horizontal, 28).padding(.bottom, 20)
    }

    private func pill(_ label: String, _ value: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.og(.title3, .bold)).foregroundStyle(.white)
            Text(label).font(.og(.caption)).foregroundStyle(.white.opacity(0.65))
        }
        .padding(.horizontal, 16).padding(.vertical, 8)
        .background(.white.opacity(0.1), in: RoundedRectangle(cornerRadius: 16))
    }
}
