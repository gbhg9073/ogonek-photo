import SwiftUI

/*
 * Огонёк на главном экране, с которым можно играть. Ничего не идёт по сценарию:
 * у каждого касания свой вид искр, трюки выбираются случайно из шестнадцати и не повторяются подряд,
 * пороги серий и перегрева каждый раз другие, иногда выпадает редкая золотая искорка.
 */

private enum Bit { case dot, star, heart, steam, ring, confetti, flake, note, comet, gold, plus }

/// Искра: координаты и скорость в точках от центра Огонька, время в секундах.
private struct Spark {
    var x, y, vx, vy: Double
    let born, life: Double
    let color: Color
    let size: Double
    let kind: Bit
    let gravity: Double
    let spin: Double
}

private enum Trick: CaseIterable {
    case spin, firework, hearts, hide, sneeze, jump, jelly, comet, music, snow, giggle, rainbow, wink, teleport, today, yawn
}

private let goldColor = Color(red: 1, green: 0.79, blue: 0.29)
private let rainbowColors: [Color] = [
    Color(red: 1, green: 0.42, blue: 0.42), Color(red: 1, green: 0.72, blue: 0.3), goldColor,
    Color(red: 0.48, green: 0.83, blue: 0.54), Color(red: 0.44, green: 0.72, blue: 1), Color(red: 0.71, green: 0.55, blue: 1),
]
private let warmColors: [Color] = [.coral, .ember, goldColor, .cream, .white]
private let pastelColors: [Color] = [
    Color(red: 1, green: 0.78, blue: 0.87), Color(red: 0.74, green: 0.88, blue: 1), Color(red: 0.8, green: 0.92, blue: 0.75),
    Color(red: 1, green: 0.95, blue: 0.71), Color(red: 0.89, green: 0.81, blue: 1),
]
private let iceColors: [Color] = [.white, Color(red: 0.81, green: 0.91, blue: 1), Color(red: 0.66, green: 0.84, blue: 1)]
private let lightGold = Color(red: 1, green: 0.88, blue: 0.54)
private let palettes: [[Color]] = [warmColors, rainbowColors, pastelColors, [goldColor, lightGold, .white], warmColors + pastelColors]
private let pink = Color(red: 1, green: 0.42, blue: 0.54)
private let rose = Color(red: 1, green: 0.56, blue: 0.64)

private let milestones: Set<Int> = [10, 50, 100, 250, 500, 1_000, 2_000, 5_000, 10_000, 50_000]

private enum Say {
    static let first = [
        "Ой! Вы меня нашли! Нажимайте ещё — я умею искриться.",
        "Привет! Я щекотки боюсь… но вы нажимайте!",
        "Ого, касание! Давайте поиграем?",
    ]
    static let tickle = [
        "Хи-хи, щекотно!", "Ой, ещё!", "Я сияю!", "Тепло-тепло!", "Мне нравится!", "Ещё разок!", "Ай, искорки!",
        "Вот это да!", "Пых!", "Щекотно-щекотно!", "Вы волшебник?", "Ещё-ещё-ещё!", "Я разгораюсь!", "Ух ты!",
    ]
    static let spin = ["Вжу-у-ух!", "Смотрите, как умею!", "Кружусь!", "Голова кружится… но весело!", "Пируэт!", "Оп-ля!"]
    static let firework = ["Салют в вашу честь!", "Фейерверк!", "Я сияю как солнышко!", "Ура-а-а!", "Бум! Красота!"]
    static let hearts = ["Это вам!", "Сердечки!", "Делюсь теплом!", "Лови-лови!"]
    static let hide = ["Где я? Ищите!", "Спрятался!", "Меня тут нет…"]
    static let peek = ["Ку-ку!", "А вот и я!", "Нашли!"]
    static let sneeze = ["Апчхи!", "А-а-апчхи!", "Пчхи! Искорки в нос попали."]
    static let jump = ["Прыг!", "До облаков!", "Высоко-высоко!", "Хоп!"]
    static let jelly = ["Бр-р-р!", "Дрожу от радости!", "Я как желе!"]
    static let comet = ["Лови комету!", "Загадывайте желание!", "Вжик!"]
    static let music = ["Ля-ля-ля!", "Пою для вас!", "Тра-ля-ля!", "Музыка тепла!"]
    static let snow = ["Снежок растаял!", "Растопил снежинки!", "Пш-ш-ш, снег тает!"]
    static let giggle = ["Хи-хи-хи!", "Ха-ха!", "Хе-хе!"]
    static let rainbow = ["Радуга!", "Смотрите, радуга!", "Семь цветов тепла!"]
    static let wink = ["Подмигиваю!", "Это наш секрет.", "Хорошо выглядите!"]
    static let teleport = ["Я тут! А теперь тут!", "Фокус!", "Раз — и нету!"]
    static let yawn = ["Ох, ночь уже… Ха-а-а-ам.", "Сплю-сплю… Ой, снова касание!", "Ночью я тихонько свечу."]
    static let overheat = ["Ой-ой, я перегрелся! Дайте остыть…", "Пш-ш-ш… Слишком жарко!", "Фух! Тайм-аут!", "Горячо-горячо!"]
    static let cool = ["Фух, остыл. Можно снова!", "Всё, я снова в форме!", "Готов к новым искоркам!", "Остыл. Продолжаем?"]
    static let hug = ["Обнимашки!", "Как тепло с вами!", "Пых-пых, приятно!", "Тёплые объятия!", "Я тоже рад вам!", "Не отпускайте!"]
    static let nudge = "Нажмите на меня!"
}

