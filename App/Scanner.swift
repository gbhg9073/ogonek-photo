import Photos
import SwiftUI
import Vision

/// Что запоминаем о каждом снимке, чтобы не считать заново.
struct PhotoPrint: Codable {
    var hash: [UInt64]      // 256 бит: грубый рисунок снимка
    var link: String?       // самый похожий из снятых чуть раньше
    var distance: Float?    // насколько похож: 0 - одинаковые
    var score: Float?       // оценка качества от iOS 18+
}

struct PhotoGroup: Identifiable {
    let id: String
    let assets: [PHAsset]
}

// MARK: - Анализ одного снимка (вне главного потока)

enum Analyzer {
    /// Сравниваем только со снятым за последние 10 минут.
    static let window: TimeInterval = 600
    static let neighbours = 5
    static let maxDistance: Float = 0.8

    static func process(_ range: Range<Int>, of list: [PHAsset]) -> [String: PhotoPrint] {
        var prints: [Int: VNFeaturePrintObservation] = [:]
        var out: [String: PhotoPrint] = [:]

        for i in range {
            if Task.isCancelled { break }
            autoreleasepool {
                let asset = list[i]
                guard let image = thumbnail(asset) else { return }
                var result = PhotoPrint(hash: hash(image), link: nil, distance: nil, score: score(image))

                if !asset.mediaSubtypes.contains(.photoScreenshot),
                   let date = asset.creationDate,
                   let mine = print(image) {
                    prints[i] = mine
                    var j = i - 1
                    while j >= 0, j >= i - neighbours {
                        let other = list[j]
                        guard let earlier = other.creationDate,
                              date.timeIntervalSince(earlier) <= window else { break }
                        if !other.mediaSubtypes.contains(.photoScreenshot) {
                            if prints[j] == nil, let picture = thumbnail(other) {
                                prints[j] = print(picture)
                            }
                            if let theirs = prints[j] {
                                var d: Float = 0
                                if (try? mine.computeDistance(&d, to: theirs)) != nil,
                                   d < (result.distance ?? maxDistance) {
                                    result.distance = d
                                    result.link = other.localIdentifier
                                }
                            }
                        }
                        j -= 1
                    }
                }
                prints[i - neighbours] = nil
                out[asset.localIdentifier] = result
            }
        }
        return out
    }

    private static func thumbnail(_ asset: PHAsset) -> CGImage? {
        let options = PHImageRequestOptions()
        options.isSynchronous = true
        options.isNetworkAccessAllowed = false
        options.resizeMode = .fast
        var result: CGImage?
        PHImageManager.default().requestImage(
            for: asset, targetSize: CGSize(width: 300, height: 300),
            contentMode: .aspectFit, options: options
        ) { image, _ in
            result = image?.cgImage
        }
        return result
    }

    private static func print(_ image: CGImage) -> VNFeaturePrintObservation? {
        let request = VNGenerateImageFeaturePrintRequest()
        try? VNImageRequestHandler(cgImage: image).perform([request])
        return request.results?.first
    }

    private static func score(_ image: CGImage) -> Float? {
        guard #available(iOS 18.0, *) else { return nil }
        let request = VNCalculateImageAestheticsScoresRequest()
        try? VNImageRequestHandler(cgImage: image).perform([request])
        return request.results?.first?.overallScore
    }

    /// Снимок сжимается до 17×16 серых точек, каждая сравнивается с соседней.
    private static func hash(_ image: CGImage) -> [UInt64] {
        let w = 17, h = 16
        var pixels = [UInt8](repeating: 0, count: w * h)
        pixels.withUnsafeMutableBytes { buffer in
            guard let context = CGContext(
                data: buffer.baseAddress, width: w, height: h, bitsPerComponent: 8,
                bytesPerRow: w, space: CGColorSpaceCreateDeviceGray(),
                bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return }
            context.interpolationQuality = .high
            context.draw(image, in: CGRect(x: 0, y: 0, width: w, height: h))
        }
        var words = [UInt64](repeating: 0, count: 4)
        for y in 0..<h {
            for x in 0..<16 {
                let bit = y * 16 + x
                // Запас в 2 ступени, чтобы шум сжатия на ровном фоне не мешал.
                if Int(pixels[y * w + x]) > Int(pixels[y * w + x + 1]) + 2 {
                    words[bit / 64] |= 1 << UInt64(bit % 64)
                }
            }
        }
        return words
    }
}

