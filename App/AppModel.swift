import Photos
import SwiftUI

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
    let title: String
    let assets: [PHAsset]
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
    /// Внутренняя корзина: отмечено, но ещё не удалено.
    @Published private(set) var marked: Set<String> = []
    /// Просмотрено и оставлено.
    @Published private(set) var kept: Set<String> = []
    @Published private(set) var sizes: [String: Int64] = [:]
    @Published private(set) var screenRecordings: Set<String> = []
    @Published private(set) var videoProgress: Double?
    /// Сколько всего освобождено за всё время: это тепло для мира Огонька.
    @Published private(set) var freed: Int64 = 0

    private(set) var byID: [String: PHAsset] = [:]
    private var saveTask: Task<Void, Never>?

    init() {
        marked = Disk.load("marked", as: Set<String>.self) ?? []
        kept = Disk.load("kept", as: Set<String>.self) ?? []
        freed = Disk.load("freed", as: [Int64].self)?.first ?? 0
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

        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "ru_RU")
        formatter.dateFormat = "LLLL yyyy"
        out.months = order.map { key in
            let list = buckets[key] ?? []
            var title = "Без даты"
            if key != 0, let date = list.first?.creationDate {
                title = formatter.string(from: date).capitalizedFirst
            }
            return Month(id: String(key), title: title, assets: list)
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
        Disk.save(marked, "marked")
        Disk.save(kept, "kept")
        Disk.save([freed], "freed")
    }

    // MARK: Размеры файлов

    struct FileInfo {
        var bytes: Int64 = 0
        var isScreenRecording = false
    }

    nonisolated static func fileInfo(_ asset: PHAsset) -> FileInfo {
        var info = FileInfo()
        for resource in PHAssetResource.assetResources(for: asset) {
            if let number = resource.value(forKey: "fileSize") as? NSNumber {
                info.bytes += number.int64Value
            }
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
                var out: [String: Int64] = [:]
                for asset in need { out[asset.localIdentifier] = Self.fileInfo(asset).bytes }
                return out
            }.value
            sizes.merge(found) { _, new in new }
        }
    }

    /// Узнаёт размеры всех видео, чтобы отсортировать их по весу.
    func scanVideos() async {
        guard videoProgress == nil else { return }
        let need = videos.filter { sizes[$0.localIdentifier] == nil }
        guard !need.isEmpty else { return }
        videoProgress = 0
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
            }
            sizes = merged
            start += step
            videoProgress = min(1, Double(start) / Double(need.count))
        }
        videoProgress = nil
    }

    // MARK: Удаление

    /// iOS сама покажет окно подтверждения.
    func deleteMarked() async throws -> (count: Int, bytes: Int64) {
        let list = markedAssets
        let bytes = markedBytes
        guard !list.isEmpty else { return (0, 0) }
        try await PHPhotoLibrary.shared().performChanges {
            PHAssetChangeRequest.deleteAssets(list as NSArray)
        }
        marked.subtract(list.map(\.localIdentifier))
        freed += bytes
        saveNow()
        await reload()
        return (list.count, bytes)
    }
}

// MARK: - Мелочи

extension String {
    var capitalizedFirst: String { prefix(1).uppercased() + dropFirst() }
}

extension Int64 {
    var fileSize: String { ByteCountFormatter.string(fromByteCount: self, countStyle: .file) }
}

/// 1 файл, 2 файла, 5 файлов
func plural(_ n: Int, _ one: String, _ few: String, _ many: String) -> String {
    let a = n % 10, b = n % 100
    if a == 1 && b != 11 { return "\(n) \(one)" }
    if (2...4).contains(a) && !(12...14).contains(b) { return "\(n) \(few)" }
    return "\(n) \(many)"
}

func files(_ n: Int) -> String { plural(n, "файл", "файла", "файлов") }