// MARK: - Плавные величины

/// Величина, которая плавно едет к цели: по кривой или пружинкой.
private final class Channel {
    enum Curve { case ease, linear, spring(damping: Double, stiffness: Double) }

    private var from: Double
    private var to: Double
    private var start = 0.0
    private var duration = 0.0
    private var curve = Curve.ease

    init(_ value: Double) { from = value; to = value }

    func value(_ tm: Double) -> Double {
        let x = tm - start
        if x >= duration { return to }
        switch curve {
        case .linear: return from + (to - from) * x / duration
        case .ease:
            let k = x / duration
            return from + (to - from) * (1 - (1 - k) * (1 - k))
        case .spring(let damping, let stiffness):
            let w = stiffness.squareRoot()
            let wd = w * max(0.05, (1 - damping * damping)).squareRoot()
            return to + (from - to) * exp(-damping * w * x) * cos(wd * x)
        }
    }

    func moving(_ tm: Double) -> Bool { tm - start < duration }

    func animate(_ target: Double, _ seconds: Double, _ curve: Curve = .ease, now tm: Double) {
        from = value(tm)
        to = target
        start = tm
        self.curve = curve
        if case .spring(let damping, let stiffness) = curve {
            duration = log(500) / (damping * stiffness.squareRoot())
        } else {
            duration = seconds
        }
    }

    func spring(_ target: Double, damping: Double, stiffness: Double, now tm: Double) {
        animate(target, 0, .spring(damping: damping, stiffness: stiffness), now: tm)
    }

    func snap(_ v: Double) { from = v; to = v; duration = 0 }
}

// MARK: - Мотор игры

/// Всё состояние игры. Обновляется каждый кадр, пока что-то происходит.
@MainActor
private final class HeroEngine: ObservableObject {
    /// Пока что-то движется, картинка обновляется каждый кадр; в покое - нет.
    @Published var live = false

    var sparks: [Spark] = []
    var heat = 0.0
    var spinAcc = 0.0
    var combo = 0
    var lastTap = -100.0
    var cheerUntil = 0.0
    var overheatUntil = 0.0
    var lastSteam = 0.0
    var rainbowAt = -100.0
    var goldUntil = 0.0
    var bubble: String?
    var bubbleUntil = 0.0
    var nextTrick = Int.random(in: 5...10)
    var heatLimit = Int.random(in: 38...65)
    var palette = palettes.randomElement()!
    var recentTricks: [Trick] = []
    var busyUntil = 0.0
    var wasHot = false
    var lastFrame = 0.0
    let squash = Channel(1), hop = Channel(0), shift = Channel(0), twirl = Channel(0), shrink = Channel(1), wobble = Channel(0)
    /// Счётчик подпрыгивает при каждом касании.
    let pop = Channel(1)
    /// Сдвиг счётчика и фраз вбок, подальше от пальца: палец касается справа - надписи уходят влево.
    let lean = Channel(0)
    private var pending: [(Double, () -> Void)] = []

    nonisolated static func clock() -> Double { Date().timeIntervalSinceReferenceDate }

    func wakeUp() { if !live { live = true } }

    func after(_ seconds: Double, _ action: @escaping () -> Void) {
        pending.append((HeroEngine.clock() + seconds, action))
        wakeUp()
    }

    func say(_ text: String, _ seconds: Double = 2.6) {
        bubble = t(text)
        bubbleUntil = HeroEngine.clock() + seconds
        wakeUp()
    }

    // MARK: Искры

    func spark(_ x: Double, _ y: Double, _ vx: Double, _ vy: Double, life: Double, _ color: Color, size: Double,
               _ kind: Bit, gravity: Double = 160) {
        sparks.append(Spark(x: x, y: y, vx: vx, vy: vy, born: HeroEngine.clock(), life: life, color: color, size: size,
                            kind: kind, gravity: gravity, spin: (Double.random(in: 0..<1) - 0.5) * 720))
        if sparks.count > 260 { sparks.removeFirst(sparks.count - 260) }
        wakeUp()
    }

    func emit(_ n: Int, speed: Double, _ kinds: [Bit], _ colors: [Color], life: Double = 0.9, gravity: Double = 160,
              from: Double = 30, angle: Double = 0, spread: Double = 2 * .pi) {
        for _ in 0..<n {
            let a = angle + (Double.random(in: 0..<1) - 0.5) * spread
            let v = speed * (0.55 + Double.random(in: 0..<0.6))
            spark(cos(a) * from, sin(a) * from, cos(a) * v, sin(a) * v - 40, life: life * (0.7 + Double.random(in: 0..<0.6)),
                  colors.randomElement()!, size: 3 + Double.random(in: 0..<4), kinds.randomElement()!, gravity: gravity)
        }
    }

