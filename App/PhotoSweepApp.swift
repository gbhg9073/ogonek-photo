import Photos
import SwiftUI

@main
struct PhotoSweepApp: App {
    @StateObject private var model = AppModel()
    @StateObject private var scanner = Scanner()
    @StateObject private var buddy = Buddy()
    @StateObject private var language = LanguageStore()
    @StateObject private var nav = Nav()
    @AppStorage("theme") private var theme = ThemeMode.system.rawValue
    @Environment(\.scenePhase) private var phase

    init() { Theme.apply() }

    var body: some Scene {
        WindowGroup {
            RootView()
                // Смена языка перерисовывает всё; открытый экран остаётся (путь хранится в Nav).
                .id(language.code)
                .environmentObject(language)
                .environmentObject(nav)
                .environment(\.layoutDirection, I18n.language.rtl ? .rightToLeft : .leftToRight)
                .environmentObject(model)
                .environmentObject(scanner)
                .environmentObject(buddy)
                .tint(.clay)
                .font(.og(.body))
                .preferredColorScheme((ThemeMode(rawValue: theme) ?? .system).scheme)
                .environment(\.locale, I18n.locale)
        }
        .onChange(of: phase) { _, new in
            buddy.foreground = new == .active
            if new == .background { model.saveNow(); scanner.saveNow() }
            if new == .active {
                model.checkSeason()
                Task { await model.reload() }
            }
        }
    }
}

/// Открытые экраны. Живёт дольше экранов: при смене языка всё перерисовывается, а путь остаётся.
@MainActor
final class Nav: ObservableObject {
    @Published var path = NavigationPath()
    /// Экран для проверок (-screen) уже открыт.
    var opened = false
}

enum Screen: String, Hashable {
    case all, videos, similar, copies, screenshots, months, trash, settings
}

/// Запуск для проверок: -screen имя_экрана открывает экран сразу.
enum Launch {
    static var screen: String? { UserDefaults.standard.string(forKey: "screen") }
}

struct RootView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var language: LanguageStore
    @AppStorage("guided") private var guided = false

    var body: some View {
        // Сначала язык, потом инструкция. Тесты их пропускают, кроме снимков этих экранов.
        if Launch.screen == "language" || !language.chosen {
            LanguageView()
        } else if Launch.screen == "guide" || (!guided && Launch.screen == nil) {
            GuideView { guided = true }
        } else if model.hasAccess {
            HomeView()
        } else {
            AccessView()
        }
    }
}

struct AccessView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(spacing: 20) {
            Ogonek().frame(width: 190, height: 190)
            Text(t("Привет! Я Огонёк")).font(.display(.largeTitle)).multilineTextAlignment(.center)
            Text(t("Наведём порядок и станет теплее")).font(.og(.headline)).multilineTextAlignment(.center)
            Text(t("Выберите «Полный доступ». Все снимки обрабатываются на телефоне и никуда не отправляются. Без вашего подтверждения ничего не удаляется."))
                .multilineTextAlignment(.center)
                .foregroundStyle(.secondary)
            if model.status == .notDetermined {
                Button(t("Разрешить доступ")) { Task { await model.requestAccess() } }
                    .font(.og(.headline))
                    .buttonStyle(.borderedProminent).controlSize(.large)
            } else {
                Button(t("Открыть настройки")) {
                    if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
                }
                .font(.og(.headline))
                .buttonStyle(.borderedProminent).controlSize(.large)
            }
        }
        .padding(32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.paper.ignoresSafeArea())
    }
}

// MARK: - Главный экран