// MARK: - Поиск групп

private struct UnionFind {
    private var parent: [Int]
    init(_ n: Int) { parent = Array(0..<n) }

    mutating func root(_ x: Int) -> Int {
        var x = x
        while parent[x] != x {
            parent[x] = parent[parent[x]]
            x = parent[x]
        }
        return x
    }

    mutating func join(_ a: Int, _ b: Int) {
        let x = root(a), y = root(b)
        if x != y { parent[x] = y }
    }

    mutating func groups() -> [[Int]] {
        var out: [Int: [Int]] = [:]
        for i in parent.indices { out[root(i), default: []].append(i) }
        return out.values.filter { $0.count > 1 }
    }
}

enum Grouper {
    static func similar(_ list: [PHAsset], _ cache: [String: PhotoPrint], limit: Float) -> [PhotoGroup] {
        var index: [String: Int] = [:]
        for (i, asset) in list.enumerated() { index[asset.localIdentifier] = i }
        var sets = UnionFind(list.count)
        for (i, asset) in list.enumerated() {
            guard let p = cache[asset.localIdentifier], let link = p.link,
                  let d = p.distance, d <= limit, let j = index[link] else { continue }
            sets.join(i, j)
        }
        return build(sets.groups(), list)
    }

    static func copies(_ list: [PHAsset], _ cache: [String: PhotoPrint]) -> [PhotoGroup] {
        struct Key: Hashable { let part: Int; let value: UInt64 }
        let allowed = 3  // отличий из 256
        var hashes: [Int: [UInt64]] = [:]
        var buckets: [Key: [Int]] = [:]
        for (i, asset) in list.enumerated() {
            guard let h = cache[asset.localIdentifier]?.hash, h.count == 4 else { continue }
            // Почти однотонные снимки похожи на что угодно - пропускаем.
            let ones = h.reduce(0) { $0 + $1.nonzeroBitCount }
            guard ones > 20, ones < 236 else { continue }
            hashes[i] = h
            for (part, value) in h.enumerated() where value != 0 && value != .max {
                buckets[Key(part: part, value: value), default: []].append(i)
            }
        }
        var sets = UnionFind(list.count)
        for bucket in buckets.values where bucket.count > 1 && bucket.count < 500 {
            for a in 0..<(bucket.count - 1) {
                for b in (a + 1)..<bucket.count {
                    let i = bucket[a], j = bucket[b]
                    guard let x = hashes[i], let y = hashes[j], sameShape(list[i], list[j]) else { continue }
                    var diff = 0
                    for k in 0..<4 { diff += (x[k] ^ y[k]).nonzeroBitCount }
                    if diff <= allowed { sets.join(i, j) }
                }
            }
        }
        return build(sets.groups(), list)
    }

    private static func sameShape(_ a: PHAsset, _ b: PHAsset) -> Bool {
        let x = Double(a.pixelWidth) / Double(max(a.pixelHeight, 1))
        let y = Double(b.pixelWidth) / Double(max(b.pixelHeight, 1))
        return abs(x - y) < 0.02
    }

    /// Новые группы сверху.
    private static func build(_ groups: [[Int]], _ list: [PHAsset]) -> [PhotoGroup] {
        groups.map { $0.sorted() }
            .sorted { ($0.last ?? 0) > ($1.last ?? 0) }
            .map { members in
                PhotoGroup(id: list[members[0]].localIdentifier, assets: members.map { list[$0] })
            }
    }
}

// MARK: - Управление проверкой