    func hearts(_ n: Int) {
        for _ in 0..<n {
            spark((Double.random(in: 0..<1) - 0.5) * 60, -20, (Double.random(in: 0..<1) - 0.5) * 60, -70 - Double.random(in: 0..<70),
                  life: 1.6, [pink, .coral, .blush].randomElement()!, size: 7 + Double.random(in: 0..<4), .heart, gravity: -10)
        }
    }

    /// «+1» вылетает над головой Огонька и уплывает вверх, туда, где его не закрывает палец.
    func plusOne(gold: Bool) {
        spark((Double.random(in: 0..<1) - 0.5) * 50, -62, (Double.random(in: 0..<1) - 0.5) * 70, -150 - Double.random(in: 0..<40),
              life: 0.9, gold ? goldColor : palette.randomElement()!, size: 15, .plus, gravity: 90)
    }

    func ring(_ color: Color) { spark(0, 0, 0, 0, life: 0.7, color, size: 4, .ring, gravity: 0) }

    func steam(_ n: Int) {
        for _ in 0..<n {
            spark((Double.random(in: 0..<1) - 0.5) * 50, -30, (Double.random(in: 0..<1) - 0.5) * 30, -60 - Double.random(in: 0..<40),
                  life: 1.4, .white, size: 8 + Double.random(in: 0..<6), .steam, gravity: -5)
        }
    }

    /// Искры обычного касания: каждый раз немного другие.
    func tapBurst() {
        let n = 5 + min(combo, 24) / 2 + Int.random(in: 0..<4)
        let speed = 150 + heat * 110
        switch Int.random(in: 0..<10) {
        case 0, 1: emit(n, speed: speed, [.star], palette)
        case 2: emit(n, speed: speed * 0.8, [.confetti], rainbowColors + pastelColors, life: 1.2, gravity: 220)
        case 3: emit(n, speed: speed * 0.6, [.dot], palette, life: 1.1, gravity: -60) // угольки летят вверх
        case 4: emit(n / 2 + 2, speed: speed, [.flake], iceColors, life: 1, gravity: 80)
        default: emit(n, speed: speed, [.dot, .star, .dot], palette)
        }
        if Int.random(in: 0..<6) == 0 { hearts(1) }
    }

    func firework() {
        let colors = [rainbowColors, pastelColors, [goldColor, .white, lightGold], warmColors].randomElement()!
        ring(colors.randomElement()!)
        emit(50, speed: 300, [.star, .dot, .confetti], colors, life: 1.3, gravity: 120)
        after(0.2 + Double.random(in: 0..<0.2)) { [self] in
            ring(colors.randomElement()!)
            emit(30, speed: 220, [.star], colors, life: 1.1)
        }
    }

    // MARK: Кадр

    /// Сдвигает искры, остужает Огонька и выполняет отложенные шаги трюков.
    func step(_ tm: Double) {
        let dt = min(max(tm - lastFrame, 0), 0.1)
        lastFrame = tm
        for i in sparks.indices {
            sparks[i].vy += sparks[i].gravity * dt
            sparks[i].x += sparks[i].vx * dt
            sparks[i].y += sparks[i].vy * dt
        }
        sparks.removeAll { tm - $0.born > $0.life }
        let due = pending.filter { $0.0 <= tm }
        pending.removeAll { $0.0 <= tm }
        for (_, action) in due { action() }

        let hot = tm < overheatUntil
        if hot && tm - lastSteam > 0.14 { lastSteam = tm; steam(1) }
        if wasHot && !hot {
            heat = 0
            combo = 0
            heatLimit = Int.random(in: 38...65)
            nextTrick = Int.random(in: 5...10)
            say(Say.cool.randomElement()!)
        }
        wasHot = hot
        if !hot && tm - lastTap > 0.5 { heat = max(0, heat - dt * 0.45) }
        if !hot && tm - lastTap > 1.5 && combo > 0 { combo = 0; nextTrick = Int.random(in: 5...10) }
        spinAcc = (spinAcc + dt * (hot ? 520 : heat * 260)).truncatingRemainder(dividingBy: 360)
        if bubble != nil && tm > bubbleUntil { bubble = nil }

        // Всё затихло: перестаём перерисовывать каждый кадр. Проверяем ещё раз перед остановкой:
        // между кадром и остановкой могло прийти новое касание.
        if live && quiet(tm) { Task { if self.quiet(HeroEngine.clock()) { self.live = false } } }
    }

    private func quiet(_ tm: Double) -> Bool {
        let channels = [squash, hop, shift, twirl, shrink, wobble, lean]
        return sparks.isEmpty && pending.isEmpty && heat == 0 && tm >= overheatUntil && bubble == nil
            && tm - lastTap > 2.6 && tm > goldUntil && tm - rainbowAt > 2.3 && tm > cheerUntil
            && !channels.contains { $0.moving(tm) }
    }
}

// MARK: - Огонёк, которого можно гладить

