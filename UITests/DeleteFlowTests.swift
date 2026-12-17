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
        for _ in 0..<20 {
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
        Thread.sleep(forTimeInterval: 2)
        XCTAssertTrue(delete.label.contains("2 файла"), "После отказа корзина изменилась")

        // Теперь соглашаемся.
        delete.tap()
        try XCTUnwrap(systemButton(["Delete", "Удалить"]), "Нет кнопки удаления").tap()
        let exact = app.descendants(matching: .any)["exact"].firstMatch
        XCTAssertTrue(exact.waitForExistence(timeout: 20), "Самопроверка не прошла")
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
}