struct HomeView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var buddy: Buddy
    @EnvironmentObject private var scanner: Scanner
    @EnvironmentObject private var nav: Nav

    var body: some View {
        NavigationStack(path: $nav.path) {
            ScrollView {
                WorldHero()
                VStack(alignment: .leading, spacing: 28) {
                    if model.status == .limited {
                        Label(t("Открыта только часть фото. Настройки → Приложения → Огонёк → Фото → «Полный доступ»."),
                              systemImage: "exclamationmark.triangle")
                            .font(.og(.callout))
                            .padding(16)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(Color.card, in: RoundedRectangle(cornerRadius: 22))
                    }

                    section(t("Разобрать по одному")) {
                        row(.all, t("Все фото подряд"), t("← в корзину · оставить →"), "photo.stack", .clay,
                            model.loadedOnce ? model.assets.reduce(0) { $0 + (model.isNew($1) ? 1 : 0) } : nil)
                        line
                        row(.months, t("По месяцам"), t("Сначала выбрать месяц"), "calendar", .sky, nil)
                    }
                    section(t("Освободить место")) {
                        row(.videos, t("Тяжёлые видео"), t("Самые большие сверху"), "video", .plum, model.videos.count)
                        line
                        row(.similar, t("Похожие кадры"), t("Оставить лучший из серии"), "square.on.square", .clay,
                            scanner.ready && scanner.done > 0 ? scanner.similar.count : nil)
                        line
                        row(.copies, t("Копии"), t("Одинаковые снимки"), "doc.on.doc", .sky,
                            scanner.ready && scanner.done > 0 ? scanner.copies.count : nil)
                        line
                        row(.screenshots, t("Скриншоты"), t("Смотреть крупно по одному"), "iphone", .sage, model.screenshots.count)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 24)
            }
            .ignoresSafeArea(edges: .top)
            .overlay(alignment: .topTrailing) {
                NavigationLink(value: Screen.settings) {
                    Image(systemName: "gearshape")
                        .font(.title3)
                        .foregroundStyle(.primary)
                        .frame(width: 44, height: 44)
                        .background(Color.paper.opacity(0.75), in: Circle())
                }
                .padding(.trailing, 12)
                .accessibilityLabel(t("Настройки"))
                .accessibilityIdentifier("settings")
            }
            .paper()
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: Screen.self) { screen in
                switch screen {
                case .all: AllPhotosView()
                case .settings: SettingsView()
                case .videos: VideosView()
                case .similar: GroupsView(kind: .similar)
                case .copies: GroupsView(kind: .copies)
                case .screenshots: ScreenshotsView()
                case .months: MonthsView()
                case .trash: TrashView()
                }
            }
            .navigationDestination(for: String.self) { id in
                if let month = model.months.first(where: { $0.id == id }) {
                    SwipeView(month: month)
                } else {
                    OgonekNote(title: t("Месяц разобран"), text: t("Здесь больше ничего нет."), mood: .cheer)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .background(Color.paper.ignoresSafeArea())
                }
            }
            .modifier(TrashBar())
        }
        .overlay { BuddyLayer() }
        // Праздник нового сезона: ночное небо, новая звезда. Слой поверх всего, а не отдельное окно:
        // окно, открытое одновременно с главным экраном при запуске, iOS может не показать.
        .overlay {
            if let star = model.seasonFinale {
                SeasonFinale(star: star, others: model.seasons.stars.filter { $0.season != star.season }, now: model.season) {
                    withAnimation(.easeOut(duration: 0.4)) { model.seasonFinale = nil }
                    buddy.later(.newSeason, after: 1.2)
                }
                .transition(.opacity)
            }
        }
        .task { await model.reload() }
        .task(id: model.assets.count) {
            guard model.loadedOnce || !model.assets.isEmpty else { return }
            await scanner.refresh(model.assets)
            guard !nav.opened else { return }
            nav.opened = true
            // Для проверки на сборочном сервере: запуск сразу на нужном экране.
            if let name = UserDefaults.standard.string(forKey: "screen"), let screen = Screen(rawValue: name) {
                nav.path.append(screen)
                if screen == .similar || screen == .copies { scanner.start(model.assets) }
            }
        }
    }

    private var line: some View { Divider().padding(.leading, 68) }

    private func section<Content: View>(_ title: String, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Overline(title).padding(.leading, 6)
            VStack(spacing: 0) { content() }
                .background(Color.card, in: RoundedRectangle(cornerRadius: 22))
        }
    }

    private func row(_ screen: Screen, _ title: String, _ hint: String, _ icon: String,
                     _ color: Color, _ count: Int?) -> some View {
        NavigationLink(value: screen) {
            HStack(spacing: 14) {
                Image(systemName: icon)
                    .font(.body.weight(.medium))
                    .foregroundStyle(color)
                    .frame(width: 38, height: 38)
                    .background(color.opacity(0.14), in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.og(.body, .medium)).foregroundStyle(.primary)
                    Text(hint).font(.og(.footnote)).foregroundStyle(.secondary)
                }
                Spacer()
                if let count { Text(count, format: .number).font(.og(.body)).foregroundStyle(.secondary).monospacedDigit() }
                Image(systemName: "chevron.forward").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
            }
            .padding(.horizontal, 16).padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

struct TrashLabel: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        Label(t("В корзине {0}{1}", files(model.marked.count), model.markedBytes.sizeSuffix), systemImage: "trash")
            .font(.og(.headline))
            .frame(maxWidth: .infinity)
    }
}