/// Счёт касаний за сегодня и золотые искорки.
private enum Stats {
    private static var today: Int {
        let c = Calendar.current
        return c.component(.year, from: Date()) * 1000 + (c.ordinality(of: .day, in: .year, for: Date()) ?? 0)
    }

    static var day: Int {
        UserDefaults.standard.integer(forKey: "heroDay") == today ? UserDefaults.standard.integer(forKey: "heroToday") : 0
    }

    static func tap() {
        let next = day + 1
        UserDefaults.standard.set(today, forKey: "heroDay")
        UserDefaults.standard.set(next, forKey: "heroToday")
    }

    static func addGold() -> Int {
        let n = UserDefaults.standard.integer(forKey: "heroGold") + 1
        UserDefaults.standard.set(n, forKey: "heroGold")
        return n
    }
}

struct PlayfulOgonek: View {
    var glow: Double
    var enabled = true

    @EnvironmentObject private var buddy: Buddy
    @AppStorage("heroTaps") private var taps = 0
    @StateObject private var e = HeroEngine()
    @Environment(\.colorScheme) private var scheme

    private func buzz(_ style: UIImpactFeedbackGenerator.FeedbackStyle) {
        UIImpactFeedbackGenerator(style: style).impactOccurred()
    }

    var body: some View {
        TimelineView(.animation(paused: !e.live)) { timeline in
            let tm = timeline.date.timeIntervalSinceReferenceDate
            let _ = e.live ? e.step(tm) : ()
            content(tm)
        }
        .task {
            // Кто ещё ни разу не трогал Огонька, тому он сам подпрыгивает и подсказывает.
            var nudged = false
            while taps == 0 && !Task.isCancelled {
                try? await Task.sleep(for: .seconds(6))
                guard taps == 0, !Task.isCancelled else { break }
                let now = HeroEngine.clock()
                e.hop.animate(-18, 0.16, now: now)
                e.after(0.16) { e.hop.spring(0, damping: 0.35, stiffness: 400, now: HeroEngine.clock()) }
                if !nudged { nudged = true; e.say(Say.nudge, 2.5) }
            }
        }
    }

    @ViewBuilder
    private func content(_ tm: Double) -> some View {
        let hot = tm < e.overheatUntil
        let mood: Ogonek.Mood = hot ? .busy : tm < e.cheerUntil ? .cheer : .happy
        let h = min(e.heat, 1.6)
        let grow = 1 + 0.04 * h
        let s = e.squash.value(tm) * grow * e.shrink.value(tm)
        let sy = (2 - e.squash.value(tm)) * grow * e.shrink.value(tm)

        Ogonek(mood: mood, glow: min(1, glow + 0.4 * min(e.heat, 1)), turn: e.spinAcc, boost: 7 * h)
            .scaleEffect(x: max(0.001, s), y: max(0.001, sy))
            .rotationEffect(.degrees(e.twirl.value(tm) + e.wobble.value(tm)))
            .offset(x: e.shift.value(tm), y: e.hop.value(tm))
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background {
                // Ореол, радуга и искры рисуются и за пределами Огонька, но места в раскладке не занимают.
                Canvas { context, size in
                    let c = CGPoint(x: size.width / 2, y: size.height / 2)
                    drawHalo(&context, c, tm, hot: hot)
                    let age = (tm - e.rainbowAt) / 2.2
                    if age >= 0 && age <= 1 { drawRainbow(&context, c, age) }
                    for spark in e.sparks { drawSpark(&context, spark, c, tm) }
                }
                .frame(width: 420, height: 420)
                .allowsHitTesting(false)
            }
            .contentShape(Circle())
            .onTapGesture(coordinateSpace: .local) { p in if enabled { tap(at: p.x) } }
            .onLongPressGesture(minimumDuration: 0.5) { if enabled { hug() } }
            .accessibilityElement()
            .accessibilityLabel(t("Огонёк. Нажмите, чтобы он засиял"))
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { tap(at: nil) }
            .accessibilityIdentifier("heroOgonek")
            // Надписи висят над Огоньком: нулевая точка у его макушки, низ надписей - над ней.
            // (alignmentGuide здесь SwiftUI игнорировал, и надписи ложились прямо на голову.)
            .overlay(alignment: .top) {
                Color.clear.frame(width: 0, height: 0)
                    .overlay(alignment: .bottom) { header(tm) }
                    .offset(y: -30)
            }
    }

