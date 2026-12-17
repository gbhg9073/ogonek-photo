import Photos
import SwiftUI

@main
struct PhotoSweepApp: App {
    @StateObject private var model = AppModel()
    @StateObject private var scanner = Scanner()
    @Environment(\.scenePhase) private var phase

    init() { Theme.apply() }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .environmentObject(scanner)
                .tint(.clay)
                .environment(\.locale, Locale(identifier: "ru_RU"))
        }
        .onChange(of: phase) { _, new in
            if new == .background { model.saveNow(); scanner.saveNow() }
            if new == .active { Task { await model.reload() } }
        }
    }
}

enum Screen: String, Hashable {
    case videos, similar, copies, screenshots, months, trash
}

struct RootView: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        if model.hasAccess {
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
            Text("Привет! Я Огонёк").font(.system(.largeTitle, design: .serif).weight(.semibold))
            Text("Наведём порядок и станет теплее").font(.headline)
            Text("Выберите «Полный доступ». Все снимки обрабатываются на телефоне и никуда не отправляются. Без вашего подтверждения ничего не удаляется.")
                .multilineTextAlignment(.center)
                .foregroundStyle(.secondary)
            if model.status == .notDetermined {
                Button("Разрешить доступ") { Task { await model.requestAccess() } }
                    .buttonStyle(.borderedProminent).controlSize(.large)
            } else {
                Button("Открыть настройки") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
                }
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
                            .font(.callout)
                            .padding(16)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(Color.card, in: RoundedRectangle(cornerRadius: 22))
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
                        row(.screenshots, "Скриншоты", "Целыми месяцами", "iphone", .sage, model.screenshots.count)
                    }
                    section("Разобрать не спеша") {
                        row(.months, "По месяцам", "Влево удалить, вправо оставить", "hand.draw", .clay, nil)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 24)
            }
            .ignoresSafeArea(edges: .top)
            .paper()
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: Screen.self) { screen in
                switch screen {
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
            Text(title).font(.system(.title3, design: .serif).weight(.semibold)).padding(.leading, 4)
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
                    Text(title).foregroundStyle(.primary)
                    Text(hint).font(.footnote).foregroundStyle(.secondary)
                }
                Spacer()
                if let count { Text(count, format: .number).foregroundStyle(.secondary).monospacedDigit() }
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
        Label("В корзине \(files(model.marked.count)) · \(model.markedBytes.fileSize)", systemImage: "trash")
            .frame(maxWidth: .infinity)
    }
}

/// Мир Огонька: чем больше места освобождено, тем теплее пейзаж.
struct WorldHero: View {
    @EnvironmentObject private var model: AppModel
    @State private var free: Int64 = 0
    @State private var total: Int64 = 0

    var body: some View {
        // Для снимков на сборочном сервере тепло можно задать запуском: -warm 0.6
        let test = UserDefaults.standard.double(forKey: "warm")
        let journey = Journey(freed: test > 0 ? Int64(test * Double(Place.step)) : model.freed)

        VStack(spacing: 14) {
            ZStack(alignment: .bottom) {
                SceneryView(place: journey.place, warmth: journey.warmth)
                    .mask(LinearGradient(stops: [.init(color: .black, location: 0.72), .init(color: .clear, location: 1)],
                                         startPoint: .top, endPoint: .bottom))
                Ogonek(mood: .happy, glow: 0.45 + 0.4 * journey.warmth)
                    .frame(width: 150, height: 150)
            }
            .frame(height: 380)

            VStack(spacing: 8) {
                Text(journey.finished ? journey.place.thawed : journey.place.name)
                    .font(.system(.largeTitle, design: .serif).weight(.semibold))
                if !journey.finished {
                    ProgressView(value: journey.warmth).tint(.coral).frame(width: 190)
                    Text("Освободите \(journey.left.fileSize), и здесь станет тепло")
                        .font(.subheadline).foregroundStyle(.secondary)
                }
                Text(model.loading && !model.loadedOnce
                     ? "Читаю галерею…"
                     : "\(files(model.assets.count)) · свободно \(free.fileSize) из \(total.fileSize)")
                    .font(.footnote).foregroundStyle(.secondary)
                    .accessibilityIdentifier("summary")
            }
            .multilineTextAlignment(.center)
            .padding(.horizontal, 24)
        }
        .frame(maxWidth: .infinity)
        .task(id: model.assets.count) {
            let keys: Set<URLResourceKey> = [.volumeTotalCapacityKey, .volumeAvailableCapacityForImportantUsageKey]
            if let values = try? URL.homeDirectory.resourceValues(forKeys: keys) {
                free = values.volumeAvailableCapacityForImportantUsage ?? 0
                total = Int64(values.volumeTotalCapacity ?? 0)
            }
        }
    }
}
