// Измеряет, насколько разными Vision считает настоящие фото: серия, другой ракурс, другое фото.
import CoreImage
import Foundation
import Vision
import ImageIO
let ctx = CIContext()
func cg(_ i: CIImage, _ r: CGRect) -> CGImage {
    let s = 300 / max(r.width, r.height)
    let small = i.cropped(to: r).transformed(by: .init(translationX: -r.minX, y: -r.minY)).transformed(by: .init(scaleX: s, y: s))
    return ctx.createCGImage(small, from: CGRect(x: 1, y: 1, width: floor(r.width * s) - 2, height: floor(r.height * s) - 2))!
}
func fp(_ c: CGImage) -> VNFeaturePrintObservation {
    let q = VNGenerateImageFeaturePrintRequest(); try! VNImageRequestHandler(cgImage: c).perform([q]); return q.results!.first!
}
func d(_ a: VNFeaturePrintObservation, _ b: VNFeaturePrintObservation) -> Float { var x: Float = 0; try! a.computeDistance(&x, to: b); return x }
func show(_ n: String, _ v: [Float]) {
    let s = v.sorted(); guard !s.isEmpty else { return }
    let q = [0.0, 0.01, 0.05, 0.25, 0.5, 0.75, 0.95, 0.99, 1].map { String(format: "%.2f", s[Int(Double(s.count - 1) * $0)]) }
    print("ЗАМЕР \(n) n=\(s.count) 0/1/5/25/50/75/95/99/100 %: \(q.joined(separator: " "))")
    print("ЗАМЕР    доля ближе 0.25/0.3/0.35/0.4/0.45/0.5/0.6:", [0.25, 0.3, 0.35, 0.4, 0.45, 0.5, 0.6].map { t in String(format: "%.3f", Double(s.filter { Double($0) <= t }.count) / Double(s.count)) }.joined(separator: " "))
}
var base: [VNFeaturePrintObservation] = [], series: [Float] = [], zoom: [Float] = [], half: [Float] = []
for f in CommandLine.arguments.dropFirst() {
    guard let i = CIImage(contentsOf: URL(fileURLWithPath: f)) else { continue }
    let e = i.extent, w = e.width, h = e.height
    func r(_ x: Double, _ y: Double, _ s: Double) -> CGRect { CGRect(x: w * x, y: h * y, width: w * s, height: h * s) }
    let a = fp(cg(i, r(0.05, 0.05, 0.88)))
    base.append(a)
    let turned = i.transformed(by: .init(rotationAngle: 0.025)).applyingFilter("CIColorControls", parameters: ["inputBrightness": 0.03])
    series.append(d(a, fp(cg(i, r(0.08, 0.06, 0.88)))))
    series.append(d(a, fp(cg(turned, r(0.06, 0.08, 0.87)))))
    zoom.append(d(a, fp(cg(i, r(0.18, 0.12, 0.7)))))
    half.append(d(fp(cg(i, r(0, 0.2, 0.5))), fp(cg(i, r(0.5, 0.2, 0.5)))))
}
var other: [Float] = []
for i in base.indices { for j in base.indices where j > i { other.append(d(base[i], base[j])) } }
show("серия (сдвиг 3 %, поворот)", series); show("приближение", zoom); show("левая и правая половина одного места", half); show("разные фото", other)