    /// Счётчик и фразы стоят высоко над Огоньком, а не рядом с ним: палец их не закрывает.
    @ViewBuilder
    private func header(_ tm: Double) -> some View {
        let since = tm - e.lastTap
        // -heroHold YES (только для тестов): счётчик не гаснет, чтобы тест успел измерить, где он стоит.
        let hold = UserDefaults.standard.bool(forKey: "heroHold")
        let showCount = taps > 0 && (since < 2.5 || hold)
        if showCount || e.bubble != nil {
            VStack(spacing: 6) {
                if showCount {
                    let p = e.pop.value(tm)
                    HStack(spacing: 6) {
                        Text("✦ \(taps.formatted())").font(.og(.title3, .bold))
                        if e.combo >= 3 {
                            Text("×\(e.combo)").font(.og(.subheadline, .semibold)).opacity(0.85)
                        }
                    }
                    .foregroundStyle(.white)
                    .padding(.horizontal, 14).padding(.vertical, 5)
                    .background(
                        LinearGradient(colors: tm < e.goldUntil ? [Color(red: 1, green: 0.7, blue: 0), Color(red: 0.85, green: 0.64, blue: 0)]
                                       : [.coral, .ember], startPoint: .leading, endPoint: .trailing),
                        in: Capsule())
                    .shadow(color: .black.opacity(0.18), radius: 4, y: 2)
                    .fixedSize()
                    .scaleEffect(p)
                    .opacity(since < 1.8 || hold ? 1 : max(0, 1 - (since - 1.8) / 0.7))
                    .accessibilityIdentifier("heroCount")
                }
                if let text = e.bubble {
                    VStack(spacing: 0) {
                        MaxWidth(width: 230) {
                            Text(text).font(.og(.body, .medium)).multilineTextAlignment(.center)
                                .fixedSize(horizontal: false, vertical: true)
                                .modifier(Bubble())
                        }
                        // Хвостик облачка смотрит вниз, на Огонька.
                        BubbleTail()
                            .fill(scheme == .dark ? Color(red: 0.24, green: 0.22, blue: 0.2) : Color.card)
                            .overlay(BubbleTail(open: true).stroke(Color.coral.opacity(0.55), lineWidth: 1.5))
                            .frame(width: 18, height: 9)
                            // Облачко отъезжает вбок, а хвостик тянется обратно к Огоньку.
                            .offset(x: -0.35 * e.lean.value(tm), y: -1.5)
                    }
                    .accessibilityIdentifier("heroBubble")
                }
            }
            .fixedSize()
            // Высоко над макушкой (около 2 см от пальца) и вбок от него: большой палец на большом экране
            // закрывает не только точку касания, но и всё, что прямо над ней.
            .offset(x: e.lean.value(tm))
            .allowsHitTesting(false)
        }
    }

    // MARK: Касания

    /// x - где коснулся палец (в точках внутри Огонька), nil - касание из VoiceOver.
    private func tap(at x: CGFloat?) {
        buddy.playing()
        let tm = HeroEngine.clock()
        e.wakeUp()
        if tm < e.overheatUntil { e.steam(3); return }
        if tm < e.busyUntil { return }
        e.combo = tm - e.lastTap < 0.8 ? e.combo + 1 : 1
        if e.combo == 1 {
            e.palette = palettes.randomElement()!
            // Сторону выбираем в начале серии и держим всю серию, чтобы надписи не прыгали туда-сюда.
            // Касание правее середины - палец правой руки, надписи уходят влево; и наоборот.
            if let x { e.lean.spring(x > 70 ? -70 : 70, damping: 0.75, stiffness: 160, now: tm) }
        }
        e.lastTap = tm
        taps += 1
        let total = taps
        Stats.tap()
        e.heat = min(1.6, e.heat + 0.06 + Double.random(in: 0..<0.05))
        e.cheerUntil = tm + 0.45
        e.squash.snap(0.8 + Double.random(in: 0..<0.08))
        e.squash.spring(1, damping: 0.3, stiffness: 700, now: tm)
        e.hop.animate(-8 - 8 * min(e.heat, 1) - Double.random(in: 0..<6), 0.09, now: tm)
        e.after(0.09) { e.hop.spring(0, damping: 0.4, stiffness: 500, now: HeroEngine.clock()) }
        e.tapBurst()
        e.plusOne(gold: tm < e.goldUntil)
        e.pop.snap(1.22)
        e.pop.spring(1, damping: 0.45, stiffness: 600, now: tm)
        buzz(.light)

        if total == 1 {
            e.say(Say.first.randomElement()!, 3.5)
        } else if milestones.contains(total) {
            e.firework()
            e.say(t("Уже {0}! Спасибо за тепло!", plural(total, "касание", "касания", "касаний")), 3.2)
            buzz(.heavy)
        } else if Int.random(in: 0..<120) == 0 {
            jackpot(tm)
        } else if e.combo >= e.heatLimit || (e.combo > 30 && e.heat >= 1.55 && Int.random(in: 0..<8) == 0) {
            e.overheatUntil = tm + 2.6 + Double.random(in: 0..<1.2)
            e.say(Say.overheat.randomElement()!, 3)
            e.steam(8)
            buzz(.heavy)
        } else if e.combo >= e.nextTrick || Int.random(in: 0..<25) == 0 {
            randomTrick(tm)
            e.nextTrick = e.combo + Int.random(in: 6...14)
        } else if e.bubble == nil && e.combo > 2 && Int.random(in: 0..<7) == 0 {
            e.say(Say.tickle.randomElement()!, 1.8)
        }
    }

    private func hug() {
        buddy.playing()
        let tm = HeroEngine.clock()
        if tm < e.overheatUntil || tm < e.busyUntil { return }
        e.cheerUntil = tm + 1.5
        e.hearts(7 + Int.random(in: 0..<6))
        e.ring(rose)
        e.say(Say.hug.randomElement()!)
        buzz(.heavy)
        e.squash.animate(1.15, 0.22, now: tm)
        e.after(0.22) { e.squash.spring(1, damping: 0.35, stiffness: 300, now: HeroEngine.clock()) }
    }

