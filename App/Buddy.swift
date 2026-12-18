import SwiftUI

/// Повод заглянуть.
enum Moment { case greet, idle, swiping, keeping, marking, done, freed, long, tapped }

/// Как Огонёк появляется: выглядывает слева, справа, снизу, пробегает или выпрыгивает в углу.
enum Move: CaseIterable { case peekLeft, peekRight, peekBottom, run, pop }

struct Visit: Equatable {
    let id: Int
    let move: Move
    var text: String?
    var mood: Ogonek.Mood
    /// Случайное место вдоль края, от 0 до 1.
    let at: Double
}

/// Огонёк-компаньон. Появляется иногда и по делу, говорит доброе слово и уходит сам.
/// Не закрывает кнопки надолго; можно уложить спать на час или выключить совсем.
@MainActor
final class Buddy: ObservableObject {
    @Published private(set) var enabled: Bool
    @Published private(set) var sleepUntil: Date
    @Published private(set) var visit: Visit?
    /// Открыто маленькое меню после касания.
    @Published private(set) var menu = false
    /// Сейчас открыт экран со свайпами: там Огонёк выглядывает только сбоку.
    @Published var onSwipeScreen = false

    /// До какого момента Огонёк остаётся на экране: каждое новое слово продлевает время.
    private(set) var until = Date.distantPast
    /// Программа на экране (а не в фоне).
    var foreground = true
    /// Какие появления подходят текущему экрану.
    var allowed: [Move] = Move.allCases

    private let defaults = UserDefaults.standard
    private var playingUntil = Date.distantPast
    private var lastVisit = Date.distantPast
    private let started = Date()
    private var greeted = false
    private var restAdvised = false
    private var swipes = 0
    private var keepStreak = 0
    private var markStreak = 0
    private var counter = 0
    private var recent: [String]
    /// Для проверок: держать Огонька на экране дольше.
    private let testHold: Double

    init() {
        // На сборочном сервере экран открывается сразу (-screen): Огонёк не должен закрывать кнопки тестам.
        let store = UserDefaults.standard
        let testing = store.string(forKey: "screen") != nil
        let call = store.bool(forKey: "buddy")
        enabled = (store.object(forKey: "buddyOn") as? Bool ?? true) && (!testing || call)
        sleepUntil = Date(timeIntervalSince1970: store.double(forKey: "buddySleep"))
        recent = (store.string(forKey: "buddyRecent") ?? "").split(separator: "\n").map(String.init)
        testHold = call ? 60 : 0
        if call {
            Task { [weak self] in
                try? await Task.sleep(for: .seconds(3))
                self?.moment(.greet, force: true)
            }
        }
    }

    var awake: Bool { enabled && Date() >= sleepUntil }
    var sleeping: Bool { enabled && Date() < sleepUntil }

    func changeEnabled(_ on: Bool) {
        enabled = on
        sleepUntil = .distantPast
        defaults.set(on, forKey: "buddyOn")
        defaults.set(0, forKey: "buddySleep")
        if !on { visit = nil; menu = false }
    }

    func sleepHour() {
        sleepUntil = Date().addingTimeInterval(3600)
        defaults.set(sleepUntil.timeIntervalSince1970, forKey: "buddySleep")
        say(t("Хорошо, посплю часок. Зовите, если что!"), .sleepy, force: true, ignoreSleep: true)
    }

    func turnOff() {
        say(t("Ладно, не буду мешать. Включить меня можно в настройках."), .sleepy, force: true, ignoreSleep: true)
        enabled = false
        defaults.set(false, forKey: "buddyOn")
    }

    func wake() {
        sleepUntil = .distantPast
        defaults.set(0, forKey: "buddySleep")
    }

    /// Пока с Огоньком на главном экране играют, гуляющий Огонёк не выходит.
    func playing() { playingUntil = Date().addingTimeInterval(20) }

    /// Касание по Огоньку: он отвечает и предлагает отдохнуть.
    func tapped() {
        guard var v = visit else { return }
        menu = true
        v.text = pick(Phrases.tapped)
        v.mood = .cheer
        visit = v
        until = Date().addingTimeInterval(20)
    }