/// Мир Огонька: чем больше места освобождено, тем теплее пейзаж. «Что это?» объясняет игру.
struct WorldHero: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var buddy: Buddy
    @State private var free: Int64 = 0
    @State private var total: Int64 = 0
    @State private var explain = false

    var body: some View {
        // Для снимков на сборочном сервере тепло можно задать запуском: -warm 0.6
        let test = UserDefaults.standard.double(forKey: "warm")
        let journey = Journey(freed: test > 0 ? Int64(test * Double(Place.step)) : model.seasonFreed)
        // Пока Огонёк гуляет по краям экрана, в картинке его нет: он один, а не два.
        let away = buddy.visit != nil

        VStack(spacing: 8) {
            ZStack(alignment: .bottom) {
                SceneryView(place: journey.place, warmth: journey.warmth, season: model.season.kind)
                    .mask(LinearGradient(stops: [.init(color: .black, location: 0.72), .init(color: .clear, location: 1)],
                                         startPoint: .top, endPoint: .bottom))
                // Небо сезонов: звёзды прошлых сезонов над пейзажем.
                SeasonSky(stars: model.seasons.stars)
                    .frame(height: 150)
                    .padding(.top, 50)
                    .frame(maxHeight: .infinity, alignment: .top)
                PlayfulOgonek(glow: 0.45 + 0.4 * journey.warmth, enabled: !away)
                    .frame(width: 140, height: 140)
                    .opacity(away ? 0 : 1)
                    .scaleEffect(away ? 0.6 : 1)
                    .animation(.easeInOut(duration: 0.4), value: away)
            }
            // 360, а не 330: над Огоньком должно поместиться облачко с фразой и счётчиком ниже «островка».
            .frame(height: 360)

            VStack(spacing: 8) {
                Text(journey.finished ? t("Весь мир Огонька согрет!")
                     : t("Огонёк отогревает свой мир: место {0} из {1}", journey.index + 1, Place.all.count))
                    .font(.og(.subheadline)).foregroundStyle(.secondary)
                Text(journey.finished ? journey.place.thawed : journey.place.name)
                    .font(.display(.title))
                if !journey.finished {
                    ProgressView(value: journey.warmth).tint(.coral).frame(width: 200)
                    Text(t("Освободите ещё {0} на телефоне, и это место оттает", journey.left.fileSize))
                        .font(.og(.subheadline))
                }
                SeasonLine(season: model.season, finished: journey.finished)
                Button { explain = true } label: {
                    Label(t("Что это?"), systemImage: "info.circle").font(.og(.subheadline, .medium))
                }
                .accessibilityIdentifier("whatIsIt")
                Text(model.loading && !model.loadedOnce
                     ? t("Читаю галерею…")
                     : t("{0} · свободно {1} из {2}", files(model.assets.count), free.fileSize, total.fileSize))
                    .font(.og(.footnote)).foregroundStyle(.secondary)
                    .accessibilityIdentifier("summary")
            }
            .multilineTextAlignment(.center)
            .padding(.horizontal, 24)
        }
        .frame(maxWidth: .infinity)
        .sheet(isPresented: $explain) { WorldExplain(journey: journey) }
        .task(id: model.assets.count) {
            let keys: Set<URLResourceKey> = [.volumeTotalCapacityKey, .volumeAvailableCapacityForImportantUsageKey]
            if let values = try? URL.homeDirectory.resourceValues(forKeys: keys) {
                free = values.volumeAvailableCapacityForImportantUsage ?? 0
                total = Int64(values.volumeTotalCapacity ?? 0)
            }
        }
    }
}

/// Объяснение игры: что за мир и как его отогреть.
struct WorldExplain: View {
    let journey: Journey
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text(t("Это просто игра для настроения. Мир Огонька замёрз. Когда вы удаляете ненужное и на телефоне освобождается место, становится теплее: каждые {0} оттаивает одно место.", Place.step.fileSize))
                        .font(.og(.body))
                    Text(t("Каждые три месяца приходит новый сезон, и мир снова засыпает под снегом. Отогретое не пропадает: прошлый сезон загорается звездой на небе над пейзажем. Чем больше мест оттаяло, тем ярче звезда, а за годы собирается целое созвездие."))
                        .font(.og(.body))
                    Text(t("{0}: освобождено {1}", model.season.title, model.seasonFreed.fileSize)).font(.og(.headline))
                    Text(t("Всего освобождено: {0}", model.freed.fileSize)).font(.og(.subheadline)).foregroundStyle(.secondary)
                    ForEach(Place.all.indices, id: \.self) { i in
                        let warm = i < journey.index || journey.finished
                        let now = i == journey.index && !journey.finished
                        HStack(spacing: 10) {
                            Image(systemName: warm ? "checkmark.circle.fill" : now ? "flame.fill" : "snowflake")
                                .foregroundStyle(warm ? Color.sage : now ? Color.coral : Color.sky)
                                .frame(width: 24)
                            Text(warm ? Place.all[i].thawed : Place.all[i].name)
                                .font(.og(.body))
                                .foregroundStyle(warm || now ? .primary : .secondary)
                        }
                    }
                    if !model.seasons.stars.isEmpty {
                        Overline(t("Звёзды прошлых сезонов")).padding(.top, 6)
                        ForEach(model.seasons.stars.reversed()) { s in
                            let season = Season(id: s.season)
                            HStack(spacing: 10) {
                                Image(systemName: season.kind.icon)
                                    .foregroundStyle(s.glow == 3 ? Color(red: 0.88, green: 0.66, blue: 0) : Color.clay)
                                    .frame(width: 24)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(season.title).font(.og(.body, .medium))
                                    Text(s.name + " · " + t("мест: {0} из {1}", s.places, Place.all.count) + " · " + s.freed.fileSize)
                                        .font(.og(.footnote)).foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
                .padding(24)
            }
            .paper()
            .navigationTitle(t("Мир Огонька"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(t("Понятно")) { dismiss() }.font(.og(.headline)) }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
