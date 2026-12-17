import Photos
import SwiftUI
import Vision

/// Что запоминаем о каждом снимке, чтобы не считать заново.
struct PhotoPrint: Codable {
    var hash: [UInt64]      // 256 бит: грубый рисунок снимка
    var near: [String: Float] = [:]  // насколько похожи снятые чуть раньше: 0 - одинаковые
    var score: Float?       // оценка качества от iOS 18+
}

struct PhotoGroup: Identifiable {
    let id: String
    let assets: [PHAsset]
    let ids: [String]
}

// MARK: - Анализ одного снимка (вне главного потока)

enum Analyzer {
    /// Сравниваем только со снятым за последние 10 минут.
    static let window: TimeInterval = 600
    static let neighbours = 5

    static func process(_ range: Range<Int>, of list: [PHAsset]) -> [String: PhotoPrint] {
        var prints: [Int: VNFeaturePrintObservation] = [:]
        var out: [String: PhotoPrint] = [:]

        for i in range {
            if Task.isCancelled { break }
            autoreleasepool {
                let asset = list[i]
                guard let image = thumbnail(asset) else { return }
                var result = PhotoPrint(hash: hash(image), score: score(image))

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
                                if (try? mine.computeDistance(&d, to: theirs)) != nil {
                                    result.near[other.localIdentifier] = d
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

/// Всё, что нужно для поиска копий, без обращений к галерее.
struct CopyInfo {
    var hash: [UInt64]
    var width: Int
    var height: Int
    var date: Date?
}

enum Grouper {
    /// Сколько точек из 256 может отличаться у копии. Подобрано на 260 картинках:
    /// находит 96-98 % сжатых копий и не путает разные снимки.
    static let allowed = 7

    static func similar(_ list: [PHAsset], _ cache: [String: PhotoPrint], limit: Float) -> [PhotoGroup] {
        let ids = list.map(\.localIdentifier)
        var index: [String: Int] = [:]
        for (i, id) in ids.enumerated() { index[id] = i }
        let near = ids.map { id in
            var out: [Int: Float] = [:]
            for (other, d) in cache[id]?.near ?? [:] { if let j = index[other] { out[j] = d } }
            return out
        }
        return build(seriesGroups(near, limit: limit), list, ids)
    }

    /// Снимок входит в серию, только если похож на всех её соседей, а не на одного:
    /// иначе по цепочке «каждый чуть похож на предыдущий» склеились бы совсем разные кадры.
    static func seriesGroups(_ near: [[Int: Float]], limit: Float) -> [[Int]] {
        var groups: [[Int]] = []
        var place: [Int: Int] = [:]
        for i in near.indices {
            let close = near[i].filter { $0.key < i && $0.value <= limit }
                .sorted { ($0.value, $1.key) < ($1.value, $0.key) }
            let home = close.compactMap { place[$0.key] }.first { g in
                near[i].allSatisfy { place[$0.key] != g || $0.value <= limit }
            }
            if let home {
                groups[home].append(i)
                place[i] = home
            } else {
                place[i] = groups.count
                groups.append([i])
            }
        }
        return groups.filter { $0.count > 1 }
    }

    static func copies(_ list: [PHAsset], _ cache: [String: PhotoPrint]) -> [PhotoGroup] {
        let ids = list.map(\.localIdentifier)
        let infos = list.indices.map { i in
            CopyInfo(hash: cache[ids[i]]?.hash ?? [], width: list[i].pixelWidth,
                     height: list[i].pixelHeight, date: list[i].creationDate)
        }
        return build(copyGroups(infos), list, ids)
    }

    static func copyGroups(_ infos: [CopyInfo]) -> [[Int]] {
        var sets = UnionFind(infos.count)
        // 256 точек делятся на 8 частей. Если отличий не больше 7,
        // хотя бы одна часть совпадёт полностью: сравниваем только такие пары.
        var buckets: [UInt64: [Int]] = [:]
        for (i, info) in infos.enumerated() where info.hash.count == 4 {
            // Почти однотонные снимки похожи на что угодно - пропускаем.
            let ones = info.hash.reduce(0) { $0 + $1.nonzeroBitCount }
            guard ones > 20, ones < 236 else { continue }
            for part in 0..<8 {
                let value = (info.hash[part / 2] >> UInt64(part % 2 * 32)) & 0xFFFF_FFFF
                guard value != 0, value != 0xFFFF_FFFF else { continue }
                buckets[UInt64(part) << 32 | value, default: []].append(i)
            }
        }
        for bucket in buckets.values where bucket.count > 1 {
            // В огромной корзине хватит ближайших соседей, иначе поиск затянется.
            let reach = bucket.count < 400 ? bucket.count : 100
            for a in 0..<(bucket.count - 1) {
                for b in (a + 1)..<min(bucket.count, a + reach) {
                    let i = bucket[a], j = bucket[b]
                    if isCopy(infos[i], infos[j]) { sets.join(i, j) }
                }
            }
        }
        // Копии сверяются с самым крупным снимком группы напрямую: цепочка «похож на похожего» не годится,
        // иначе через общую сжатую копию в одну группу попали бы разные кадры серии.
        return sets.groups().compactMap { members in
            let size = { (i: Int) in infos[i].width * infos[i].height }
            guard let main = members.max(by: { (size($0), $1) < (size($1), $0) }) else { return nil }
            let same = members.filter { $0 == main || isCopy(infos[main], infos[$0]) }
            return same.count > 1 ? same : nil
        }
    }

    static func isCopy(_ a: CopyInfo, _ b: CopyInfo) -> Bool {
        var diff = 0
        for k in 0..<4 { diff += (a.hash[k] ^ b.hash[k]).nonzeroBitCount }
        guard diff <= allowed else { return false }
        let x = Double(a.width) / Double(max(a.height, 1))
        let y = Double(b.width) / Double(max(b.height, 1))
        guard abs(x - y) < 0.02 else { return false }
        // Одинаковый размер и съёмка с разницей до 10 минут - это серия, а не копия:
        // на кадрах могли измениться взгляд или улыбка. Такие пары ищет раздел «Похожие кадры».
        if a.width == b.width, a.height == b.height, let p = a.date, let q = b.date {
            let gap = abs(p.timeIntervalSince(q))
            if gap > 0.01, gap < 600 { return false }
        }
        return true
    }

    /// Новые группы сверху.
    private static func build(_ groups: [[Int]], _ list: [PHAsset], _ ids: [String]) -> [PhotoGroup] {
        groups.map { $0.sorted() }
            .sorted { ($0.last ?? 0) > ($1.last ?? 0) }
            .map { members in
                PhotoGroup(id: ids[members[0]], assets: members.map { list[$0] }, ids: members.map { ids[$0] })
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
    /// Замер на 229 настоящих фото: 0.35 находит 96 % кадров серии, а из 26 тысяч пар
    /// разных фото даже при 0.5 не спутана ни одна.
    @Published var limit: Double = UserDefaults.standard.object(forKey: "limit") as? Double ?? 0.35 {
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
    /// У копий картинка одна и та же, поэтому решает размер: оригинал важнее сжатой копии.
    func best(_ assets: [PHAsset], copies: Bool = false) -> PHAsset? {
        assets.max { a, b in
            if a.isFavorite != b.isFavorite { return b.isFavorite }
            if copies {
                let p = a.pixelWidth * a.pixelHeight, q = b.pixelWidth * b.pixelHeight
                if p != q { return p < q }
                let live = a.mediaSubtypes.contains(.photoLive)
                if live != b.mediaSubtypes.contains(.photoLive) { return !live }
                // При равенстве остаётся более ранний.
                return (a.creationDate ?? .distantFuture) > (b.creationDate ?? .distantFuture)
            }
            let x = score(a), y = score(b)
            if abs(x - y) > 0.02 { return x < y }
            return a.pixelWidth * a.pixelHeight < b.pixelWidth * b.pixelHeight
        }
    }

    /// Программу сворачивают: не теряем проверенное.
    func saveNow() {
        guard running else { return }
        Task { await saveCache() }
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