    func another() {
        guard var v = visit else { return }
        menu = false
        let text = pick(Phrases.idle + Phrases.seasonal())
        v.text = text
        visit = v
        hold(text)
    }

    func closeMenu() { menu = false }

    /// Отсчёт времени на чтение начинается, когда Огонёк уже показался.
    func restart() { if !menu { hold(visit?.text) } }

    func dismiss() { menu = false; visit = nil }

    func finished(_ id: Int) {
        if visit?.id == id { visit = nil; menu = false }
    }

    private func hold(_ text: String?) {
        let seconds = testHold > 0 ? testHold : text == nil ? 3 : min(9, 3.5 + Double(text!.count) * 0.065)
        until = Date().addingTimeInterval(seconds)
    }

    // MARK: Поводы

    func onSwipe(delete: Bool) {
        swipes += 1
        if delete { markStreak += 1; keepStreak = 0 } else { keepStreak += 1; markStreak = 0 }
        if keepStreak == 12 { moment(.keeping) }
        else if markStreak == 15 { moment(.marking) }
        else if swipes % 35 == 0 { moment(.swiping) }
    }

    /// Чуть позже, чтобы не мешать окну, которое ещё закрывается.
    func later(_ m: Moment, after seconds: Double) {
        Task { [weak self] in
            try? await Task.sleep(for: .seconds(seconds))
            self?.moment(m, force: true)
        }
    }

    /// Тихий таймер: раз в пару минут.
    func idle() {
        let minutes = Date().timeIntervalSince(started) / 60
        if !greeted { greeted = true; moment(.greet) }
        else if minutes >= 15 && !restAdvised { restAdvised = true; moment(.long) }
        else if onSwipeScreen && Bool.random() { moment(.swiping) }
        else { moment(.idle) }
    }

    func moment(_ m: Moment, force: Bool = false) {
        if !force && Date().timeIntervalSince(lastVisit) < 25 { return }
        // Иногда Огонёк просто выглядывает молча и машет лучиками.
        let silent = m == .idle && Double.random(in: 0..<1) < 0.15
        let text = silent ? nil : pick(Phrases.forMoment(m))
        let mood: Ogonek.Mood = [.done, .freed, .keeping].contains(m) ? .cheer : .happy
        say(text, mood, force: force)
    }

    private func say(_ text: String?, _ mood: Ogonek.Mood, force: Bool, ignoreSleep: Bool = false) {
        guard foreground, ignoreSleep || awake else { return }
        if !ignoreSleep && Date() < playingUntil { return }
        if visit != nil && !force { return }
        // Если Огонёк уже на экране, он не убегает, а просто говорит новое.
        if var current = visit {
            current.text = text
            current.mood = mood
            visit = current
            menu = false
            hold(text)
            return
        }
        lastVisit = Date()
        let moves = allowed.isEmpty ? [.peekLeft, .peekRight] : allowed
        counter += 1
        visit = Visit(id: counter, move: moves.randomElement()!, text: text, mood: mood, at: .random(in: 0..<1))
        hold(text)
    }

    /// Случайная фраза, которой не было среди последних сорока.
    private func pick(_ list: [String]) -> String {
        let fresh = list.filter { !recent.contains($0) }
        let text = (fresh.isEmpty ? list : fresh).randomElement() ?? ""
        recent.append(text)
        if recent.count > 40 { recent.removeFirst(recent.count - 40) }
        defaults.set(recent.joined(separator: "\n"), forKey: "buddyRecent")
        return t(text)
    }
}

// MARK: - Что говорит Огонёк

