import Photos
import XCTest
@testable import PhotoSweep

/// Правила безопасности проверяются на настоящей галерее симулятора.
/// Само удаление здесь подменено: тесты смотрят, какие файлы программа просит удалить.
@MainActor
final class SafetyTests: XCTestCase {
    private var model: AppModel!
    private var requested: [[String]] = []

    override func setUp() async throws {
        for name in ["marked", "kept", "freed", "settled"] { Disk.save([String](), "test-" + name) }
        model = AppModel(store: "test-")
        model.trial = true
        requested = []
        model.remover = { [unowned self] list in self.requested.append(list.map(\.localIdentifier)) }
        await model.reload()
        XCTAssertGreaterThanOrEqual(model.assets.count, 12, "Нужны учебные фото и доступ к галерее")
    }

    override func tearDown() async throws {
        UserDefaults.standard.removeObject(forKey: "trial")
    }

    private var ids: [String] { model.assets.map(\.localIdentifier) }

    func testOnlyMarkedIsSentToDelete() async throws {
        let chosen = Set(ids.shuffled().prefix(3))
        model.mark(Array(chosen))
        let result = try await model.deleteMarked()
        XCTAssertEqual(requested.count, 1)
        XCTAssertEqual(Set(requested[0]), chosen)
        XCTAssertEqual(result.count, 3)
    }

    func testEmptyTrashDeletesNothing() async throws {
        _ = try await model.deleteMarked()
        XCTAssertTrue(requested.isEmpty)
    }

    func testUndoneFilesAreNeverDeleted() async throws {
        let list = ids
        model.mark([list[0], list[1], list[2], list[3]])
        model.unmark([list[0]])
        model.keep([list[1]])
        model.reset([list[2]])
        _ = try await model.deleteMarked()
        XCTAssertEqual(requested, [[list[3]]])
    }

    func testTrialModeLimitsDeletion() async throws {
        model.mark(ids)
        let all = ids.count
        _ = try await model.deleteMarked()
        XCTAssertEqual(requested[0].count, AppModel.trialLimit)
        XCTAssertEqual(model.marked.count, all - AppModel.trialLimit)
        model.trial = false
        _ = try await model.deleteMarked()
        XCTAssertEqual(requested[1].count, all - AppModel.trialLimit)
    }

    func testCancelChangesNothing() async throws {
        let chosen = Array(ids.prefix(4))
        model.mark(chosen)
        model.remover = { _ in throw PHPhotosError(.userCancelled) }
        do {
            _ = try await model.deleteMarked()
            XCTFail("Отмена должна прерывать удаление")
        } catch {}
        XCTAssertEqual(model.marked, Set(chosen))
        XCTAssertEqual(model.freed, 0)
    }

    /// Если из галереи ничего не пропало, самопроверка обязана это заметить.
    func testSelfCheckNoticesMismatch() async throws {
        model.mark([ids[0]])
        let result = try await model.deleteMarked()
        XCTAssertFalse(result.exact)
    }

    func testKeepBestAlwaysLeavesOne() {
        for _ in 0..<300 {
            let group = Array(ids.shuffled().prefix(Int.random(in: 2...8)))
            model.mark(Array(group.shuffled().prefix(Int.random(in: 0...group.count))))
            let best = group.randomElement()!
            model.keepBest(best, of: group)
            XCTAssertFalse(model.marked.contains(best))
            XCTAssertTrue(model.kept.contains(best))
            XCTAssertEqual(group.filter { !model.marked.contains($0) }, [best])
            model.reset(group)
        }
    }

    func testRandomActionsDeleteNothing() {
        let before = AppModel.libraryIDs()
        var expected: Set<String> = []
        for _ in 0..<3000 {
            let some = Array(ids.shuffled().prefix(Int.random(in: 1...4)))
            switch Int.random(in: 0...4) {
            case 0: model.mark(some); expected.formUnion(some)
            case 1: model.unmark(some); expected.subtract(some)
            case 2: model.keep(some); expected.subtract(some)
            case 3: model.reset(some); expected.subtract(some)
            default:
                model.toggle(some[0])
                if !expected.insert(some[0]).inserted { expected.remove(some[0]) }
            }
            XCTAssertEqual(model.marked, expected)
            XCTAssertTrue(model.marked.isDisjoint(with: model.kept))
        }
        XCTAssertTrue(requested.isEmpty)
        XCTAssertEqual(AppModel.libraryIDs(), before)
    }

