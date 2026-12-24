import XCTest

final class QuizTests: XCTestCase {
    var app = XCUIApplication()
    var tag = ""
    var bad = 0
    let t0 = Date()
    let probePath = "/tmp/quiz_probe.json"

    override func setUp() { continueAfterFailure = true; try? FileManager.default.removeItem(atPath: probePath) }

    func say(_ ok: Bool, _ what: String, _ more: String = "") {
        print("ПРОВЕРКА \(Int(Date().timeIntervalSince(t0))) [\(tag)] \(ok ? "OK  " : "СБОЙ") \(what) \(more)")
        if !ok { bad += 1; XCTFail("\(tag): \(what) \(more)") }
    }
    func info(_ s: String) { print("ПРОВЕРКА [\(tag)] ---- \(s)") }
    func probe() -> [String: Any] {
        guard let d = FileManager.default.contents(atPath: probePath) else { return [:] }
        return ((try? JSONSerialization.jsonObject(with: d)) as? [String: Any]) ?? [:]
    }
    func num(_ k: String) -> Double { (probe()[k] as? NSNumber)?.doubleValue ?? -99 }
    func str(_ k: String) -> String { probe()[k] as? String ?? "" }
    func until(_ sec: Double, _ f: () -> Bool) -> Bool {
        let end = Date().addingTimeInterval(sec)
        while Date() < end { if f() { return true }; Thread.sleep(forTimeInterval: 0.3) }
        return f()
    }
    func shot(_ n: String) {
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: "/tmp/shots/\(tag)_\(n).png"))
    }
    func tap(_ text: String, _ index: Int = 0) {
        let p = NSPredicate(format: "label CONTAINS %@", text)
        var q = app.webViews.buttons.matching(p)
        if !q.firstMatch.waitForExistence(timeout: 10) { q = app.webViews.staticTexts.matching(p) }
        let e = q.element(boundBy: index)
        guard e.waitForExistence(timeout: 10) else { say(false, "нет кнопки «\(text)»"); shot("нет_кнопки"); return }
        for _ in 0..<3 where !e.isHittable { app.webViews.firstMatch.swipeUp() }
        e.tap()
    }
    func at(_ r: Int, _ i: Int, _ step: Int, _ what: String) {
        let ok = until(12) { num("r") == Double(r) && num("i") == Double(i) && num("step") == Double(step) }
        say(ok, what, ok ? "" : "\(probe())")
        let w = str("wide"); if !w.isEmpty { say(false, "шире экрана: " + what, w) }
        if num("foot") > num("ih") + 1 { say(false, "счёт за экраном: " + what) }
    }
    func grows(_ k: String, _ what: String) {
        let ok = until(20) { num(k) > 0.8 }
        say(ok, what, "время \(num(k)), ошибка \(num("sndErr"))/\(num("vidErr"))")
    }

    func play(reopen: () -> Void) {
        say(until(60) { !probe().isEmpty && probe()["err"] == nil }, "страница открылась, скрипты работают", "\(probe())")
        Thread.sleep(forTimeInterval: 2)
        info("экран \(num("iw"))x\(num("ih"))"); shot("01_начало")
        tap("По командам"); Thread.sleep(forTimeInterval: 1); shot("02_команды")
        tap("Начать игру"); at(0, -1, 0, "игра началась")
        tap("Первый вопрос"); at(0, 0, 0, "вопрос с вариантами"); shot("03_вопрос")
        tap("Таймер"); say(until(8) { str("timer").contains("0:5") }, "таймер идёт", str("timer"))
        tap("Показать ответ"); at(0, 0, 1, "ответ открыт")
        tap("+1"); say(until(8) { str("scores").hasPrefix("1") }, "очко засчитано", str("scores"))
        tap("Меню"); Thread.sleep(forTimeInterval: 1); shot("04_меню")
        tap("Закрыть меню")
        reopen()
        say(until(60) { (probe()["resume"] as? Bool) == true }, "после закрытия предложено продолжить игру")
        shot("05_продолжить")
        tap("Продолжить прошлую"); at(0, 0, 1, "игра продолжилась с того же места")
        say(str("scores").hasPrefix("1"), "счёт сохранился", str("scores"))
        tap("Итоги раунда"); at(0, 1, 0, "итоги раунда")
        tap("Следующий раунд"); at(1, -1, 0, "раунд 2")
        tap("Первый вопрос"); at(1, 0, 0, "размытый кадр"); say(until(8) { num("img") > 0 }, "картинка загрузилась"); shot("06_кадр")
        tap("чётче"); at(1, 0, 1, "чётче"); tap("чётче"); at(1, 0, 2, "совсем чётко"); shot("07_чётко")
        tap("Показать ответ"); at(1, 0, 3, "ответ"); tap("Итоги раунда"); tap("Следующий раунд"); at(2, -1, 0, "раунд 3")
        tap("Первый вопрос"); at(2, 0, 0, "голос"); grows("snd", "голос играет сам"); shot("08_голос")
        tap("Показать ответ"); at(2, 0, 1, "сцена из фильма")
        let auto = until(15) { num("vid") > 0.8 }
        info("видео само запустилось: \(auto), на весь экран: \(probe()["fs"] ?? "?")"); shot("09_видео")
        say(num("vidErr") == 0 && num("vw") > 0, "видео читается", "ширина \(num("vw"))")
        say(auto, "видео запускается само", "время \(num("vid"))")
        if (probe()["fs"] as? Bool) == true { leaveFullscreen() }
        tap("Итоги раунда"); at(2, 1, 0, "итоги раунда 3"); tap("Следующий раунд"); at(3, -1, 0, "раунд 4")
        tap("Первый вопрос"); at(3, 0, 0, "мелодия"); grows("snd", "мелодия играет сама"); shot("10_мелодия")
        tap("Подсказка"); at(3, 0, 1, "подсказка"); grows("snd", "мелодия с голосом играет")
        tap("Показать ответ"); at(3, 0, 2, "ответ мелодии"); tap("Спеть вместе"); grows("snd", "«Спеть вместе» играет"); shot("11_ответ")
        XCUIDevice.shared.orientation = .landscapeLeft; Thread.sleep(forTimeInterval: 3); shot("12_боком")
        say(str("wide").isEmpty, "боком помещается", "\(num("iw"))x\(num("ih")) " + str("wide"))
        XCUIDevice.shared.orientation = .portrait; Thread.sleep(forTimeInterval: 3)
        tap("Итоги раунда"); say(until(8) { num("snd") < 0 }, "звук выключился при переходе")
        tap("Финал"); say(until(10) { num("r") == 4 }, "финал"); Thread.sleep(forTimeInterval: 1.5); shot("13_финал")
        info("ИТОГ: сбоев \(bad)")
    }
    func leaveFullscreen() {
        for k in 0..<4 {
            let b = app.buttons.matching(NSPredicate(format: "label IN {'Close','Done','Exit Full Screen','Закрыть','Готово'} OR identifier IN {'Close','Done'}")).firstMatch
            if b.waitForExistence(timeout: 2) && b.isHittable { b.tap() } else { app.windows.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap() }
            if until(4, { (probe()["fs"] as? Bool) == false }) { info("полный экран закрыт с попытки \(k + 1)"); return }
        }
        say(false, "полный экран не закрылся"); shot("полный_экран"); print(app.debugDescription)
    }

    func viewer(_ mode: String, _ file: String) {
        tag = "просмотрщик-\(mode)-\(file)"
        app = XCUIApplication(); app.launchArguments = ["-mode", mode, "-file", file]; app.launch()
        play { app.terminate(); try? FileManager.default.removeItem(atPath: probePath); app.launch() }
    }
    func testViewerOld() { viewer("web", "old") }
    func testViewerNew() { viewer("web", "new") }
    func testViewerInlineNew() { viewer("inline", "new") }
    func media() {
        app.webViews.buttons["Старт"].firstMatch.waitForExistence(timeout: 60) ? app.webViews.buttons["Старт"].firstMatch.tap() : say(false, "нет кнопки Старт")
        Thread.sleep(forTimeInterval: 12); info("СПОСОБЫ \(probe())"); shot("способы")
    }
    func testMediaViewer() { tag = "способы-просмотрщик"; app = XCUIApplication(); app.launchArguments = ["-mode", "web", "-file", "media"]; app.launch(); media() }
    func testMediaSafari() { tag = "способы-Safari"; app = XCUIApplication(bundleIdentifier: "com.apple.mobilesafari"); app.launch(); XCUIDevice.shared.system.open(URL(string: "http://localhost:8123/media.html")!); media() }
    func testQuickLook() {
        tag = "просмотр-Файлы"
        app = XCUIApplication(); app.launchArguments = ["-mode", "ql", "-file", "new"]; app.launch()
        Thread.sleep(forTimeInterval: 20); shot("экран")
        info("в стандартном просмотре видна кнопка «Начать игру»: \(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'Начать игру'")).firstMatch.exists)")
    }
    func safari(_ file: String) {
        tag = "Safari-\(file)"
        app = XCUIApplication(bundleIdentifier: "com.apple.mobilesafari")
        let u = URL(string: "http://localhost:8123/\(file).html")!
        app.launch(); XCUIDevice.shared.system.open(u); _ = app.wait(for: .runningForeground, timeout: 20)
        play { app.terminate(); try? FileManager.default.removeItem(atPath: probePath); app.launch(); XCUIDevice.shared.system.open(u) }
    }
    func testSafariOld() { safari("old") }
    func testSafariNew() { safari("new") }
}
