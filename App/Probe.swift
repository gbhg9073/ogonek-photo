#if DEBUG
import Photos
import SwiftUI

/// Опыты с системным окном удаления. Есть только в отладочной сборке: запуск с -probe <вариант>.
struct ProbeView: View {
    let mode: String
    @State private var state = "жду"
    @State private var picture: PHAsset?

    var body: some View {
        VStack(spacing: 20) {
            Text(state).accessibilityIdentifier("probeState")
            if mode.contains("anim") { Ogonek(mood: .busy).frame(width: 150, height: 150) }
            if let picture { AssetImage(asset: picture).frame(width: 200, height: 200) }
        }
        .task { await run() }
    }

    private func run() async {
        try? await Task.sleep(for: .seconds(2))
        let options = PHFetchOptions()
        options.sortDescriptors = [NSSortDescriptor(key: "creationDate", ascending: mode.contains("old"))]
        let kind: PHAssetMediaType = mode.contains("video") ? .video : .image
        guard let asset = PHAsset.fetchAssets(with: kind, options: options).firstObject else { state = "нет файла"; return }
        if mode.contains("thumb") {
            picture = asset
            try? await Task.sleep(for: .seconds(4))
        }
        state = "удаляю"
        if mode.contains("main") {
            do {
                try await PHPhotoLibrary.shared().performChanges { PHAssetChangeRequest.deleteAssets([asset] as NSArray) }
                state = "готово"
            } catch { state = "ошибка \(error)" }
        } else {
            state = await Self.plain(asset)
        }
    }

    nonisolated private static func plain(_ asset: PHAsset) async -> String {
        await withCheckedContinuation { done in
            PHPhotoLibrary.shared().performChanges({ PHAssetChangeRequest.deleteAssets([asset] as NSArray) },
                                                   completionHandler: { ok, error in
                done.resume(returning: ok ? "готово" : "ошибка \(String(describing: error))")
            })
        }
    }
}
#endif
