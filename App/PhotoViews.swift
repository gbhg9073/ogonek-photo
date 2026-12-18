import AVKit
import Photos
import SwiftUI

// MARK: - Картинка из галереи

struct AssetImage: View {
    let asset: PHAsset
    var size = CGSize(width: 400, height: 400)
    var fill = true

    @State private var image: UIImage?
    @State private var request: PHImageRequestID?

    var body: some View {
        ZStack {
            if fill { Color.secondary.opacity(0.15) }
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: fill ? .fill : .fit)
            } else if !fill {
                ProgressView()
            }
        }
        .onAppear(perform: load)
        .onDisappear {
            if let request { PHImageManager.default().cancelImageRequest(request) }
            request = nil
        }
    }

    private func load() {
        guard request == nil else { return }
        let options = PHImageRequestOptions()
        options.deliveryMode = .opportunistic
        options.resizeMode = .fast
        options.isNetworkAccessAllowed = true
        request = PHImageManager.default().requestImage(
            for: asset, targetSize: size,
            contentMode: fill ? .aspectFill : .aspectFit, options: options
        ) { result, _ in
            if let result { image = result }
        }
    }
}

// MARK: - Квадратик в сетке

struct Tile: View {
    let asset: PHAsset
    var marked = false
    var best = false

    var body: some View {
        Color.clear
            .aspectRatio(1, contentMode: .fit)
            .overlay { AssetImage(asset: asset) }
            .clipped()
            .overlay { if marked { Color.red.opacity(0.35) } }
            .overlay(alignment: .topTrailing) {
                if marked {
                    Image(systemName: "trash.circle.fill")
                        .font(.title2)
                        .foregroundStyle(.white, .red)
                        .padding(5)
                }
            }
            .overlay(alignment: .topLeading) {
                if best {
                    Label("Лучший", systemImage: "star.fill")
                        .font(.og(.caption2, .bold))
                        .padding(.horizontal, 6).padding(.vertical, 3)
                        .background(.yellow, in: Capsule())
                        .foregroundStyle(.black)
                        .padding(5)
                } else if asset.isFavorite {
                    Image(systemName: "heart.fill")
                        .font(.caption).foregroundStyle(.white).shadow(radius: 2).padding(6)
                }
            }
            .overlay(alignment: .bottomTrailing) {
                if asset.mediaType == .video {
                    Text(asset.durationText)
                        .font(.og(.caption2, .bold)).foregroundStyle(.white).shadow(radius: 2).padding(5)
                }
            }
            .contentShape(Rectangle())
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(asset.mediaType == .video ? "Видео" : "Фото")
            .accessibilityValue(marked ? "Отмечено на удаление" : "")
            .accessibilityAddTraits(.isButton)
    }
}

extension PHAsset {
    var durationText: String {
        let s = Int(duration.rounded())
        return s >= 3600
            ? String(format: "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
            : String(format: "%d:%02d", s / 60, s % 60)
    }

    var dateText: String {
        creationDate?.formatted(.dateTime.day().month(.wide).year().hour().minute()
            .locale(Locale(identifier: "ru_RU"))) ?? "Без даты"
    }
}

extension PHAsset: @retroactive Identifiable {
    public var id: String { localIdentifier }
}

// MARK: - Просмотр на весь экран

struct PreviewScreen: View {
    let asset: PHAsset
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var player: AVPlayer?
    @State private var scale: CGFloat = 1

    var body: some View {
        NavigationStack {
            Group {
                if asset.mediaType == .video {
                    if let player {
                        VideoPlayer(player: player)
                    } else {
                        ProgressView("Загружаю видео…")
                    }
                } else {
                    AssetImage(asset: asset, size: CGSize(width: 2000, height: 2000), fill: false)
                        .scaleEffect(scale)
                        .gesture(MagnifyGesture()
                            .onChanged { scale = max(1, $0.magnification) }
                            .onEnded { _ in withAnimation { scale = 1 } })
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .navigationTitle(asset.dateText)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) { Button("Готово") { dismiss() }.font(.og(.headline)) }
            }
            .safeAreaInset(edge: .bottom) { actions }
        }
        .onAppear(perform: loadVideo)
        .onDisappear { player?.pause() }
    }

    /// Внизу понятные кнопки: что будет с этим фото.
    @ViewBuilder
    private var actions: some View {
        let on = model.marked.contains(asset.localIdentifier)
        VStack(spacing: 10) {
            if on {
                Text("Это фото в корзине и будет удалено, когда вы нажмёте «Удалить».")
                    .font(.og(.subheadline)).foregroundStyle(.secondary).multilineTextAlignment(.center)
                Button {
                    model.unmark([asset.localIdentifier])
                    dismiss()
                } label: {
                    Label("Не удалять", systemImage: "arrow.uturn.backward")
                        .font(.og(.headline)).frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent).tint(.sage).controlSize(.large)
                .accessibilityIdentifier("previewRestore")
                Button {
                    dismiss()
                } label: {
                    Text("Оставить в корзине").font(.og(.body)).frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered).controlSize(.large)
            } else {
                Button {
                    model.mark([asset.localIdentifier])
                    dismiss()
                } label: {
                    Label("В корзину", systemImage: "trash")
                        .font(.og(.headline)).frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent).tint(.clay).controlSize(.large)
                .accessibilityIdentifier("previewMark")
            }
        }
        .padding(16)
        .background(.bar)
    }

    private func loadVideo() {
        guard asset.mediaType == .video, player == nil else { return }
        let options = PHVideoRequestOptions()
        options.isNetworkAccessAllowed = true
        options.deliveryMode = .automatic
        PHImageManager.default().requestPlayerItem(forVideo: asset, options: options) { item, _ in
            guard let item else { return }
            DispatchQueue.main.async {
                let new = AVPlayer(playerItem: item)
                player = new
                new.play()
            }
        }
    }
}
