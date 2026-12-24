import UIKit
import WebKit
import QuickLook

// Простейший «просмотрщик HTML»: открывает файл из памяти телефона, как Documents и подобные.
@main
class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    func application(_ a: UIApplication, didFinishLaunchingWithOptions o: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        let w = UIWindow(frame: UIScreen.main.bounds)
        w.rootViewController = Host()
        w.makeKeyAndVisible()
        window = w
        return true
    }
}

class Host: UIViewController, WKNavigationDelegate, QLPreviewControllerDataSource {
    var web: WKWebView?
    var file = URL(fileURLWithPath: "/")
    var shown = false
    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        let d = UserDefaults.standard
        let name = d.string(forKey: "file") ?? "new"
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        file = docs.appendingPathComponent(name + ".html")
        try? FileManager.default.removeItem(at: file)
        try! FileManager.default.copyItem(at: Bundle.main.url(forResource: name, withExtension: "html")!, to: file)
        let mode = d.string(forKey: "mode") ?? "web"
        if mode == "ql" { return }
        let c = WKWebViewConfiguration()
        if mode == "inline" { c.allowsInlineMediaPlayback = true }
        if name == "full" { c.mediaTypesRequiringUserActionForPlayback = [] }   // здесь проверяются загрузка и память; запуск нажатием проверен отдельно
        let v = WKWebView(frame: .zero, configuration: c)
        v.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(v)
        let g = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([v.topAnchor.constraint(equalTo: g.topAnchor), v.bottomAnchor.constraint(equalTo: g.bottomAnchor),
                                     v.leadingAnchor.constraint(equalTo: g.leadingAnchor), v.trailingAnchor.constraint(equalTo: g.trailingAnchor)])
        v.navigationDelegate = self
        v.loadFileURL(file, allowingReadAccessTo: docs)
        web = v
        let js = try! String(contentsOf: Bundle.main.url(forResource: name == "full" ? "auto" : "probe", withExtension: "js")!, encoding: .utf8)
        Timer.scheduledTimer(withTimeInterval: 0.4, repeats: true) { _ in
            if FileManager.default.fileExists(atPath: "/tmp/quiz_exit") { try? FileManager.default.removeItem(atPath: "/tmp/quiz_exit"); exit(0) }
            v.evaluateJavaScript(name == "media" ? "JSON.stringify(o)" : js) { r, _ in
                if let s = r as? String { try? s.write(toFile: "/tmp/quiz_probe.json", atomically: true, encoding: .utf8) }
            }
        }
    }
    func webViewWebContentProcessDidTerminate(_ w: WKWebView) { try? "died".write(toFile: "/tmp/quiz_died", atomically: true, encoding: .utf8) }
    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        if web == nil && !shown { shown = true; let q = QLPreviewController(); q.dataSource = self; present(q, animated: false) }
    }
    func numberOfPreviewItems(in controller: QLPreviewController) -> Int { 1 }
    func previewController(_ controller: QLPreviewController, previewItemAt index: Int) -> QLPreviewItem { file as NSURL }
}
