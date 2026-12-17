import XCTest

@MainActor
final class ProbeTests: XCTestCase {
    private let app = XCUIApplication()
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")

    private var shown: [String] {
        springboard.alerts.allElementsBoundByIndex.map { $0.label }
    }

    private func probe(_ mode: String) {
        print("ОПЫТ \(mode): до запуска окна: \(shown)")
        app.terminate()
        app.launchArguments = ["-probe", mode]
        app.launch()
        let ask = app.buttons["Разрешить доступ"]
        if ask.waitForExistence(timeout: 6) {
            let start = Date()
            ask.tap()
            let allow = springboard.buttons["Allow Full Access"]
            XCTAssertTrue(allow.waitForExistence(timeout: 400))
            print("ОПЫТ \(mode): запрос доступа через \(Int(Date().timeIntervalSince(start))) с")
            allow.tap()
            Thread.sleep(forTimeInterval: 5)
        }
        let start = Date()
        let alert = springboard.alerts.firstMatch
        let found = alert.waitForExistence(timeout: 400)
        let time = Int(Date().timeIntervalSince(start))
        print("ОПЫТ \(mode): окно \(found ? "через \(time) с \(shown)" : "НЕ появилось"), состояние: \(state)")
        guard found else { return }
        alert.buttons.allElementsBoundByIndex.forEach { print("ОПЫТ кнопка \($0.label)") }
        alert.buttons["Delete"].tap()
        Thread.sleep(forTimeInterval: 20)
        print("ОПЫТ \(mode): после ответа: \(state)")
    }

    private var state: String {
        let text = app.staticTexts["probeState"]
        return text.exists ? text.label : "нет надписи: \(app.staticTexts.allElementsBoundByIndex.prefix(3).map { $0.label })"
    }

    func test1Plain() { probe("plain-new") }
    func test2All() { probe("main-new-thumb-anim") }
    func test3Video() { probe("plain-new-video") }
}
