import SwiftUI

/*
 * Короткая инструкция: пять страниц с живыми картинками.
 * Показывается при первом запуске и открывается из настроек («Как пользоваться»).
 * Картинки нарисованы, а не взяты из галереи: до разрешения доступа фото ещё не видны.
 */

private struct GuidePage {
    let title: String
    let text: String
}

private let pages = [
    GuidePage(title: "Освободим место на телефоне",
              text: "Огонёк находит лишние фото и видео: копии, похожие кадры, скриншоты, тяжёлые ролики. Всё проверяется прямо на телефоне, фото никуда не отправляются."),
    GuidePage(title: t("Листайте фото по одному"),
              text: t("Влево — в корзину, вправо — оставить. Если свайпать неудобно, внизу есть кнопки с подписями. Так работают «Все фото подряд», «По месяцам» и «Скриншоты».")),
    GuidePage(title: t("Похожие кадры и копии"),
              text: t("Серии похожих снимков и одинаковые копии Огонёк находит сам и отмечает лучший. Одно нажатие — лучший остаётся, остальные в корзину.")),
    GuidePage(title: t("Корзина — это ещё не удаление"),
              text: t("Передумали — нажмите зелёную стрелку, и фото вернётся. Удаляется только после кнопки «Удалить» и вашего «да» в окне iPhone. Ещё 30 дней удалённое можно вернуть из альбома «Недавно удалённые».")),
    GuidePage(title: t("Мир Огонька"),
              text: t("Каждые 5 ГБ освобождённого места отогревают одно из восьми мест. А самого Огонька на главном экране можно гладить: нажимайте и смотрите, что будет.")),
]

struct GuideView: View {
    let onDone: () -> Void
    @State private var page = 0

    private var last: Bool { page == pages.count - 1 }

    @ViewBuilder
    private func picture(_ i: Int) -> some View {
        switch i {
        case 0: StoragePicture()
        case 1: SwipePicture()
        case 2: SimilarPicture()
        case 3: TrashPicture()
        default: WorldPicture()
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Overline(t("{0} из {1}", page + 1, pages.count)).padding(.leading, 24)
                Spacer()
                Button(last ? t("Закрыть") : t("Пропустить"), action: onDone)
                    .font(.og(.body))
                    .foregroundStyle(.secondary)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .accessibilityIdentifier("skipGuide")
            }
            TabView(selection: $page) {
                ForEach(pages.indices, id: \.self) { i in
                    ScrollView {
                        VStack(spacing: 0) {
                            picture(i)
                                .frame(maxWidth: .infinity)
                                .frame(height: 300)
                                .background(Color.card)
                                .clipShape(RoundedRectangle(cornerRadius: 28))
                                .padding(.top, 8)
                            Text(t(pages[i].title))
                                .font(.display(.title2))
                                .multilineTextAlignment(.center)
                                .padding(.top, 28)
                            Text(t(pages[i].text))
                                .font(.og(.body))
                                .lineSpacing(4)
                                .foregroundStyle(.primary.opacity(0.85))
                                .multilineTextAlignment(.center)
                                .padding(.top, 14)
                        }
                        .padding(.horizontal, 28)
                    }
                    .tag(i)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))

            HStack(spacing: 8) {
                ForEach(pages.indices, id: \.self) { i in
                    Capsule()
                        .fill(i == page ? Color.clay : Color.secondary.opacity(0.25))
                        .frame(width: i == page ? 22 : 8, height: 8)
                }
            }
            .animation(.easeInOut(duration: 0.25), value: page)
            .padding(.vertical, 14)
            .accessibilityHidden(true)

            Button {
                if last { onDone() } else { withAnimation { page += 1 } }
            } label: {
                Text(last ? t("Начать") : t("Дальше"))
                    .font(.og(.headline))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent)
            .tint(.clay)
            .controlSize(.large)
            .padding(.horizontal, 20)
            .padding(.bottom, 12)
            .accessibilityIdentifier("nextGuide")
        }
        .background(Color.paper.ignoresSafeArea())
    }
}

// MARK: - Картинки

/// Плавный шаг от 0 до 1 между a и b.
private func step(_ x: Double, _ a: Double, _ b: Double) -> Double {
    let tm = min(max((x - a) / (b - a), 0), 1)
    return tm * tm * (3 - 2 * tm)
}

/// Секунды для анимации картинок.
private struct Clock<Content: View>: View {
    @ViewBuilder var content: (Double) -> Content
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        TimelineView(.animation(minimumInterval: 1 / 30, paused: reduceMotion)) { timeline in
            content(reduceMotion ? 1.7 : timeline.date.timeIntervalSinceReferenceDate)
        }
    }
}

/// Нарисованное «фото»: небо, солнце, холмы. Разные seed дают разные цвета.
private struct FakePhoto: View {
    var seed = 0
    var radius: CGFloat = 14