    func testMarksSurviveRestart() {
        let chosen = Set(ids.prefix(5))
        model.mark(Array(chosen))
        model.keep([ids[6]])
        model.saveNow()
        let next = AppModel(store: "test-")
        XCTAssertEqual(next.marked, chosen)
        XCTAssertEqual(next.kept, [ids[6]])
    }

    /// Учебный набор: у трёх картинок 1200 точек есть сжатая копия 800 точек.
    func testCopiesAreFoundAndNotMixed() {
        let list = Array(model.assets.reversed()).filter { $0.mediaType == .image }
        let found = Analyzer.process(0..<list.count, of: list)
        XCTAssertGreaterThanOrEqual(found.count, 12)
        let groups = Grouper.copies(list, found)
        for group in groups { print("КОПИИ:", group.assets.map { "\($0.pixelWidth)x\($0.pixelHeight)" }) }
        let pairs = groups.filter { group in group.assets.contains { $0.pixelWidth == 800 } }
        XCTAssertEqual(pairs.count, 3)
        for group in pairs {
            XCTAssertEqual(group.assets.filter { $0.pixelWidth == 800 }.count, 1, "Смешались разные картинки")
            XCTAssertTrue(group.assets.contains { $0.pixelWidth == 1200 })
            XCTAssertLessThanOrEqual(group.assets.count, 3, "В группу попало лишнее")
        }
    }

    /// RAW никогда не попадает в один запрос с обычными файлами.
    func testRawIsDeletedSeparately() {
        let list = Array(model.assets.prefix(6))
        let raw = Set([list[1], list[4]].map(\.localIdentifier))
        let first = AppModel.batch(list, raw: raw, limit: .max)
        XCTAssertEqual(first, [list[0], list[2], list[3], list[5]])
        XCTAssertEqual(AppModel.batch(list, raw: raw, limit: 3), [list[0], list[2], list[3]])
        XCTAssertEqual(AppModel.batch([list[1], list[4]], raw: raw, limit: .max), [list[1], list[4]])
    }

    /// Из копий остаётся оригинал, а не сжатая версия.
    func testBestCopyIsTheLargest() {
        let scanner = Scanner()
        let pictures = model.assets.filter { $0.mediaType == .image && !$0.isFavorite }
        let biggest = pictures.map { $0.pixelWidth * $0.pixelHeight }.max()!
        for _ in 0..<50 {
            let best = scanner.best(pictures.shuffled(), copies: true)!
            XCTAssertEqual(best.pixelWidth * best.pixelHeight, biggest)
        }
    }

    func testJourney() {
        XCTAssertEqual(Journey(freed: 0).warmth, 0)
        XCTAssertEqual(Journey(freed: Place.step / 2).warmth, 0.5, accuracy: 0.001)
        XCTAssertEqual(Journey(freed: Place.step).index, 1)
        XCTAssertTrue(Journey(freed: Place.step * 8).finished)
        XCTAssertEqual(Journey(freed: Place.step * 100).index, 7)
    }

