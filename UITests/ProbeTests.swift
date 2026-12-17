import XCTest

@MainActor
final class ProbeTests: XCTestCase {
    private let app = XCUIApplication()
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")

    private func probe(_ mode: String) {
        app.terminate()
        app.launchArguments = ["-probe", mode]
        app.launch()
        let ask = app.buttons["Разрешить доступ"]
        if ask.waitForExistence(timeout: 4) {
            ask.tap()
            let allow = springboard.buttons["Allow Full Access"]
            XCTAssertTrue(allow.waitForExistence(timeout: 60))
            allow.tap()
            app.terminate(); app.launch()
        }
        let start = Date()
        let alert = springboard.alerts.firstMatch
        let shown = alert.waitForExistence(timeout: 75)
        let time = Int(Date().timeIntervalSince(start))
        let state = app.staticTexts["probeState"].exists ? app.staticTexts["probeState"].label : "?"
        print("ОПЫТ \(mode): окно \(shown ? "появилось через \(time) с" : "НЕ появилось"), состояние: \(state)")
        if shown {
            alert.buttons.allElementsBoundByIndex.last?.tap()
            Thread.sleep(forTimeInterval: 4)
            print("ОПЫТ \(mode): после ответа: \(app.staticTexts["probeState"].exists ? app.staticTexts["probeState"].label : "?")")
        }
    }

    func test1Plain() { probe("plain-new") }
    func test2Old() { probe("plain-old") }
    func test3Thumb() { probe("plain-new-thumb") }
    func test4Anim() { probe("plain-new-anim") }
    func test5Main() { probe("main-new") }
    func test6Video() { probe("plain-new-video") }
    func test7All() { probe("main-new-thumb-anim") }
}