enum Phrases {
    static let idle = [
        "Как хорошо, что вы заглянули!",
        "Я тут, рядом. Если что, зовите.",
        "Тёплого вам дня!",
        "Каждое лишнее фото как маленькая снежинка. Растопим?",
        "У вас красивые фотографии.",
        "Не спешите. Порядок любит спокойствие.",
        "Хотите, погрею вам ладошки?",
        "Знаете, что я люблю? Когда тепло и уютно.",
        "Можно я посижу тут немножко?",
        "Иногда одной хорошей фотографии достаточно.",
        "Улыбнитесь! От улыбки становится теплее.",
        "Без вашего «да» я ничего не удаляю. Честно.",
        "Удалённое ещё 30 дней можно вернуть. Я присмотрю.",
        "Пусть в телефоне будет место для новых радостей.",
        "Давайте сделаем ещё чуть-чуть и отдохнём.",
        "Порядок в телефоне, порядок в голове.",
        "Я сегодня особенно тёплый.",
        "Привет-привет!",
        "Вам идёт хорошее настроение.",
        "Тук-тук! Это я, Огонёк.",
        "Я только посмотреть, как у вас дела.",
        "Нажмите на фото, и я покажу его крупно.",
        "Здесь уютно. Спасибо вам.",
        "Смотрите, как я умею сиять!",
        "Открою секрет: снег тает от добрых дел.",
        "Я вас не отвлекаю? Я тихонько.",
        "Мне нравится разбирать фото вместе с вами.",
        "Каждый шаг уже немало.",
        "Где-то оттаивает ещё одно место. Чувствуете?",
        "Можно не всё сразу. Хоть по чуть-чуть.",
        "С вами мир становится теплее.",
        "Ой, я задремал. А вы тут трудитесь!",
        "Я посвечу, чтобы было лучше видно.",
        "Вот бы чашечку какао…",
        "Самое дорогое сохраним, а лишнее отпустим.",
        "Влево — в корзину, вправо — оставить. Проще простого!",
        "Корзина ещё не удаление. Можно передумать.",
        "Как здорово, что мы вместе.",
        "Всё будет хорошо.",
        "Сегодня отличный день для порядка.",
        "Мне тепло, когда вы рядом.",
        "Не торопитесь, я подожду.",
        "Ваша галерея как альбом с историями.",
        "Если устанете, просто закройте программу. Всё запомнится.",
        "Я помню, что вы уже посмотрели. Начнём с нового.",
        "Видео бывают очень тяжёлыми. Загляните в «Тяжёлые видео».",
        "Похожие кадры я нахожу сам. Вам останется выбрать лучший.",
        "Скриншоты часто копятся незаметно. Проверим?",
    ]

    static let swiping = [
        "Ловко у вас получается!",
        "Ух, как быстро! Настоящий мастер.",
        "Так держать!",
        "Ещё немного, и всё будет разобрано.",
        "Вы отлично справляетесь.",
        "Вжух! И порядок.",
        "Я едва успеваю следить!",
        "Красота! Едем дальше.",
        "Пальчик не устал?",
        "Смотрите, снег уже подтаивает.",
        "Вы листаете, а мне теплеет.",
        "Ошиблись? Есть кнопка «Отменить».",
        "Ничего не удалится без вашего «да».",
        "Здорово! Продолжаем?",
        "Каждое фото на своём месте.",
        "Я рядом, листайте спокойно.",
    ]

    static let keeping = [
        "Как много хороших воспоминаний!",
        "Ой, какой кадр! Я бы тоже оставил.",
        "Вижу, вам дороги эти моменты.",
        "Хорошие фото пусть живут.",
        "Пусть остаются: они согревают.",
        "Какие тёплые воспоминания!",
    ]

    static let marking = [
        "Корзина наполняется. Удалите, когда будете готовы.",
        "Не волнуйтесь, всё отмеченное лежит в корзине.",
        "Корзина подождёт, сколько нужно.",
        "Лишнее в корзину, нужное на место.",
        "Освобождаем место для нового!",
    ]

    static let done = [
        "Ура! Всё разобрано!",
        "Готово! Вы молодец.",
        "Вот это порядок! Мне сразу стало теплее.",
        "Можно гордиться!",
        "Чисто, светло и тепло. Спасибо!",
        "Отличная работа! Можно отдохнуть.",
    ]

    static let freed = [
        "Место освободилось! Чувствуете, как потеплело?",
        "Спасибо! Снег тает прямо на глазах.",
        "Теперь в телефоне просторно, как весной.",
        "Ещё немного, и следующее место оттает.",
        "Ура! Стало теплее.",
    ]