    private static let skies: [(Color, Color)] = [
        (Color(red: 0.61, green: 0.79, blue: 0.94), Color(red: 0.91, green: 0.95, blue: 0.98)),
        (Color(red: 0.97, green: 0.7, blue: 0.6), Color(red: 0.99, green: 0.89, blue: 0.78)),
        (Color(red: 0.73, green: 0.65, blue: 0.9), Color(red: 0.95, green: 0.89, blue: 0.96)),
        (Color(red: 0.56, green: 0.83, blue: 0.78), Color(red: 0.9, green: 0.96, blue: 0.94)),
    ]
    private static let hills: [Color] = [
        Color(red: 0.44, green: 0.64, blue: 0.48), Color(red: 0.56, green: 0.43, blue: 0.61),
        Color(red: 0.37, green: 0.56, blue: 0.7), Color(red: 0.75, green: 0.48, blue: 0.34),
    ]

    var body: some View {
        Canvas { context, size in
            let w = size.width, h = size.height
            let (a, b) = Self.skies[seed % Self.skies.count]
            context.fill(Path(CGRect(origin: .zero, size: size)),
                         with: .linearGradient(Gradient(colors: [a, b]), startPoint: .zero, endPoint: CGPoint(x: 0, y: h)))
            let sun = min(w, h) * 0.11
            context.fill(Path(ellipseIn: CGRect(x: w * 0.72 - sun, y: h * 0.3 - sun, width: sun * 2, height: sun * 2)),
                         with: .color(Color(red: 1, green: 0.88, blue: 0.54)))
            var hill = Path()
            hill.move(to: CGPoint(x: 0, y: h * 0.75))
            hill.addQuadCurve(to: CGPoint(x: w * 0.6, y: h * 0.72), control: CGPoint(x: w * 0.3, y: h * 0.45))
            hill.addQuadCurve(to: CGPoint(x: w, y: h * 0.68), control: CGPoint(x: w * 0.8, y: h * 0.6))
            hill.addLine(to: CGPoint(x: w, y: h))
            hill.addLine(to: CGPoint(x: 0, y: h))
            hill.closeSubpath()
            context.fill(hill, with: .color(Self.hills[(seed / 2 + seed) % Self.hills.count]))
        }
        .clipShape(RoundedRectangle(cornerRadius: radius))
    }
}

/// Телефон, у которого память освобождается, и Огонёк рядом.
private struct StoragePicture: View {
    var body: some View {
        Clock { tm in
            let c = tm.truncatingRemainder(dividingBy: 5)
            let freed = step(c, 1.2, 3.2) * (1 - step(c, 4.4, 5))
            let used = 0.92 - 0.42 * freed
            HStack(spacing: 18) {
                VStack(spacing: 6) {
                    LazyVGrid(columns: Array(repeating: GridItem(.fixed(28), spacing: 4), count: 3), spacing: 4) {
                        ForEach(0..<9, id: \.self) { i in
                            let gone = i % 3 != 1 && i != 4 && freed > Double(i % 4) / 4
                            FakePhoto(seed: i, radius: 4)
                                .frame(width: 28, height: 28)
                                .opacity(gone ? 0 : 1)
                        }
                    }
                    Spacer()
                    GeometryReader { geo in
                        ZStack(alignment: .leading) {
                            Capsule().fill(Color.gray.opacity(0.2))
                            Capsule().fill(used > 0.75 ? Color.red : Color.sage).frame(width: geo.size.width * used)
                        }
                    }
                    .frame(height: 10)
                    Text(verbatim: t("Занято {0}%", Int((used * 100).rounded())))
                        .font(.og(.caption2)).foregroundStyle(.secondary)
                }
                .padding(12)
                .frame(width: 120, height: 220)
                .background(Color.paper, in: RoundedRectangle(cornerRadius: 22))
                VStack(spacing: 6) {
                    Ogonek(mood: freed > 0.8 ? .cheer : .happy, glow: 0.5 + 0.4 * freed).frame(width: 100, height: 100)
                    Label(t("Только на телефоне"), systemImage: "lock.fill")
                        .font(.og(.footnote))
                        .foregroundStyle(.secondary)
                        .labelStyle(TintedIcon(color: .sage))
                }
            }
        }
    }
}

private struct TintedIcon: LabelStyle {
    let color: Color
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 4) {
            configuration.icon.foregroundStyle(color)
            configuration.title
        }
    }
}