@MainActor
final class Scanner: ObservableObject {
    @Published private(set) var running = false
    @Published private(set) var done = 0
    @Published private(set) var total = 0
    /// Снимки, уменьшенных копий которых нет на телефоне.
    @Published private(set) var skipped = 0
    @Published private(set) var similar: [PhotoGroup] = []
    @Published private(set) var copies: [PhotoGroup] = []
    @Published private(set) var ready = false
    @Published var limit: Double = UserDefaults.standard.object(forKey: "limit") as? Double ?? 0.45 {
        didSet { UserDefaults.standard.set(limit, forKey: "limit") }
    }

    private var cache: [String: PhotoPrint] = [:]
    private var cacheLoaded = false
    private var task: Task<Void, Never>?

    /// От старых к новым: каждый снимок сравнивается с предыдущими.
    private static func images(_ assets: [PHAsset]) -> [PHAsset] {
        assets.reversed().filter { $0.mediaType == .image }
    }

    private func loadCache() async {
        guard !cacheLoaded else { return }
        cache = await Task.detached { Disk.load("prints", as: [String: PhotoPrint].self) ?? [:] }.value
        cacheLoaded = true
    }

    func start(_ assets: [PHAsset]) {
        guard !running else { return }
        running = true
        UIApplication.shared.isIdleTimerDisabled = true
        task = Task {
            await loadCache()
            let list = Self.images(assets)
            total = list.count
            done = list.reduce(0) { $0 + (cache[$1.localIdentifier] == nil ? 0 : 1) }
            skipped = 0

            var chunks: [Range<Int>] = []
            var i = 0
            while i < list.count {
                if cache[list[i].localIdentifier] != nil { i += 1; continue }
                var end = i
                while end < list.count, end - i < 48, cache[list[end].localIdentifier] == nil { end += 1 }
                chunks.append(i..<end)
                i = end
            }
            chunks.reverse()  // сначала свежие

            var finished = 0
            await withTaskGroup(of: (Int, [String: PhotoPrint]).self) { group in
                var next = chunks.makeIterator()
                for _ in 0..<3 {
                    guard let range = next.next() else { break }
                    group.addTask { (range.count, Analyzer.process(range, of: list)) }
                }
                for await (count, found) in group {
                    cache.merge(found) { _, new in new }
                    done += found.count
                    guard !Task.isCancelled else { continue }
                    skipped += count - found.count
                    finished += 1
                    if finished % 60 == 0 {
                        await saveCache()
                        await rebuild(list)
                    }
                    if let range = next.next() {
                        group.addTask { (range.count, Analyzer.process(range, of: list)) }
                    }
                }
            }
            await saveCache()
            await rebuild(list)
            running = false
            UIApplication.shared.isIdleTimerDisabled = false
        }
    }

    func stop() { task?.cancel() }

    /// Показать то, что нашли в прошлый раз, или применить новую строгость.
    func refresh(_ assets: [PHAsset]) async {
        await loadCache()
        let list = Self.images(assets)
        if !running {
            total = list.count
            done = list.reduce(0) { $0 + (cache[$1.localIdentifier] == nil ? 0 : 1) }
        }
        await rebuild(list)
    }

    func score(_ asset: PHAsset) -> Float { cache[asset.localIdentifier]?.score ?? 0 }

    /// Лучший кадр: сначала «Избранное», затем оценка iOS, затем размер в пикселях.
    func best(_ assets: [PHAsset]) -> PHAsset? {
        assets.max { a, b in
            if a.isFavorite != b.isFavorite { return b.isFavorite }
            let x = score(a), y = score(b)
            if abs(x - y) > 0.02 { return x < y }
            return a.pixelWidth * a.pixelHeight < b.pixelWidth * b.pixelHeight
        }
    }

    private func saveCache() async {
        let snapshot = cache
        await Task.detached(priority: .utility) { Disk.save(snapshot, "prints") }.value
    }

    private func rebuild(_ list: [PHAsset]) async {
        let snapshot = cache
        let border = Float(limit)
        let result = await Task.detached(priority: .userInitiated) {
            (Grouper.similar(list, snapshot, limit: border), Grouper.copies(list, snapshot))
        }.value
        similar = result.0
        copies = result.1
        ready = true
    }
}