    static let rest = [
        "Мы давно разбираем фото. Может, перерыв?",
        "Пора размяться! Потянитесь вместе со мной.",
        "Глазки устали? Посмотрите в окно минутку.",
        "Попейте водички. Я подожду.",
        "Отдых тоже часть работы.",
    ]

    static let tapped = [
        "Ой! Щекотно!",
        "Да-да? Я слушаю.",
        "Хи-хи, вы меня нашли!",
        "Привет! Чем помочь?",
        "Ой, вы меня заметили!",
        "Я тут! Что такое?",
    ]

    static let morning = [
        "Доброе утро! Солнышко уже проснулось, и я тоже.",
        "Утро — хорошее время для маленьких дел.",
        "С добрым утром! Как спалось?",
        "Доброе утро! Чай уже пьёте?",
    ]

    static let day = [
        "Добрый день!",
        "Хорошего вам дня!",
        "Перерыв? Самое время разобрать пару фото.",
    ]

    static let evening = [
        "Добрый вечер! Уютного вам вечера.",
        "Вечер — время пледов и тихих дел.",
        "Добрый вечер! Я зажёгся специально для вас.",
    ]

    static let night = [
        "Уже поздно. Не забудьте отдохнуть.",
        "Ночь на дворе… Может, пора спать?",
        "Тсс… Все спят. Давайте тихонько.",
        "Глазкам тоже нужен отдых. Спокойной ночи!",
    ]

    /// Фразы под время года, праздники и выходные.
    static func seasonal(_ now: Date = Date()) -> [String] {
        let calendar = Calendar.current
        let month = calendar.component(.month, from: now)
        let date = calendar.component(.day, from: now)
        var out: [String]
        switch month {
        case 12, 1, 2:
            out = ["За окном зима, а у нас тепло.",
                   "Снежинки за окном красивые, а в телефоне лишние.",
                   "Зимой особенно хочется тепла. Я помогу."]
        case 3, 4, 5:
            out = ["Весна! Всё оттаивает, и мы тоже.", "Весной хочется лёгкости. И в телефоне тоже."]
        case 6, 7, 8:
            out = ["Лето! Самое время для новых фотографий.", "Летом столько солнца! Почти как я."]
        default:
            out = ["Осень. Укутайтесь потеплее, а я посвечу.", "Осенью так уютно с чашкой чая."]
        }
        if month == 12 && date >= 15 {
            out += ["Скоро праздники! Пусть в телефоне хватит места для новых фото.",
                    "Новый год, новые фото. Освободим для них место?",
                    "С наступающим! Желаю тепла и чудес."]
        }
        if month == 1 && date <= 10 {
            out += ["С Новым годом! Пусть он будет тёплым.", "Новогодние фото уже есть? Оставьте самые лучшие!"]
        }
        let weekday = calendar.component(.weekday, from: now)
        if weekday == 1 || weekday == 7 { out += ["Выходные! Можно никуда не спешить.", "Хороших выходных!"] }
        return out
    }

    static func greeting(_ now: Date = Date()) -> [String] {
        switch Calendar.current.component(.hour, from: now) {
        case 5...10: morning
        case 11...16: day
        case 17...21: evening
        default: night
        }
    }

    static func forMoment(_ m: Moment) -> [String] {
        switch m {
        case .greet: greeting()
        case .idle: Double.random(in: 0..<1) < 0.3 ? seasonal() + greeting() : idle
        case .swiping: swiping
        case .keeping: keeping
        case .marking: marking
        case .done: done
        case .freed: freed
        case .long: rest
        case .tapped: tapped
        }
    }
}

// MARK: - Огонёк на экране

/// Ограничивает ширину облачка, но не растягивает короткие фразы.
struct MaxWidth: Layout {
    let width: CGFloat

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        subviews.first?.sizeThatFits(ProposedViewSize(width: width, height: nil)) ?? .zero
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        subviews.first?.place(at: bounds.origin, proposal: ProposedViewSize(width: width, height: nil))
    }
}

