import Photos
import SwiftUI

@main
struct PhotoSweepApp: App {
    @StateObject private var model = AppModel()
    @StateObject private var scanner = Scanner()
    @StateObject private var buddy = Buddy()
    @AppStorage("theme") private var theme = ThemeMode.system.rawValue
    @Environment(\.scenePhase) private var phase

    init() { Theme.apply() }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .environmentObject(scanner)
                .environmentObject(buddy)
                .tint(.clay)
                .font(.og(.body))
                .preferredColorScheme((ThemeMode(rawValue: theme) ?? .system).scheme)
                .environment(\.locale, Locale(identifier: "ru_RU"))
        }
        .onChange(of: phase) { _, new in
            buddy.foreground = new == .active
            if new == .background { model.saveNow(); scanner.saveNow() }
            if new == .active { Task { await model.reload() } }
        }
    }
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
    @AppStorage("guided") private var guided = false

    var body: some View {
        // Инструкция показывается при первом запуске; тесты её пропускают, кроме снимка самой инструкции.
        if Launch.screen == "guide" || (!guided && Launch.screen == nil) {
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
            Text("Привет! Я Огонёк").font(.display(.largeTitle))
            Text("Наведём порядок и станет теплее").font(.og(.headline))
            Text("Выберите «Полный доступ». Все снимки обрабатываются на телефоне и никуда не отправляются. Без вашего подтверждения ничего не удаляется.")
                .multilineTextAlignment(.center)
                .foregroundStyle(.secondary)
            if model.status == .notDetermined {
                Button("Разрешить доступ") { Task { await model.requestAccess() } }
                    .font(.og(.headline))
                    .buttonStyle(.borderedProminent).controlSize(.large)
            } else {
                Button("Открыть настройки") {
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
    @EnvironmentObject private var scanner: Scanner
    @State private var path = NavigationPath()
    @State private var opened = false

    var body: some View {
        NavigationStack(path: $path) {
            ScrollView {
                WorldHero()
                VStack(alignment: .leading, spacing: 28) {
                    if model.status == .limited {
                        Label("Открыта только часть фото. Настройки → Приложения → Огонёк → Фото → «Полный доступ».",
                              systemImage: "exclamationmark.triangle")
                            .font(.og(.callout))
                            .padding(16)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(Color.card, in: RoundedRectangle(cornerRadius: 22))
                    }

                    section("Разобрать по одному") {
                        row(.all, "Все фото подряд", "← в корзину · оставить →", "photo.stack", .clay,
                            model.loadedOnce ? model.assets.reduce(0) { $0 + (model.isNew($1) ? 1 : 0) } : nil)
                        line
                        row(.months, "По месяцам", "Сначала выбрать месяц", "calendar", .sky, nil)
                    }
                    section("Освободить место") {
                        row(.videos, "Тяжёлые видео", "Самые большие сверху", "video", .plum, model.videos.count)
                        line
                        row(.similar, "Похожие кадры", "Оставить лучший из серии", "square.on.square", .clay,
                            scanner.ready && scanner.done > 0 ? scanner.similar.count : nil)
                        line
                        row(.copies, "Копии", "Одинаковые снимки", "doc.on.doc", .sky,
                            scanner.ready && scanner.done > 0 ? scanner.copies.count : nil)
                        line
                        row(.screenshots, "Скриншоты", "Смотреть крупно по одному", "iphone", .sage, model.screenshots.count)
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
                .accessibilityLabel("Настройки")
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
                    OgonekNote(title: "Месяц разобран", text: "Здесь больше ничего нет.", mood: .cheer)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .background(Color.paper.ignoresSafeArea())
                }
            }
            .modifier(TrashBar())
        }
        .overlay { BuddyLayer() }
        .task { await model.reload() }
        .task(id: model.assets.count) {
            guard model.loadedOnce || !model.assets.isEmpty else { return }
            await scanner.refresh(model.assets)
            guard !opened else { return }
            opened = true
            // Для проверки на сборочном сервере: запуск сразу на нужном экране.
            if let name = UserDefaults.standard.string(forKey: "screen"), let screen = Screen(rawValue: name) {
                path.append(screen)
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
                Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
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
        Label("В корзине \(files(model.marked.count))\(model.markedBytes.sizeSuffix)", systemImage: "trash")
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
        let journey = Journey(freed: test > 0 ? Int64(test * Double(Place.step)) : model.freed)
        // Пока Огонёк гуляет по краям экрана, в картинке его нет: он один, а не два.
        let away = buddy.visit != nil

        VStack(spacing: 8) {
            ZStack(alignment: .bottom) {
                SceneryView(place: journey.place, warmth: journey.warmth)
                    .mask(LinearGradient(stops: [.init(color: .black, location: 0.72), .init(color: .clear, location: 1)],
                                         startPoint: .top, endPoint: .bottom))
                PlayfulOgonek(glow: 0.45 + 0.4 * journey.warmth, enabled: !away)
                    .frame(width: 140, height: 140)
                    .opacity(away ? 0 : 1)
                    .scaleEffect(away ? 0.6 : 1)
                    .animation(.easeInOut(duration: 0.4), value: away)
            }
            .frame(height: 330)

            VStack(spacing: 8) {
                Text(journey.finished ? "Весь мир Огонька согрет!"
                     : "Огонёк отогревает свой мир: место \(journey.index + 1) из \(Place.all.count)")
                    .font(.og(.subheadline)).foregroundStyle(.secondary)
                Text(journey.finished ? journey.place.thawed : journey.place.name)
                    .font(.display(.title))
                if !journey.finished {
                    ProgressView(value: journey.warmth).tint(.coral).frame(width: 200)
                    Text("Освободите ещё \(journey.left.fileSize) на телефоне, и это место оттает")
                        .font(.og(.subheadline))
                }
                Button { explain = true } label: {
                    Label("Что это?", systemImage: "info.circle").font(.og(.subheadline, .medium))
                }
                .accessibilityIdentifier("whatIsIt")
                Text(model.loading && !model.loadedOnce
                     ? "Читаю галерею…"
                     : "\(files(model.assets.count)) · свободно \(free.fileSize) из \(total.fileSize)")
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
                    Text("Это просто игра для настроения. Мир Огонька замёрз. Когда вы удаляете ненужное и на телефоне освобождается место, становится теплее: каждые \(Place.step.fileSize) оттаивает одно место.")
                        .font(.og(.body))
                    Text("Всего освобождено: \(model.freed.fileSize)").font(.og(.headline))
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
                }
                .padding(24)
            }
            .paper()
            .navigationTitle("Мир Огонька")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Понятно") { dismiss() }.font(.og(.headline)) }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
