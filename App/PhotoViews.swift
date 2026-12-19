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
        // Попросили крупнее (фото приблизили): грузим заново, а пока показываем то, что есть.
        .onChange(of: size) {
            if let request { PHImageManager.default().cancelImageRequest(request) }
            request = nil
            load()
        }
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
                    Label(t("Лучший"), systemImage: "star.fill")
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
            .accessibilityLabel(asset.mediaType == .video ? t("Видео") : t("Фото"))
            .accessibilityValue(marked ? t("Отмечено на удаление") : "")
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
            .locale(I18n.locale)) ?? t("Без даты")
    }
}

extension PHAsset: @retroactive Identifiable {
    public var id: String { localIdentifier }
}

// MARK: - Просмотр на весь экран

/// Фото на весь экран: двумя пальцами или двойным касанием приближается, приближенное двигается пальцем.
struct ZoomableAsset: View {
    let asset: PHAsset
    @State private var zoom = Zoom()
    @State private var zoomStart: Zoom?
    @State private var panStart: CGSize?

    private var aspect: CGFloat {
        asset.pixelWidth > 0 && asset.pixelHeight > 0 ? CGFloat(asset.pixelWidth) / CGFloat(asset.pixelHeight) : 0
    }

    var body: some View {
        GeometryReader { geo in
            AssetImage(asset: asset, size: zoom.scale > 1.3 ? CGSize(width: 3000, height: 3000) : CGSize(width: 2000, height: 2000), fill: false)
                .scaleEffect(zoom.scale)
                .offset(zoom.pan)
                .frame(width: geo.size.width, height: geo.size.height)
                .contentShape(Rectangle())
                .clipped()
                .onTapGesture(count: 2) { point in
                    withAnimation(.spring(response: 0.35, dampingFraction: 0.85)) {
                        zoom = zoom.zoomed ? Zoom() : Zoom.scaled(Zoom(), to: 2.5, around: point, aspect: aspect, box: geo.size)
                    }
                }
                .gesture(DragGesture(minimumDistance: 8)
                    .onChanged { value in
                        guard zoom.zoomed else { return }
                        let start = panStart ?? zoom.pan
                        if panStart == nil { panStart = start }
                        zoom.pan = Zoom.clamp(
                            CGSize(width: start.width + value.translation.width, height: start.height + value.translation.height),
                            scale: zoom.scale, aspect: aspect, box: geo.size)
                    }
                    .onEnded { _ in panStart = nil })
                .simultaneousGesture(MagnifyGesture()
                    .onChanged { value in
                        let start = zoomStart ?? zoom
                        if zoomStart == nil { zoomStart = start }
                        zoom = Zoom.scaled(start, to: min(6, max(1, start.scale * value.magnification)),
                                           around: value.startLocation, aspect: aspect, box: geo.size)
                    }
                    .onEnded { _ in
                        zoomStart = nil
                        if zoom.scale < 1.1 { withAnimation(.spring) { zoom = Zoom() } }
                    })
        }
    }
}

struct PreviewScreen: View {
    let asset: PHAsset
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var player: AVPlayer?

    var body: some View {
        NavigationStack {
            Group {
                if asset.mediaType == .video {
                    if let player {
                        VideoPlayer(player: player)
                    } else {
                        ProgressView(t("Загружаю видео…"))
                    }
                } else {
                    ZoomableAsset(asset: asset)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .navigationTitle(asset.dateText)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) { Button(t("Готово")) { dismiss() }.font(.og(.headline)) }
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
                Text(t("Это фото в корзине и будет удалено, когда вы нажмёте «Удалить»."))
                    .font(.og(.subheadline)).foregroundStyle(.secondary).multilineTextAlignment(.center)
                Button {
                    model.unmark([asset.localIdentifier])
                    dismiss()
                } label: {
                    Label(t("Не удалять"), systemImage: "arrow.uturn.backward")
                        .font(.og(.headline)).frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent).tint(.sage).controlSize(.large)
                .accessibilityIdentifier("previewRestore")
                Button {
                    dismiss()
                } label: {
                    Text(t("Оставить в корзине")).font(.og(.body)).frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered).controlSize(.large)
            } else {
                Button {
                    model.mark([asset.localIdentifier])
                    dismiss()
                } label: {
                    Label(t("В корзину"), systemImage: "trash")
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