/// Карточка улетает влево в корзину, следующая — вправо и остаётся.
private struct SwipePicture: View {
    var body: some View {
        Clock { tm in
            let c = tm.truncatingRemainder(dividingBy: 4.4)
            let left = step(c, 0.5, 1.3)
            let right = step(c, 2.7, 3.5)
            let top = c < 2.2 ? 0 : 1
            let shift = top == 0 ? -left : right
            let badge = min(1, abs(shift) * 3)
            ZStack {
                ZStack {
                    FakePhoto(seed: top + 1, radius: 18)
                    ZStack {
                        FakePhoto(seed: top, radius: 18)
                        if badge > 0 {
                            Image(systemName: top == 0 ? "trash.fill" : "checkmark")
                                .font(.system(size: 30, weight: .bold))
                                .foregroundStyle(.white)
                                .frame(width: 64, height: 64)
                                .background(top == 0 ? Color.clay : Color.sage, in: Circle())
                                .opacity(badge)
                        }
                    }
                    .offset(x: shift * 200)
                    .rotationEffect(.degrees(shift * 14))
                    .opacity(1 - 0.6 * abs(shift))
                }
                .frame(width: 170, height: 210)

                VStack {
                    HStack(spacing: 60) {
                        Text(t("← В корзину")).foregroundStyle(Color.clay)
                            .opacity(0.35 + 0.65 * left * (1 - step(c, 2.2, 2.4)))
                        Text(t("Оставить →")).foregroundStyle(Color.sage)
                            .opacity(0.35 + 0.65 * right)
                    }
                    .font(.og(.subheadline, .semibold))
                    .padding(.top, 12)
                    Spacer()
                    Text("👆").font(.system(size: 34))
                        .offset(x: (c < 2.2 ? -left : right) * 90)
                        .padding(.bottom, 14)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .environment(\.layoutDirection, .leftToRight)
        }
    }
}

/// Три похожих кадра: лучший получает звезду, остальные уходят в корзину.
private struct SimilarPicture: View {
    var body: some View {
        Clock { tm in
            let c = tm.truncatingRemainder(dividingBy: 5)
            let star = step(c, 0.8, 1.2)
            let away = step(c, 2.0, 2.8) * (1 - step(c, 4.4, 4.9))
            HStack(spacing: 10) {
                ForEach(0..<3, id: \.self) { i in
                    let best = i == 1
                    FakePhoto(seed: 0, radius: 12)
                        .overlay {
                            if !best && away > 0 {
                                RoundedRectangle(cornerRadius: 12).fill(Color.red.opacity(0.35 * away))
                            }
                        }
                        .overlay(alignment: .topLeading) {
                            if best && star > 0 {
                                Label(t("Лучший"), systemImage: "star.fill")
                                    .font(.og(.caption2, .bold))
                                    .padding(.horizontal, 6).padding(.vertical, 2)
                                    .background(Color.yellow, in: Capsule())
                                    .foregroundStyle(.black)
                                    .scaleEffect(star)
                                    .opacity(star)
                                    .padding(5)
                            }
                        }
                        .overlay(alignment: .topTrailing) {
                            if !best && away > 0 {
                                Image(systemName: "trash.circle.fill")
                                    .font(.title3)
                                    .foregroundStyle(.white, .red)
                                    .opacity(away)
                                    .padding(5)
                            }
                        }
                        .frame(width: best ? 100 : 86, height: best ? 100 : 86)
                        .scaleEffect(best ? 1 : 1 - 0.15 * away)
                }
            }
        }
    }
}

/// Фото падает в корзину и возвращается по зелёной стрелке.
private struct TrashPicture: View {
    var body: some View {
        Clock { tm in
            let c = tm.truncatingRemainder(dividingBy: 5.2)
            let down = step(c, 0.6, 1.5) * (1 - step(c, 3.0, 3.9))
            let undo = step(c, 2.4, 2.7) * (1 - step(c, 3.9, 4.2))
            VStack(spacing: 10) {
                ZStack(alignment: .top) {
                    FakePhoto(seed: 2, radius: 14)
                        .frame(width: 110, height: 110)
                        .scaleEffect(1 - 0.55 * down)
                        .offset(y: down * 120)
                    Image(systemName: "trash")
                        .font(.system(size: 36))
                        .foregroundStyle(Color.clay)
                        .frame(width: 76, height: 76)
                        .background(Color.clay.opacity(0.14), in: Circle())
                        .frame(maxHeight: .infinity, alignment: .bottom)
                    Image(systemName: "arrow.uturn.backward")
                        .font(.system(size: 20, weight: .bold))
                        .foregroundStyle(.white)
                        .frame(width: 44, height: 44)
                        .background(Color.sage, in: Circle())
                        .scaleEffect(0.7 + 0.3 * undo)
                        .opacity(undo)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                        .padding(.bottom, 18)
                }
                .frame(width: 200, height: 210)
                Text(down > 0.5 ? t("В корзине: можно вернуть") : t("Фото на месте"))
                    .font(.og(.subheadline)).foregroundStyle(.secondary)
            }
        }
    }
}

/// Пейзаж оттаивает, Огонёк сияет.
private struct WorldPicture: View {
    var body: some View {
        Clock { tm in
            let warmth = 0.5 - 0.5 * cos(tm * 2 * .pi / 6)
            ZStack(alignment: .bottom) {
                SceneryView(place: Place.all[0], warmth: warmth)
                Ogonek(mood: warmth > 0.7 ? .cheer : .happy, glow: 0.4 + 0.5 * warmth)
                    .frame(width: 110, height: 110)
                    .padding(.bottom, 6)
                Text(warmth > 0.7 ? t("Лес проснулся") : t("Замёрзший лес"))
                    .font(.display(.headline))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 12).padding(.vertical, 4)
                    .background(.black.opacity(0.3), in: Capsule())
                    .frame(maxHeight: .infinity, alignment: .top)
                    .padding(.top, 14)
            }
        }
    }
}