    private func jackpot(_ tm: Double) {
        let n = Stats.addGold()
        e.goldUntil = tm + 2.5
        e.ring(goldColor)
        e.emit(60, speed: 320, [.gold, .star], [goldColor, lightGold, .white], life: 1.6, gravity: 140)
        e.say(n == 1 ? t("Золотая искорка! Такое бывает очень редко.") : t("Золотая искорка! Это уже {0}-я.", n), 3.2)
        buzz(.heavy)
    }

    private func randomTrick(_ tm: Double) {
        let hour = Calendar.current.component(.hour, from: Date())
        let night = hour >= 22 || hour < 6
        let pool = Trick.allCases.filter {
            !e.recentTricks.contains($0) && ($0 != .yawn || night) && ($0 != .today || Stats.day >= 10)
        }
        // Яркие трюки чаще, тихие реже.
        let weights = pool.map { trick -> Int in
            switch trick {
            case .firework, .spin, .jump, .hide, .sneeze: 3
            case .today, .wink, .yawn: 1
            default: 2
            }
        }
        var r = Int.random(in: 0..<weights.reduce(0, +))
        for (i, trick) in pool.enumerated() {
            r -= weights[i]
            if r < 0 { perform(trick, tm); return }
        }
    }

    private func perform(_ trick: Trick, _ tm: Double) {
        let e = self.e
        let now = { HeroEngine.clock() }
        e.cheerUntil = tm + 0.9
        switch trick {
        case .spin:
            e.say(Say.spin.randomElement()!)
            let turns: Double = Bool.random() ? 360 : 720
            let dir: Double = Bool.random() ? 1 : -1
            e.twirl.animate(e.twirl.value(tm) + turns * dir, turns > 400 ? 1.1 : 0.75, now: tm)
            e.emit(14, speed: 200, [.star], e.palette)
        case .firework:
            e.say(Say.firework.randomElement()!)
            e.firework()
        case .hearts:
            e.say(Say.hearts.randomElement()!)
            e.hearts(10)
            e.ring(rose)
        case .hide:
            e.say(Say.hide.randomElement()!, 1.4)
            e.busyUntil = tm + 1.8
            e.shrink.animate(0.15, 0.26, now: tm)
            e.hop.animate(46, 0.26, now: tm)
            e.after(0.26 + 0.9 + Double.random(in: 0..<0.5)) {
                e.shrink.spring(1, damping: 0.4, stiffness: 380, now: now())
                e.hop.spring(0, damping: 0.4, stiffness: 380, now: now())
                e.say(Say.peek.randomElement()!)
                e.emit(16, speed: 220, [.star, .dot], e.palette)
            }
        case .sneeze:
            e.say(Say.sneeze.randomElement()!)
            let side: Double = Bool.random() ? 0 : .pi
            e.squash.animate(1.2, 0.26, now: tm)
            e.after(0.26) {
                e.squash.snap(0.75)
                e.emit(36, speed: 340, [.dot, .star], e.palette, gravity: 90, angle: side, spread: 1.1)
                e.squash.spring(1, damping: 0.3, stiffness: 500, now: now())
            }
        case .jump:
            e.say(Say.jump.randomElement()!)
            e.hop.animate(-70 - Double.random(in: 0..<25), 0.26, now: tm)
            e.after(0.26) {
                e.emit(10, speed: 90, [.star], e.palette, life: 0.7, gravity: 300)
                e.hop.spring(0, damping: 0.35, stiffness: 260, now: now())
            }
        case .jelly:
            e.say(Say.jelly.randomElement()!)
            for k in 0..<6 {
                e.after(Double(k) * 0.07) {
                    e.wobble.animate(k % 2 == 0 ? 14 - Double(k) * 2 : -14 + Double(k) * 2, 0.07, now: now())
                }
            }
            e.after(0.42) { e.wobble.animate(0, 0.08, now: now()) }
        case .comet:
            e.say(Say.comet.randomElement()!)
            let dir: Double = Bool.random() ? 1 : -1
            e.spark(0, -20, dir * (180 + Double.random(in: 0..<120)), -330, life: 1.6, goldColor, size: 7, .comet, gravity: 260)
        case .music:
            e.say(Say.music.randomElement()!)
            for k in 0..<6 {
                e.after(Double(k) * 0.16) {
                    e.spark((Double.random(in: 0..<1) - 0.5) * 40, -40, (Double.random(in: 0..<1) - 0.5) * 70, -80, life: 1.5,
                            (e.palette + [.ember]).randomElement()!, size: 7, .note, gravity: -15)
                    e.wobble.animate(k % 2 == 0 ? 6 : -6, 0.12, now: now())
                }
            }
            e.after(0.96) { e.wobble.animate(0, 0.12, now: now()) }
        case .snow:
            e.say(Say.snow.randomElement()!)
            e.emit(26, speed: 230, [.flake], iceColors, life: 1.3, gravity: 60)
            e.after(0.45) {
                e.emit(14, speed: 60, [.dot], [Color(red: 0.55, green: 0.78, blue: 1)], life: 0.9, gravity: 420)
            }
        case .giggle:
            e.say(Say.giggle.randomElement()!)
            for k in 0..<3 {
                e.after(Double(k) * 0.17) { e.hop.animate(-14, 0.08, now: now()) }
                e.after(Double(k) * 0.17 + 0.08) { e.hop.animate(0, 0.09, now: now()) }
            }
        case .rainbow:
            e.say(Say.rainbow.randomElement()!)
            e.rainbowAt = tm
        case .wink:
            e.say(Say.wink.randomElement()!)
            e.spark(14, -10, 30, -40, life: 0.9, .white, size: 9, .star, gravity: 0)
        case .teleport:
            e.say(Say.teleport.randomElement()!, 2.2)
            e.busyUntil = tm + 1.4
            let to = (Bool.random() ? 1.0 : -1.0) * (70 + Double.random(in: 0..<30))
            e.shrink.animate(0, 0.16, now: tm)
            e.after(0.16) {
                e.shift.snap(to)
                e.emit(10, speed: 150, [.star], e.palette, from: 0)
                e.shrink.spring(1, damping: 0.5, stiffness: 500, now: now())
            }
            e.after(1.1) { e.shrink.animate(0, 0.16, now: now()) }
            e.after(1.26) {
                e.shift.snap(0)
                e.shrink.spring(1, damping: 0.5, stiffness: 500, now: now())
            }
        case .today:
            let day = Stats.day
            e.say([
                t("Сегодня вы нажали на меня {0}!", plural(day, "раз", "раза", "раз")),
                t("Сегодняшний счёт: {0}. Неплохо!", day.formatted()),
                t("Всего касаний: {0}. Я всё считаю!", taps.formatted()),
            ].randomElement()!, 3)
        case .yawn:
            e.say(Say.yawn.randomElement()!, 3)
            e.cheerUntil = 0
            e.squash.animate(0.9, 0.5, now: tm)
            e.after(0.5) { e.squash.animate(1, 0.5, now: now()) }
        }
        e.recentTricks.append(trick)
        if e.recentTricks.count > 3 { e.recentTricks.removeFirst() }
    }