    /// Сезоны: смена каждые три месяца, прошлый сезон становится звездой. Те же проверки, что в Android (SeasonTest.kt).
    func testSeasons() {
        func s(_ y: Int, _ m: Int, _ d: Int = 15) -> Season {
            Season.of(Calendar(identifier: .gregorian).date(from: DateComponents(year: y, month: m, day: d, hour: 12))!)
        }
        XCTAssertEqual(s(2026, 12).kind, .winter)
        XCTAssertEqual(s(2026, 12), s(2027, 2, 28))
        XCTAssertEqual(s(2027, 3, 1).kind, .spring)
        XCTAssertEqual(s(2027, 11, 30).kind, .autumn)
        XCTAssertEqual(s(2027, 3).id, s(2027, 1).id + 1)
        let (first, none) = SeasonState(id: 0, base: 0, stars: []).rolled(total: 12_000_000_000, now: s(2026, 12))
        XCTAssertNil(none)
        XCTAssertEqual(first.freed(12_000_000_000), 12_000_000_000)
        let winter = SeasonState(id: s(2027, 1).id, base: 2_000_000_000, stars: [])
        let (spring, star) = winter.rolled(total: 24_000_000_000, now: s(2027, 3))
        XCTAssertEqual(star, SeasonStar(season: winter.id, freed: 22_000_000_000))
        XCTAssertEqual(star?.places, 4)
        XCTAssertEqual(spring.freed(24_000_000_000), 0)
        XCTAssertEqual(spring.stars.count, 1)
        let (_, empty) = SeasonState(id: s(2027, 1).id, base: 5, stars: []).rolled(total: 5, now: s(2027, 7))
        XCTAssertNil(empty)
    }

    func testSettledGroupsAreRemembered() {
        let group = Array(ids.prefix(3))
        model.mark([group[0]])
        model.keepUnmarked(of: group)
        XCTAssertEqual(model.marked, [group[0]])
        XCTAssertEqual(model.kept, [group[1], group[2]])
        model.saveNow()
        XCTAssertEqual(AppModel(store: "test-").settled, Set(group))
    }

    func testScreenshotsAndVideosAreSorted() async {
        XCTAssertGreaterThanOrEqual(model.videos.count, 3)
        XCTAssertTrue(model.videos.allSatisfy { $0.mediaType == .video })
        XCTAssertEqual(model.screenshotMonths.reduce(0) { $0 + $1.assets.count }, model.screenshots.count)
        XCTAssertEqual(model.months.reduce(0) { $0 + $1.assets.count }, model.assets.count)
        await model.scanVideos()
        for video in model.videos { XCTAssertGreaterThan(model.sizes[video.localIdentifier] ?? 0, 0) }
    }
}

/// Поиск копий без галереи: точность и скорость на большом числе снимков.
final class CopySearchTests: XCTestCase {
    private func random() -> [UInt64] { (0..<4).map { _ in .random(in: .min ... .max) } }

    private func flip(_ hash: [UInt64], _ count: Int) -> [UInt64] {
        var out = hash
        for bit in Array(0..<256).shuffled().prefix(count) { out[bit / 64] ^= 1 << UInt64(bit % 64) }
        return out
    }

    func testFindsEveryCopyWithinLimit() {
        for _ in 0..<2000 {
            let hash = random()
            let a = CopyInfo(hash: hash, width: 4000, height: 3000, date: nil)
            let near = CopyInfo(hash: flip(hash, .random(in: 0...Grouper.allowed)), width: 800, height: 600, date: nil)
            let far = CopyInfo(hash: flip(hash, .random(in: (Grouper.allowed + 1)...60)), width: 800, height: 600, date: nil)
            XCTAssertEqual(Grouper.copyGroups([a, near]).count, 1)
            XCTAssertTrue(Grouper.copyGroups([a, far]).isEmpty)
        }
    }

    func testBurstIsNotACopy() {
        let now = Date()
        let a = CopyInfo(hash: random(), width: 4000, height: 3000, date: now)
        var b = a
        b.date = now.addingTimeInterval(2)
        XCTAssertTrue(Grouper.copyGroups([a, b]).isEmpty, "Кадры серии нельзя считать копиями")
        b.date = now
        XCTAssertEqual(Grouper.copyGroups([a, b]).count, 1)
        b.date = now.addingTimeInterval(86400)
        XCTAssertEqual(Grouper.copyGroups([a, b]).count, 1)
    }