/// Облачко с текстом: светлое на светлой теме, тёплое серое на тёмной, с коралловой каймой.
struct Bubble: ViewModifier {
    @Environment(\.colorScheme) private var scheme

    func body(content: Content) -> some View {
        content
            .padding(.horizontal, 14).padding(.vertical, 9)
            .background(scheme == .dark ? Color(red: 0.24, green: 0.22, blue: 0.2) : Color.card,
                        in: RoundedRectangle(cornerRadius: 18))
            .overlay(RoundedRectangle(cornerRadius: 18).stroke(Color.coral.opacity(0.55), lineWidth: 1.5))
            .shadow(color: .black.opacity(0.15), radius: 6, y: 2)
    }
}

/// Слой поверх экранов. Сам слой касаний не ловит: нажимается только Огонёк и его облачко.
struct BuddyLayer: View {
    @EnvironmentObject private var buddy: Buddy
    @EnvironmentObject private var model: AppModel

    var body: some View {
        ZStack {
            Color.clear.allowsHitTesting(false)
            if let v = buddy.visit, buddy.allowed.contains(v.move) {
                VisitView(visit: v).id(v.id)
            }
        }
        .onChange(of: allowed, initial: true) { _, new in
            buddy.allowed = new
            // Перешли на экран, где это место мешает (например, кнопки свайпов внизу): Огонёк сразу уходит.
            if let v = buddy.visit, !new.contains(v.move) { buddy.dismiss() }
        }
        .task(id: "\(buddy.enabled)\(buddy.sleepUntil.timeIntervalSince1970)") {
            guard buddy.enabled else { return }
            let wait = buddy.sleepUntil.timeIntervalSinceNow
            if wait > 0 { try? await Task.sleep(for: .seconds(wait)) }
            try? await Task.sleep(for: .seconds(Double.random(in: 9...16)))
            while !Task.isCancelled {
                if buddy.visit == nil { buddy.idle() }
                try? await Task.sleep(for: .seconds(Double.random(in: 75...150)))
            }
        }
    }

    private var allowed: [Move] {
        if buddy.onSwipeScreen { return [.peekLeft, .peekRight] }
        // Внизу кнопка корзины: снизу не выглядываем.
        return model.marked.isEmpty ? Move.allCases : [.peekLeft, .peekRight, .run, .pop]
    }
}

private struct VisitView: View {
    let visit: Visit
    @EnvironmentObject private var buddy: Buddy
    @State private var shownAt = Date()
    @State private var leaveAt: Date?
    @State private var bubbleSize = CGSize(width: 200, height: 60)

    private let side: CGFloat = 88

    var body: some View {
        GeometryReader { geo in
            TimelineView(.animation) { timeline in
                let now = timeline.date
                let (x, y, tilt, scale, shown) = place(now, geo.size)
                ZStack(alignment: .topLeading) {
                    Ogonek(mood: visit.mood, glow: 0.5)
                        .frame(width: side, height: side)
                        .rotationEffect(.degrees(tilt))
                        .scaleEffect(scale)
                        .contentShape(Circle())
                        .onTapGesture { buddy.tapped() }
                        .accessibilityElement()
                        .accessibilityLabel(t("Огонёк. Нажмите, чтобы поговорить"))
                        .accessibilityAddTraits(.isButton)
                        .accessibilityAction { buddy.tapped() }
                        .accessibilityIdentifier("buddy")
                        .position(x: x, y: y)
                    if shown > 0.85, visit.text != nil {
                        bubble
                            .position(bubbleCenter(x, y, geo.size))
                    }
                }
            }
        }
        .task { await life() }
    }

    private var bubble: some View {
        MaxWidth(width: 240) {
            VStack(alignment: .leading, spacing: 2) {
                Text(visit.text ?? "").font(.og(.body)).fixedSize(horizontal: false, vertical: true)
                if buddy.menu {
                    Button(t("Скажи ещё что-нибудь")) { buddy.another() }
                        .font(.og(.subheadline, .medium)).padding(.top, 8)
                    Button(t("Отдохни часок")) { buddy.sleepHour() }
                        .font(.og(.subheadline, .medium)).padding(.top, 8)
                        .accessibilityIdentifier("buddySleep")
                    Button(t("Не показывайся больше")) { buddy.turnOff() }
                        .font(.og(.subheadline)).foregroundStyle(.secondary).padding(.top, 8)
                        .accessibilityIdentifier("buddyOff")
                }
            }
            .modifier(Bubble())
            .onTapGesture { if !buddy.menu { buddy.dismiss() } }
            .accessibilityIdentifier("buddyBubble")
        }
        .onGeometryChange(for: CGSize.self) { $0.size } action: { bubbleSize = $0 }
    }