    // MARK: Рисование

    private func drawHalo(_ context: inout GraphicsContext, _ c: CGPoint, _ tm: Double, hot: Bool) {
        let h = min(e.heat, 1.6)
        let golden = tm < e.goldUntil
        guard h > 0.02 || hot || golden else { return }
        let r = 150 * (0.55 + 0.35 * h + (golden ? 0.3 : 0))
        let tone = hot ? Color(red: 1, green: 0.48, blue: 0.24) : golden ? Color(red: 1, green: 0.84, blue: 0.29) : goldColor
        let alpha = 0.55 * min(1, h + (hot || golden ? 0.6 : 0))
        context.fill(Path(ellipseIn: CGRect(x: c.x - r, y: c.y - r, width: r * 2, height: r * 2)),
                     with: .radialGradient(Gradient(colors: [tone.opacity(alpha), tone.opacity(0)]),
                                           center: c, startRadius: 0, endRadius: r))
    }

    private func drawRainbow(_ context: inout GraphicsContext, _ c: CGPoint, _ age: Double) {
        let grow = min(1, age * 3)
        let fade = age < 0.7 ? 1 : 1 - (age - 0.7) / 0.3
        for (i, color) in rainbowColors.reversed().enumerated() {
            let r = 95 + Double(i) * 7
            var arc = Path()
            arc.addArc(center: CGPoint(x: c.x, y: c.y + 20), radius: r, startAngle: .degrees(180),
                       endAngle: .degrees(180 + 180 * grow), clockwise: false)
            context.stroke(arc, with: .color(color.opacity(0.75 * fade)), style: StrokeStyle(lineWidth: 6, lineCap: .round))
        }
    }