    /// Каждый снимок похож только на соседа: в одну группу вся цепочка попасть не должна.
    func testSeriesIsNotAChain() {
        let chain = (0..<12).map { i in
            Dictionary(uniqueKeysWithValues: (max(0, i - 5)..<max(i, 0)).map { ($0, Float(i - $0) * 0.3) })
        }
        let groups = Grouper.seriesGroups(chain, limit: 0.4)
        XCTAssertEqual(groups, [[0, 1], [2, 3], [4, 5], [6, 7], [8, 9], [10, 11]])
        // Настоящая серия остаётся целой, даже если она длиннее пяти кадров.
        let series = (0..<12).map { i in
            Dictionary(uniqueKeysWithValues: (max(0, i - 5)..<max(i, 0)).map { ($0, Float(0.2)) })
        }
        XCTAssertEqual(Grouper.seriesGroups(series, limit: 0.4), [Array(0..<12)])
        XCTAssertTrue(Grouper.seriesGroups(series, limit: 0.1).isEmpty)
    }

    /// Два кадра серии похожи на одну и ту же сжатую копию, но вместе попасть не должны.
    func testBurstIsNotJoinedThroughCopy() {
        let now = Date(), hash = random()
        let a = CopyInfo(hash: hash, width: 4000, height: 3000, date: now)
        let b = CopyInfo(hash: flip(hash, 3), width: 4000, height: 3000, date: now.addingTimeInterval(2))
        let small = CopyInfo(hash: hash, width: 1600, height: 1200, date: nil)
        let groups = Grouper.copyGroups([a, b, small])
        XCTAssertEqual(groups.count, 1)
        XCTAssertEqual(groups.first?.count, 2)
        XCTAssertEqual(groups.first?.contains(2), true)
    }

    func testSixtyThousandPhotosAreFast() {
        var infos = (0..<60_000).map { _ in CopyInfo(hash: random(), width: 4032, height: 3024, date: nil) }
        for i in 0..<3000 { infos.append(CopyInfo(hash: flip(infos[i * 7].hash, 3), width: 1600, height: 1200, date: nil)) }
        // Неудобный случай: у тысяч снимков одинаковый верх кадра.
        for i in 0..<5000 { infos[30_000 + i].hash[0] = 0x0F0F_1234_5678_F0F0 }
        let start = Date()
        let groups = Grouper.copyGroups(infos)
        let time = Date().timeIntervalSince(start)
        print("СКОРОСТЬ: 63000 снимков за \(time) с")
        XCTAssertEqual(groups.count, 3000)
        XCTAssertLessThan(time, 60)
    }
}

/// Запускается последним: добавляет в галерею симулятора тысячи картинок.
@MainActor
final class LargeLibraryTests: XCTestCase {
    func testThousandsOfPhotos() async throws {
        var data: [Data] = []
        for i in 0..<40 {
            let size = CGSize(width: 320, height: 240)
            let format = UIGraphicsImageRendererFormat()
            format.scale = 1
            let image = UIGraphicsImageRenderer(size: size, format: format).image { context in
                for k in 0..<30 {
                    UIColor(hue: CGFloat((i * 31 + k * 17) % 100) / 100, saturation: 0.7, brightness: 0.9, alpha: 1).setFill()
                    context.fill(CGRect(x: (k * 53 + i * 29) % 320, y: (k * 37 + i * 41) % 240, width: 70, height: 50))
                }
            }
            data.append(image.jpegData(compressionQuality: 0.8)!)
        }
        let pictures = data
        for part in 0..<15 {
            try await PHPhotoLibrary.shared().performChanges {
                for i in 0..<200 {
                    let request = PHAssetCreationRequest.forAsset()
                    request.addResource(with: .photo, data: pictures[i % pictures.count], options: nil)
                    request.creationDate = Date().addingTimeInterval(-Double(part * 200 + i) * 20_000)
                }
            }
        }
        let model = AppModel(store: "test-")
        let start = Date()
        await model.reload()
        let time = Date().timeIntervalSince(start)
        print("СКОРОСТЬ: галерея из \(model.assets.count) файлов прочитана за \(time) с")
        XCTAssertGreaterThanOrEqual(model.assets.count, 3000)
        XCTAssertLessThan(time, 20)
    }
}
