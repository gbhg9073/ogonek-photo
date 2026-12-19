import Photos
import SwiftUI
import UniformTypeIdentifiers

// MARK: - Хранение на диске

enum Disk {
    private static func url(_ name: String) -> URL {
        let dir = URL.applicationSupportDirectory
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appending(path: name + ".json")
    }

    static func load<T: Decodable>(_ name: String, as type: T.Type) -> T? {
        guard let data = try? Data(contentsOf: url(name)) else { return nil }
        return try? JSONDecoder().decode(type, from: data)
    }

    static func save<T: Encodable>(_ value: T, _ name: String) {
        guard let data = try? JSONEncoder().encode(value) else { return }
        try? data.write(to: url(name), options: .atomic)
    }
}

// MARK: - Месяц

struct Month: Identifiable {
    let id: String
    let assets: [PHAsset]

    /// Название в текущем языке: «Декабрь 2026», «December 2026».
    var title: String { I18n.monthTitle(Int(id) ?? 0) }
}

/// Порядок для «Все фото подряд».
enum Order: String, CaseIterable {
    case newest, oldest, biggest

    var title: String {
        switch self {
        case .newest: t("Сначала новые")
        case .oldest: t("Сначала старые")
        case .biggest: t("Сначала тяжёлые")
        }
    }
}

// MARK: - Основная модель

@MainActor
final class AppModel: ObservableObject {
    @Published var status = PHPhotoLibrary.authorizationStatus(for: .readWrite)
    @Published private(set) var loading = false
    @Published private(set) var loadedOnce = false
    /// Все фото и видео, новые сверху.
    @Published private(set) var assets: [PHAsset] = []
    @Published private(set) var months: [Month] = []
    @Published private(set) var videos: [PHAsset] = []
    @Published private(set) var screenshots: [PHAsset] = []
    @Published private(set) var screenshotMonths: [Month] = []
    /// Внутренняя корзина: отмечено, но ещё не удалено.
    @Published private(set) var marked: Set<String> = []
    /// Просмотрено и оставлено.
    @Published private(set) var kept: Set<String> = []
    /// Группы похожих, по которым решение уже принято.
    @Published private(set) var settled: Set<String> = []
    @Published private(set) var sizes: [String: Int64] = [:]
    @Published private(set) var screenRecordings: Set<String> = []
    /// Снимки RAW: на некоторых из них системное удаление зависает, поэтому они идут отдельно.
    @Published private(set) var raw: Set<String> = []
    /// Идёт подсчёт размеров (для видео или для сортировки «Сначала тяжёлые»).
    @Published private(set) var sizeProgress: Double?
    /// Сколько всего освобождено за всё время: это тепло для мира Огонька.
    @Published private(set) var freed: Int64 = 0
    /// Сезоны: каждые три месяца мир снова засыпает, а прошлый сезон становится звездой на небе.
    @Published private(set) var seasons = SeasonState(id: 0, base: 0, stars: [])
    /// Сезон только что сменился: показываем праздник со звездой.
    @Published var seasonFinale: SeasonStar?
    /// Освобождено в текущем сезоне: это тепло для мира Огонька.
    var seasonFreed: Int64 { seasons.freed(freed) }
    var season: Season { Season(id: seasons.id) }

    /// Проверить, не пришёл ли новый сезон (при запуске и при каждом возвращении в программу).
    func checkSeason(_ now: Season = .now) {
        let (next, star) = seasons.rolled(total: freed, now: now)
        guard next != seasons else { return }
        seasons = next
        Disk.save(seasons, store + "seasons")
        if let star { seasonFinale = star }
    }

    /// Для проверок: будто прошлый сезон закончился, а в нём освободили gb гигабайт; extra — ещё звёзды на небе.
    func demoSeason(gb: Int, extra: Int) {
        let now = Season.now
        let sample: [Int64] = [3, 22, 41, 1, 9, 30, 0, 15, 44, 6, 18, 2]
        let stars = extra > 0 ? (1...extra).reversed().map {
            SeasonStar(season: now.id - 1 - $0, freed: sample[($0 - 1) % sample.count] * 1_000_000_000 + 400_000_000)
        } : []
        seasons = SeasonState(id: now.id - 1, base: freed - Int64(gb) * 1_000_000_000, stars: stars)
        checkSeason(now)
    }

