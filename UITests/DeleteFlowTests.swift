import XCTest

/// Проходит весь путь пальцем: свайпы, отмена, корзина, системное окно, настоящее удаление.
@MainActor
final class DeleteFlowTests: XCTestCase {
    private let app = XCUIApplication()
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")

    override func setUp() async throws { continueAfterFailure = false }

    private func launch(_ screen: String, reset: Bool) {
        app.terminate()
        app.launchArguments = ["-screen", screen] + (reset ? ["-reset", "YES"] : [])
        app.launch()
        allowPhotos()
    }

    /// При первом запуске даём доступ к фото так же, как это сделает человек.
    private func allowPhotos() {
        let ask = app.buttons["Разрешить доступ"]
        guard ask.waitForExistence(timeout: 4) else { return }
        shot("0-первый-экран")
        ask.tap()
        let allow = systemButton(["Allow Full Access", "Allow Access to All Photos", "Разрешить полный доступ",
                                  "Полный доступ", "Разрешить доступ ко всем фото"])
        shot("0-запрос-доступа")
        XCTAssertNotNil(allow, "Нет системного запроса доступа")
        allow?.tap()
    }

    private func shot(_ name: String) {
        let picture = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        picture.name = name
        picture.lifetime = .keepAlways
        add(picture)
    }

    private func photoCount() -> Int {
        launch("home", reset: false)
        let text = app.staticTexts["summary"]
        XCTAssertTrue(text.waitForExistence(timeout: 20))
        let ready = expectation(for: NSPredicate(format: "label CONTAINS 'файл'"), evaluatedWith: text)
        wait(for: [ready], timeout: 30)
        return Int(text.label.prefix { $0.isNumber }) ?? -1
    }

    /// Кнопка системного окна iOS.
    private func systemButton(_ names: [String]) -> XCUIElement? {
        let wanted = NSPredicate(format: "label IN %@", names)
        for _ in 0..<150 {
            for place in [springboard, app] {
                let button = place.buttons.matching(wanted).firstMatch
                if button.exists { return button }
            }
            Thread.sleep(forTimeInterval: 1)
        }
        return nil
    }

    private func tap(_ label: String) {
        let button = app.buttons[label]
        XCTAssertTrue(button.waitForExistence(timeout: 15), "Нет кнопки \(label)")
        button.tap()
        Thread.sleep(forTimeInterval: 1)
    }

    /// Отдельный первый шаг: на сборочном сервере системный запрос иногда появляется через несколько минут.
    func testAccess() { XCTAssertGreaterThan(photoCount(), 5) }

    func testDeletesExactlyWhatWasMarked() throws {
        let before = photoCount()
        XCTAssertGreaterThan(before, 5)

        launch("months", reset: true)
        let month = app.cells.firstMatch
        XCTAssertTrue(month.waitForExistence(timeout: 30))
        month.tap()
        tap("Удалить")
        tap("Удалить")
        tap("Удалить")
        tap("Отменить")
        tap("Оставить")
        shot("1-свайпы")

        app.buttons["openTrash"].firstMatch.tap()
        let delete = app.buttons["deleteButton"]
        XCTAssertTrue(delete.waitForExistence(timeout: 10))
        XCTAssertTrue(delete.label.contains("2 файла"), delete.label)
        shot("2-корзина")

        // Сначала отказываемся: всё должно остаться.
        delete.tap()
        let refuse = systemButton(["Don’t Allow", "Don't Allow", "Не разрешать", "Cancel", "Отменить"])
        shot("3-окно-iOS")
        try XCTUnwrap(refuse, "Нет системного окна").tap()
        let enabled = expectation(for: NSPredicate(format: "isEnabled == true"), evaluatedWith: delete)
        wait(for: [enabled], timeout: 60)
        XCTAssertTrue(delete.label.contains("2 файла"), "После отказа корзина изменилась")

        // Теперь соглашаемся.
        delete.tap()
        try XCTUnwrap(systemButton(["Delete", "Удалить"]), "Нет кнопки удаления").tap()
        let exact = app.descendants(matching: .any)["exact"].firstMatch
        XCTAssertTrue(exact.waitForExistence(timeout: 90), "Самопроверка не прошла")
        Thread.sleep(forTimeInterval: 3)
        shot("4-готово")

        XCTAssertEqual(photoCount(), before - 2)
    }

    func testTrashSurvivesRestart() {
        launch("months", reset: true)
        let month = app.cells.firstMatch
        XCTAssertTrue(month.waitForExistence(timeout: 30))
        month.tap()
        tap("Удалить")
        Thread.sleep(forTimeInterval: 2)
        launch("trash", reset: false)
        let delete = app.buttons["deleteButton"]
        XCTAssertTrue(delete.waitForExistence(timeout: 30))
        XCTAssertTrue(delete.label.contains("1 файл"), delete.label)
    }

