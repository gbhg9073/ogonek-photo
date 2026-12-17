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
        for name in ["marked", "kept", "freed"] { Disk.save([String](), "test-" + name) }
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
        let pairs = groups.filter { group in group.assets.contains { $0.pixelWidth == 800 } }
        XCTAssertEqual(pairs.count, 3)
        for group in pairs {
            XCTAssertEqual(group.assets.filter { $0.pixelWidth == 800 }.count, 1, "Смешались разные картинки")
            XCTAssertTrue(group.assets.contains { $0.pixelWidth == 1200 })
            XCTAssertLessThanOrEqual(group.assets.count, 3, "В группу попало лишнее")
        }
    }

    func testJourney() {
        XCTAssertEqual(Journey(freed: 0).warmth, 0)
        XCTAssertEqual(Journey(freed: Place.step / 2).warmth, 0.5, accuracy: 0.001)
        XCTAssertEqual(Journey(freed: Place.step).index, 1)
        XCTAssertTrue(Journey(freed: Place.step * 8).finished)
        XCTAssertEqual(Journey(freed: Place.step * 100).index, 7)
    }
}