    private(set) var byID: [String: PHAsset] = [:]
    private var saveTask: Task<Void, Never>?

    /// Пробный режим: за один раз удаляется не больше 10 файлов.
    @Published var trial = UserDefaults.standard.object(forKey: "trial") as? Bool ?? true {
        didSet { UserDefaults.standard.set(trial, forKey: "trial") }
    }
    static let trialLimit = 10

    /// Единственное место, где что-то удаляется из галереи. В тестах подменяется.
    var remover: ([PHAsset]) async throws -> Void = { try await AppModel.remove($0) }

    /// Вне главного потока: системное окно не должно ждать программу, а программа - окно.
    nonisolated private static func remove(_ list: [PHAsset]) async throws {
        try await withCheckedThrowingContinuation { (done: CheckedContinuation<Void, Error>) in
            PHPhotoLibrary.shared().performChanges({
                PHAssetChangeRequest.deleteAssets(list as NSArray)
            }, completionHandler: { ok, error in
                if ok { done.resume() } else { done.resume(throwing: error ?? PHPhotosError(.userCancelled)) }
            })
        }
    }

    /// Приставка к именам файлов: у тестов свои отметки.
    private let store: String

    init(store: String = "") {
        self.store = store
        // Запуск с -reset YES нужен тестам: начать без прежних отметок.
        if store.isEmpty, UserDefaults.standard.bool(forKey: "reset") {
            saveNow()
            seasons = SeasonState(id: Season.now.id, base: 0, stars: [])
            Disk.save(seasons, store + "seasons")
            // -seasonDemo 22 -stars 7: будто сезон сменился (22 ГБ в прошлом) и на небе уже семь звёзд.
            if UserDefaults.standard.object(forKey: "seasonDemo") != nil {
                demoSeason(gb: UserDefaults.standard.integer(forKey: "seasonDemo"), extra: UserDefaults.standard.integer(forKey: "stars"))
            }
            return
        }
        marked = Disk.load(store + "marked", as: Set<String>.self) ?? []
        kept = Disk.load(store + "kept", as: Set<String>.self) ?? []
        settled = Disk.load(store + "settled", as: Set<String>.self) ?? []
        freed = Disk.load(store + "freed", as: [Int64].self)?.first ?? 0
        seasons = Disk.load(store + "seasons", as: SeasonState.self) ?? SeasonState(id: 0, base: 0, stars: [])
        checkSeason()
    }

    var hasAccess: Bool { status == .authorized || status == .limited }

    func requestAccess() async {
        status = await PHPhotoLibrary.requestAuthorization(for: .readWrite)
        await reload()
    }

    // MARK: Загрузка

    private struct Loaded {
        var assets: [PHAsset] = []
        var months: [Month] = []
        var videos: [PHAsset] = []
        var screenshots: [PHAsset] = []
        var screenshotMonths: [Month] = []
        var byID: [String: PHAsset] = [:]
    }

    func reload() async {
        status = PHPhotoLibrary.authorizationStatus(for: .readWrite)
        guard hasAccess, !loading else { return }
        loading = true
        let result = await Task.detached(priority: .userInitiated) { Self.fetch() }.value
        assets = result.assets
        months = result.months
        videos = result.videos
        screenshots = result.screenshots
        screenshotMonths = result.screenshotMonths
        byID = result.byID
        // Отметки чистим только при полном доступе: при частичном
        // список неполный, и можно потерять всё отмеченное.
        if status == .authorized, !assets.isEmpty {
            let alive = marked.filter { byID[$0] != nil }
            if alive.count != marked.count { marked = alive; scheduleSave() }
        }
        loading = false
        loadedOnce = true
        loadSizes(for: Array(marked))
    }