    private func drawSpark(_ context: inout GraphicsContext, _ s: Spark, _ c: CGPoint, _ tm: Double) {
        let age = (tm - s.born) / s.life
        guard age >= 0 && age <= 1 else { return }
        let p = CGPoint(x: c.x + s.x, y: c.y + s.y)
        let fade = 1 - age
        switch s.kind {
        case .dot:
            let r = s.size * 0.6 * (0.5 + fade * 0.5)
            context.fill(circle(p, r), with: .color(s.color.opacity(fade)))
        case .star, .gold:
            let r = s.size * (s.kind == .gold ? 1.8 : 1.3) * (0.4 + 0.6 * fade)
            var g = context
            g.translateBy(x: p.x, y: p.y)
            g.rotate(by: .degrees(age * 180))
            g.fill(sparkle(r), with: .color(s.color.opacity(fade)))
            if s.kind == .gold { g.fill(circle(.zero, r * 0.25), with: .color(.white.opacity(fade * 0.8))) }
        case .heart:
            context.fill(heart(p, s.size * (0.8 + 0.4 * age)), with: .color(s.color.opacity(min(1, fade * 1.5))))
        case .steam:
            context.fill(circle(p, s.size * (0.6 + age * 1.4)), with: .color(.white.opacity(0.45 * fade)))
        case .ring:
            let r = 40 + age * 120
            context.stroke(circle(c, r), with: .color(s.color.opacity(0.8 * fade)), lineWidth: 4 * fade + 1)
        case .confetti:
            var g = context
            g.translateBy(x: p.x, y: p.y)
            g.rotate(by: .degrees(s.spin * age))
            let w = s.size * 1.6
            g.fill(Path(CGRect(x: -w / 2, y: -w / 4, width: w, height: w / 2)), with: .color(s.color.opacity(fade)))
        case .flake:
            let r = s.size * 1.4
            var g = context
            g.translateBy(x: p.x, y: p.y)
            g.rotate(by: .degrees(s.spin * age))
            for i in 0..<3 {
                var line = g
                line.rotate(by: .degrees(Double(i) * 60))
                var path = Path()
                path.move(to: CGPoint(x: -r, y: 0))
                path.addLine(to: CGPoint(x: r, y: 0))
                line.stroke(path, with: .color(s.color.opacity(fade)), style: StrokeStyle(lineWidth: 1.6, lineCap: .round))
            }
        case .note:
            let r = s.size * 0.55
            let color = s.color.opacity(min(1, fade * 1.4))
            context.fill(Path(ellipseIn: CGRect(x: p.x - r * 1.2, y: p.y - r * 0.8, width: r * 2.2, height: r * 1.6)), with: .color(color))
            var stem = Path()
            stem.move(to: CGPoint(x: p.x + r, y: p.y))
            stem.addLine(to: CGPoint(x: p.x + r, y: p.y - r * 4))
            stem.addLine(to: CGPoint(x: p.x + r * 2.6, y: p.y - r * 3))
            context.stroke(stem, with: .color(color), style: StrokeStyle(lineWidth: 1.8, lineCap: .round))
        case .plus:
            let alpha = age < 0.6 ? 1 : 1 - (age - 0.6) / 0.4
            var g = context
            g.opacity = alpha
            g.draw(Text("+1").font(.system(size: s.size * (1 + 0.25 * fade), weight: .bold, design: .rounded)).foregroundColor(s.color),
                   at: p)
        case .comet:
            // Хвост тянется против движения.
            let a = atan2(s.vy, s.vx)
            for i in 1...10 {
                let q = CGPoint(x: p.x - cos(a) * Double(i) * 6, y: p.y - sin(a) * Double(i) * 6)
                context.fill(circle(q, s.size * (1 - Double(i) / 12)),
                             with: .color(s.color.opacity(fade * (1 - Double(i) / 11) * 0.8)))
            }
            context.fill(circle(p, s.size * 0.7), with: .color(.white.opacity(fade)))
            var g = context
            g.translateBy(x: p.x, y: p.y)
            g.rotate(by: .degrees(age * 360))
            g.fill(sparkle(s.size * 2), with: .color(goldColor.opacity(fade)))
        }
    }

    private func circle(_ p: CGPoint, _ r: Double) -> Path {
        Path(ellipseIn: CGRect(x: p.x - r, y: p.y - r, width: r * 2, height: r * 2))
    }

    /// Четырёхлучевая звёздочка-блёстка вокруг нуля.
    private func sparkle(_ r: Double) -> Path {
        let i = r * 0.28 * 0.3
        var path = Path()
        path.move(to: CGPoint(x: 0, y: -r))
        path.addQuadCurve(to: CGPoint(x: r, y: 0), control: CGPoint(x: i, y: -i))
        path.addQuadCurve(to: CGPoint(x: 0, y: r), control: CGPoint(x: i, y: i))
        path.addQuadCurve(to: CGPoint(x: -r, y: 0), control: CGPoint(x: -i, y: i))
        path.addQuadCurve(to: CGPoint(x: 0, y: -r), control: CGPoint(x: -i, y: -i))
        path.closeSubpath()
        return path
    }

    private func heart(_ p: CGPoint, _ r: Double) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: p.x, y: p.y + r * 0.9))
        path.addCurve(to: CGPoint(x: p.x, y: p.y - r * 0.45),
                      control1: CGPoint(x: p.x - r * 1.6, y: p.y - r * 0.2), control2: CGPoint(x: p.x - r * 0.7, y: p.y - r * 1.4))
        path.addCurve(to: CGPoint(x: p.x, y: p.y + r * 0.9),
                      control1: CGPoint(x: p.x + r * 0.7, y: p.y - r * 1.4), control2: CGPoint(x: p.x + r * 1.6, y: p.y - r * 0.2))
        path.closeSubpath()
        return path
    }
}

/// Треугольный хвостик облачка. open — только две боковые стороны (для обводки).
struct BubbleTail: Shape {
    var open = false

    func path(in r: CGRect) -> Path {
        var p = Path()
        p.move(to: CGPoint(x: r.minX, y: r.minY))
        p.addLine(to: CGPoint(x: r.midX, y: r.maxY))
        p.addLine(to: CGPoint(x: r.maxX, y: r.minY))
        if !open { p.closeSubpath() }
        return p
    }
}