    private func trashBar(_ text: String) {
        let bar = app.buttons["trashBar"]
        XCTAssertTrue(bar.waitForExistence(timeout: 20), "Нет нижней кнопки корзины")
        XCTAssertTrue(bar.label.contains(text), bar.label)
    }

    func testEverySectionOpensFromHome() {
        launch("home", reset: true)
        for title in ["Тяжёлые видео", "Похожие кадры", "Копии", "Скриншоты", "По месяцам"] {
            let row = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", title)).firstMatch
            XCTAssertTrue(row.waitForExistence(timeout: 30), "Нет строки \(title)")
            if !row.isHittable { app.swipeUp() }
            row.tap()
            XCTAssertTrue(app.navigationBars[title].waitForExistence(timeout: 20), "Не открылся раздел \(title)")
            app.navigationBars.buttons.firstMatch.tap()
        }
        XCTAssertTrue(app.staticTexts["summary"].waitForExistence(timeout: 20))
    }

    func testVideosAreMarkedOneByOne() {
        launch("videos", reset: true)
        let row = app.buttons["videoRow"].firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 40), "Нет видео")
        Thread.sleep(forTimeInterval: 3)
        row.tap()
        trashBar("1 файл")
        shot("видео")
        row.tap()
        XCTAssertTrue(app.buttons["trashBar"].waitForNonExistence(timeout: 10))
        app.switches.firstMatch.switches.firstMatch.tap()
        Thread.sleep(forTimeInterval: 2)
        shot("видео-записи-экрана")
    }

    func testScreenshotsAreMarkedByMonth() {
        launch("screenshots", reset: true)
        let all = app.buttons["Отметить все"].firstMatch
        XCTAssertTrue(all.waitForExistence(timeout: 40), "Скриншоты не распознаны")
        all.tap()
        XCTAssertTrue(app.buttons["Снять"].firstMatch.waitForExistence(timeout: 10))
        trashBar("2 файла")
        shot("скриншоты")
        app.buttons["Снять"].firstMatch.tap()
        XCTAssertTrue(app.buttons["trashBar"].waitForNonExistence(timeout: 10))
    }

    func testCopiesKeepTheBestOne() {
        launch("copies", reset: true)
        let best = app.buttons["Оставить лучший"].firstMatch
        XCTAssertTrue(best.waitForExistence(timeout: 300), "Копии не нашлись")
        shot("копии")
        best.tap()
        trashBar("1 файл")
        shot("копии-после")
    }

    func testPhotoOpensFullScreen() {
        launch("months", reset: true)
        let month = app.cells.firstMatch
        XCTAssertTrue(month.waitForExistence(timeout: 30))
        month.tap()
        let card = app.descendants(matching: .any)["topCard"].firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 20))
        card.tap()
        let done = app.buttons["Готово"]
        XCTAssertTrue(done.waitForExistence(timeout: 20))
        Thread.sleep(forTimeInterval: 2)
        shot("крупно")
        done.tap()
        XCTAssertTrue(app.buttons["Удалить"].waitForExistence(timeout: 20))
        // Свайп пальцем влево кладёт в корзину, вправо - нет.
        card.swipeLeft(velocity: .fast)
        XCTAssertTrue(app.buttons["openTrash"].firstMatch.waitForExistence(timeout: 10), "Свайп влево не сработал")
        Thread.sleep(forTimeInterval: 1)
        app.descendants(matching: .any)["topCard"].firstMatch.swipeRight(velocity: .fast)
        Thread.sleep(forTimeInterval: 1)
        shot("после-свайпов")
        app.buttons["openTrash"].firstMatch.tap()
        let delete = app.buttons["deleteButton"]
        XCTAssertTrue(delete.waitForExistence(timeout: 20))
        XCTAssertTrue(delete.label.contains("1 файл"), delete.label)
    }

    func testDarkThemeAndLargeText() {
        XCUIDevice.shared.appearance = .dark
        defer { XCUIDevice.shared.appearance = .light }
        for screen in ["home", "videos", "months"] {
            launch(screen, reset: true)
            Thread.sleep(forTimeInterval: 3)
            shot("тёмная-\(screen)")
        }
        XCUIDevice.shared.appearance = .light
        app.terminate()
        app.launchArguments = ["-screen", "home", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityL"]
        app.launch()
        XCTAssertTrue(app.staticTexts["summary"].waitForExistence(timeout: 30))
        shot("крупный-шрифт")
    }
}