    nonisolated private static func fetch() -> Loaded {
        let options = PHFetchOptions()
        options.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: false)]
        let found = PHAsset.fetchAssets(with: options)
        var out = Loaded()
        out.assets.reserveCapacity(found.count)

        let calendar = Calendar.current
        var order: [Int] = []
        var buckets: [Int: [PHAsset]] = [:]

        found.enumerateObjects { asset, _, _ in
            guard asset.mediaType == .image || asset.mediaType == .video else { return }
            out.assets.append(asset)
            out.byID[asset.localIdentifier] = asset
            if asset.mediaType == .video { out.videos.append(asset) }
            if asset.mediaSubtypes.contains(.photoScreenshot) { out.screenshots.append(asset) }
            var key = 0
            if let date = asset.creationDate {
                let parts = calendar.dateComponents([.year, .month], from: date)
                key = (parts.year ?? 0) * 100 + (parts.month ?? 0)
            }
            if buckets[key] == nil { order.append(key) }
            buckets[key, default: []].append(asset)
        }

        out.months = order.map { key in
            Month(id: String(key), assets: buckets[key] ?? [])
        }
        out.screenshotMonths = out.months.compactMap { month in
            let shots = month.assets.filter { $0.mediaSubtypes.contains(.photoScreenshot) }
            return shots.isEmpty ? nil : Month(id: month.id, assets: shots)
        }
        return out
    }

    // MARK: Отметки

    func mark(_ ids: [String]) {
        marked.formUnion(ids)
        kept.subtract(ids)
        loadSizes(for: ids)
        scheduleSave()
    }

    func unmark(_ ids: [String]) {
        marked.subtract(ids)
        scheduleSave()
    }

    func toggle(_ id: String) {
        if marked.contains(id) { unmark([id]) } else { mark([id]) }
    }

    func keep(_ ids: [String]) {
        kept.formUnion(ids)
        marked.subtract(ids)
        scheduleSave()
    }

    /// Один снимок группы остаётся всегда, остальные - в корзину.
    func keepBest(_ best: String, of ids: [String]) {
        mark(ids.filter { $0 != best })
        keep([best])
        settled.formUnion(ids)
    }

    /// Всё, что в группе не отмечено, остаётся.
    func keepUnmarked(of ids: [String]) {
        keep(ids.filter { !marked.contains($0) })
        settled.formUnion(ids)
    }

    /// Вернуть в состояние «ещё не просмотрено».
    func reset(_ ids: [String]) {
        kept.subtract(ids)
        marked.subtract(ids)
        scheduleSave()
    }

    func isNew(_ asset: PHAsset) -> Bool {
        !kept.contains(asset.localIdentifier) && !marked.contains(asset.localIdentifier)
    }

    var markedAssets: [PHAsset] {
        marked.compactMap { byID[$0] }
            .sorted { ($0.creationDate ?? .distantPast) > ($1.creationDate ?? .distantPast) }
    }

    var markedBytes: Int64 { marked.reduce(0) { $0 + (sizes[$1] ?? 0) } }

    private func scheduleSave() {
        saveTask?.cancel()
        saveTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(1))
            guard !Task.isCancelled else { return }
            self?.saveNow()
        }
    }

    func saveNow() {
        Disk.save(marked, store + "marked")
        Disk.save(kept, store + "kept")
        Disk.save(settled, store + "settled")
        Disk.save([freed], store + "freed")
    }

    // MARK: Размеры файлов

    struct FileInfo {
        var bytes: Int64 = 0
        var isScreenRecording = false
        var isRaw = false
    }

    nonisolated static func fileInfo(_ asset: PHAsset) -> FileInfo {
        var info = FileInfo()
        for resource in PHAssetResource.assetResources(for: asset) {
            if let number = resource.value(forKey: "fileSize") as? NSNumber {
                info.bytes += number.int64Value
            }
            if UTType(resource.uniformTypeIdentifier)?.conforms(to: .rawImage) == true { info.isRaw = true }
            let name = resource.originalFilename.lowercased()
            if name.hasPrefix("rpreplay") || name.hasPrefix("screenrecording") {
                info.isScreenRecording = true
            }
        }
        return info
    }

    private func loadSizes(for ids: [String]) {
        let need = ids.filter { sizes[$0] == nil }.compactMap { byID[$0] }
        guard !need.isEmpty else { return }
        Task {
            let found = await Task.detached(priority: .utility) {
                var out: [String: FileInfo] = [:]
                for asset in need { out[asset.localIdentifier] = Self.fileInfo(asset) }
                return out
            }.value
            sizes.merge(found.mapValues(\.bytes)) { _, new in new }
            raw.formUnion(found.filter(\.value.isRaw).keys)
        }
    }

    /// Узнаёт размеры всех видео, чтобы отсортировать их по весу.
    func scanVideos() async { await scanSizes(videos) }

    /// Узнаёт размеры всех файлов: нужно для порядка «Сначала тяжёлые».
    func scanAllSizes() async { await scanSizes(assets) }

    private func scanSizes(_ list: [PHAsset]) async {
        guard sizeProgress == nil else { return }
        let need = list.filter { sizes[$0.localIdentifier] == nil }
        guard !need.isEmpty else { return }
        sizeProgress = 0
        let step = 200
        var start = 0
        while start < need.count {
            let part = Array(need[start..<min(start + step, need.count)])
            let found = await Task.detached(priority: .userInitiated) {
                part.map { ($0.localIdentifier, Self.fileInfo($0)) }
            }.value
            var merged = sizes
            for (id, info) in found {
                merged[id] = info.bytes
                if info.isScreenRecording { screenRecordings.insert(id) }
                if info.isRaw { raw.insert(id) }
            }
            sizes = merged
            start += step
            sizeProgress = min(1, Double(start) / Double(need.count))
        }
        sizeProgress = nil
    }

    /// Все фото и видео в выбранном порядке.
    func ordered(_ order: Order) -> [PHAsset] {
        switch order {
        case .newest: assets
        case .oldest: Array(assets.reversed())
        case .biggest: assets.sorted { (sizes[$0.localIdentifier] ?? 0) > (sizes[$1.localIdentifier] ?? 0) }
        }
    }

    // MARK: Удаление

    struct Deletion {
        var count = 0
        var bytes: Int64 = 0
        /// Галерея сверена до и после: исчезли отмеченные файлы и только они.
        var exact = true
    }

    /// Что удалится следующим нажатием.
    var nextBatch: [PHAsset] { Self.batch(markedAssets, raw: raw, limit: trial ? Self.trialLimit : .max) }

    /// Сначала обычные файлы, RAW - отдельно и в последнюю очередь.
    nonisolated static func batch(_ list: [PHAsset], raw: Set<String>, limit: Int) -> [PHAsset] {
        let plain = list.filter { !raw.contains($0.localIdentifier) }
        return Array((plain.isEmpty ? list : plain).prefix(limit))
    }

    /// В корзине есть и обычные файлы, и RAW: RAW останутся на следующий раз.
    var rawWaits: Bool {
        let count = marked.intersection(raw).count
        return count > 0 && count < marked.count
    }

    var nextBatchBytes: Int64 { nextBatch.reduce(0) { $0 + (sizes[$1.localIdentifier] ?? 0) } }

    nonisolated static func libraryIDs() -> Set<String> {
        var ids: Set<String> = []
        PHAsset.fetchAssets(with: nil).enumerateObjects { asset, _, _ in ids.insert(asset.localIdentifier) }
        return ids
    }

    /// iOS сама покажет окно подтверждения.
    func deleteMarked() async throws -> Deletion {
        let list = nextBatch
        guard !list.isEmpty else { return Deletion() }
        // Если системное окно зависнет и программу закроют, отметки уже на диске.
        saveNow()
        let ids = Set(list.map(\.localIdentifier))
        let (before, bytes) = await Task.detached {
            (Self.libraryIDs(), list.reduce(Int64(0)) { $0 + Self.fileInfo($1).bytes })
        }.value

        try await remover(list)

        let after = await Task.detached { Self.libraryIDs() }.value
        marked.subtract(ids)
        freed += bytes
        saveNow()
        // Обновление могло начаться, пока было открыто системное окно: ждём его и читаем заново.
        while loading { try? await Task.sleep(for: .milliseconds(50)) }
        await reload()
        let exact = before.subtracting(ids).isSubset(of: after) && after.isDisjoint(with: ids)
        return Deletion(count: list.count, bytes: bytes, exact: exact)
    }
}

// MARK: - Мелочи

extension String {
    var capitalizedFirst: String { prefix(1).uppercased() + dropFirst() }
}

extension Int64 {
    /// Пока размер не посчитан, лучше промолчать, чем показать 0 кБ.
    var sizeSuffix: String { self > 0 ? " · " + fileSize : "" }
    var fileSize: String { formatted(.byteCount(style: .file).locale(I18n.locale)) }
}

func files(_ n: Int) -> String { plural(n, "файл", "файла", "файлов") }