    /// Ждём, пока прочитают: время продлевается, если Огонёк сказал новое или открыто меню.
    private func life() async {
        shownAt = Date()
        let enter = visit.move == .run ? 1.7 : 0.6
        try? await Task.sleep(for: .seconds(enter))
        buddy.restart()
        while !Task.isCancelled && Date() < buddy.until {
            try? await Task.sleep(for: .milliseconds(200))
        }
        buddy.closeMenu()
        leaveAt = Date()
        try? await Task.sleep(for: .seconds(visit.move == .run ? 1.7 : 0.45))
        buddy.finished(visit.id)
    }

    /// Пружинка с небольшим перелётом.
    private func backOut(_ t: Double) -> Double {
        let c1 = 2.2, c3 = c1 + 1
        let x = min(max(t, 0), 1) - 1
        return 1 + c3 * x * x * x + c1 * x * x
    }

    private func smooth(_ t: Double) -> Double {
        let x = min(max(t, 0), 1)
        return x * x * (3 - 2 * x)
    }

    /// Где Огонёк сейчас: центр, наклон, масштаб и насколько он показался.
    private func place(_ now: Date, _ size: CGSize) -> (CGFloat, CGFloat, Double, CGFloat, Double) {
        let w = size.width, h = size.height, s = side
        let since = now.timeIntervalSince(shownAt)
        var p = backOut(since / 0.6)
        var r = min(0.5, since / 1.7 * 0.5)
        if let leaveAt {
            let gone = now.timeIntervalSince(leaveAt)
            p = 1 - smooth(gone / 0.45)
            r = 0.5 + min(0.5, gone / 1.7 * 0.5)
        }
        let at = CGFloat(visit.at)
        switch visit.move {
        case .peekLeft:
            return (-s / 2 + CGFloat(p) * s * 0.62, h * (0.22 + at * 0.3), 32, 1, p)
        case .peekRight:
            return (w + s / 2 - CGFloat(p) * s * 0.62, h * (0.22 + at * 0.3), -32, 1, p)
        case .peekBottom:
            return (w * (0.18 + at * 0.64), h + s / 2 - CGFloat(p) * s * 0.62, 0, 1, p)
        case .pop:
            return (w - s / 2 - 8, 70, 0, CGFloat(max(0.01, p)), p)
        case .run:
            let k = visit.at > 0.5 ? 1 - r : r
            let still = r == 0.5
            let x = -s / 2 + CGFloat(k) * (w + s)
            let y = h * 0.62 - (still ? 0 : CGFloat(abs(sin(r * .pi * 9))) * 16)
            return (x, y, still ? 0 : sin(r * .pi * 18) * 8, 1, still ? 1 : 0)
        }
    }

    private func bubbleCenter(_ x: CGFloat, _ y: CGFloat, _ size: CGSize) -> CGPoint {
        let bw = bubbleSize.width, bh = bubbleSize.height, s = side
        let reach = s * 0.62 - s / 2 + 6
        var bx: CGFloat, by: CGFloat
        switch visit.move {
        case .peekLeft: bx = x + reach; by = y - bh / 2
        case .peekRight: bx = x - reach - bw; by = y - bh / 2
        case .pop: bx = x - s / 2 - bw; by = y - bh / 3
        default: bx = x - bw / 2; by = y - s / 2 + 6 - bh
        }
        bx = min(max(bx, 8), max(8, size.width - bw - 8))
        by = min(max(by, 8), max(8, size.height - bh))
        return CGPoint(x: bx + bw / 2, y: by + bh / 2)
    }
}
