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
        tap("swipeDelete")
        tap("swipeDelete")
        tap("swipeDelete")
        tap("swipeUndo")
        tap("swipeKeep")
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
        tap("swipeDelete")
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
        for title in ["Тяжёлые видео", "Похожие кадры", "Копии", "Скриншоты", "По месяцам", "Все фото"] {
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
        // По умолчанию скриншоты листаются крупно; сетка - по кнопке.
        let mode = app.buttons["shotsMode"]
        XCTAssertTrue(mode.waitForExistence(timeout: 40), "Нет кнопки «Сеткой»")
        shot("скриншоты-крупно")
        mode.tap()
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
        let best = app.buttons["keepBest"].firstMatch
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
        XCTAssertTrue(app.buttons["swipeDelete"].waitForExistence(timeout: 20))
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

    /// Все фото подряд: два в корзину, в корзине касание открывает фото, «Не удалять» возвращает одно.
    func testAllPhotosAndTrashPreview() {
        launch("all", reset: true)
        tap("swipeDelete")
        tap("swipeDelete")
        tap("swipeKeep")
        shot("все-фото")
        app.buttons["openTrash"].firstMatch.tap()
        let delete = app.buttons["deleteButton"]
        XCTAssertTrue(delete.waitForExistence(timeout: 20))
        XCTAssertTrue(delete.label.contains("2 файла"), delete.label)
        shot("корзина-пояснение")
        let tile = app.descendants(matching: .any)["trashTile"].firstMatch
        XCTAssertTrue(tile.waitForExistence(timeout: 10))
        tile.tap()
        let restore = app.buttons["previewRestore"]
        XCTAssertTrue(restore.waitForExistence(timeout: 20), "Фото из корзины не открылось")
        shot("корзина-просмотр")
        restore.tap()
        let one = expectation(for: NSPredicate(format: "label CONTAINS '1 файл'"), evaluatedWith: delete)
        wait(for: [one], timeout: 20)
        // Зелёная стрелка на плитке тоже возвращает.
        app.buttons["restoreOne"].firstMatch.tap()
        XCTAssertTrue(delete.waitForNonExistence(timeout: 20), "Корзина не опустела")
    }

    /// Инструкция листается до конца, настройки открываются и меняют тему.
    func testGuideAndSettings() {
        app.terminate()
        app.launchArguments = ["-screen", "guide"]
        app.launch()
        let next = app.buttons["nextGuide"]
        XCTAssertTrue(next.waitForExistence(timeout: 20), "Нет инструкции")
        for i in 1...4 {
            shot("инструкция-\(i)")
            next.tap()
            Thread.sleep(forTimeInterval: 1.5)
        }
        shot("инструкция-5")
        XCTAssertEqual(next.label, "Начать")

        launch("settings", reset: false)
        XCTAssertTrue(app.descendants(matching: .any)["buddySwitch"].waitForExistence(timeout: 30), "Нет настроек")
        shot("настройки")
        app.buttons["theme_dark"].tap()
        Thread.sleep(forTimeInterval: 1.5)
        shot("настройки-тёмные")
        app.buttons["theme_system"].tap()
        app.buttons["openGuide"].tap()
        XCTAssertTrue(app.buttons["skipGuide"].waitForExistence(timeout: 10), "Инструкция из настроек не открылась")
        app.buttons["skipGuide"].tap()
    }

    /// Огонька на главном экране можно гладить: он считает касания.
    func testHeroOgonekCountsTaps() {
        app.terminate()
        app.launchArguments = ["-screen", "home", "-heroHold", "YES"]
        app.launch()
        allowPhotos()
        let hero = app.descendants(matching: .any)["heroOgonek"].firstMatch
        XCTAssertTrue(hero.waitForExistence(timeout: 30), "Нет Огонька")
        // Касаемся правой половины, как большим пальцем правой руки.
        for _ in 0..<12 { hero.coordinate(withNormalizedOffset: CGVector(dx: 0.75, dy: 0.5)).tap() }
        let count = app.descendants(matching: .any)["heroCount"].firstMatch
        XCTAssertTrue(count.waitForExistence(timeout: 5), "Нет счётчика")
        // Счётчик должен быть выше Огонька и левее пальца, а не под ним.
        XCTAssertLessThan(count.frame.maxY, hero.frame.minY - 10, "Счётчик лежит на Огоньке: \(count.frame) / \(hero.frame)")
        XCTAssertLessThan(count.frame.midX, hero.frame.midX - 30, "Счётчик не ушёл от пальца вбок: \(count.frame) / \(hero.frame)")
        shot("огонёк-игра")
        app.buttons["whatIsIt"].tap()
        XCTAssertTrue(app.buttons["Понятно"].waitForExistence(timeout: 10), "Нет объяснения мира")
        shot("мир-огонька")
        app.buttons["Понятно"].tap()
    }

    /// Двумя пальцами фото приближается; приближенное не улетает в корзину, а после возврата свайп снова работает.
    func testZoomInSwipeDeck() {
        launch("all", reset: true)
        let card = app.descendants(matching: .any)["topCard"].firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 30), "Нет карточки")
        Thread.sleep(forTimeInterval: 1)
        card.pinch(withScale: 2.5, velocity: 1)
        let badge = app.buttons["zoomBadge"]
        XCTAssertTrue(badge.waitForExistence(timeout: 5), "Щипок не приблизил фото")
        shot("приближение")
        card.swipeLeft()
        Thread.sleep(forTimeInterval: 1)
        XCTAssertFalse(app.buttons["openTrash"].exists, "Приближенное фото ушло в корзину")
        badge.tap()
        XCTAssertTrue(badge.waitForNonExistence(timeout: 5), "Значок приближения не исчез")
        Thread.sleep(forTimeInterval: 0.5)
        card.swipeLeft()
        XCTAssertTrue(app.buttons["openTrash"].firstMatch.waitForExistence(timeout: 5), "Свайп после возврата не сработал")
    }

    /// Смена сезона: праздник со звездой, потом главный экран с новым сезоном.
    func testSeasonFinale() {
        app.terminate()
        app.launchArguments = ["-screen", "home", "-reset", "YES", "-seasonDemo", "22", "-stars", "7"]
        app.launch()
        allowPhotos()
        let go = app.buttons["seasonGo"]
        XCTAssertTrue(go.waitForExistence(timeout: 30), "Нет праздника сезона")
        Thread.sleep(forTimeInterval: 4)
        shot("сезон-праздник")
        go.tap()
        XCTAssertTrue(app.descendants(matching: .any)["seasonLine"].firstMatch.waitForExistence(timeout: 10), "Нет строки сезона")
        Thread.sleep(forTimeInterval: 1)
        shot("сезон-главный")
        app.buttons["whatIsIt"].tap()
        XCTAssertTrue(app.buttons["Понятно"].waitForExistence(timeout: 10))
        shot("сезон-звёзды")
        app.buttons["Понятно"].tap()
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
