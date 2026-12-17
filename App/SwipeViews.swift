import Photos
import SwiftUI

// MARK: - Список месяцев

struct MonthsView: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        List(model.months) { month in
            let left = month.assets.reduce(0) { $0 + (model.isNew($1) ? 1 : 0) }
            NavigationLink(value: month.id) {
                HStack {
                    VStack(alignment: .leading) {
                        Text(month.title)
                        Text(left == 0 ? "Разобрано" : "Осталось \(left) из \(month.assets.count)")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    if left == 0 { Image(systemName: "checkmark.circle.fill").foregroundStyle(Color.sage) }
                }
            }
        }
        .navigationTitle("По месяцам")
        .paper()
        .modifier(TrashBar())
    }
}

// MARK: - Разбор свайпами

struct SwipeView: View {
    let month: Month
    @EnvironmentObject private var model: AppModel
    @State private var queue: [PHAsset] = []
    @State private var position = 0
    @State private var offset: CGSize = .zero
    @State private var flying = false
    @State private var preview: PHAsset?
    @State private var started = false

    private var current: PHAsset? { position < queue.count ? queue[position] : nil }

    var body: some View {
        VStack(spacing: 16) {
            if let asset = current {
                Text("\(position + 1) из \(queue.count) · \(asset.dateText)")
                    .font(.subheadline).foregroundStyle(.secondary)
                cards
                buttons
            } else if started {
                OgonekNote(title: "Месяц разобран", text: "Отмеченное ждёт в корзине.", mood: .cheer) {
                    if position > 0 { Button("Отменить последнее", action: undo) }
                    Button("Просмотреть заново") {
                        model.reset(month.assets.map(\.localIdentifier).filter { model.kept.contains($0) })
                        start()
                    }
                }
            }
        }
        .padding()
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.paper.ignoresSafeArea())
        .navigationTitle(month.title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if !model.marked.isEmpty {
                NavigationLink(value: Screen.trash) {
                    HStack(spacing: 4) {
                        Image(systemName: "trash")
                        Text(model.marked.count, format: .number)
                    }
                }
                .accessibilityIdentifier("openTrash")
            }
        }
        .sheet(item: $preview) { PreviewScreen(asset: $0) }
        .onAppear { if !started { start() } }
    }

    private func start() {
        queue = month.assets.filter { model.isNew($0) }
        position = 0
        started = true
    }

    private var cards: some View {
        GeometryReader { geo in
            ZStack {
                // Следующие карточки уже загружаются под верхней.
                ForEach(Array(queue[position..<min(position + 3, queue.count)].reversed()), id: \.localIdentifier) { asset in
                    let top = asset.localIdentifier == current?.localIdentifier
                    card(asset, top: top, size: geo.size)
                        .offset(top ? offset : .zero)
                        .rotationEffect(.degrees(top ? Double(offset.width / 25) : 0))
                        .opacity(top || offset != .zero ? 1 : 0)
                        .allowsHitTesting(top)
                        .accessibilityHidden(!top)
                }
            }
            .gesture(DragGesture(minimumDistance: 12)
                .onChanged { if !flying { offset = $0.translation } }
                .onEnded { value in
                    guard !flying else { return }
                    let x = value.predictedEndTranslation.width
                    if x < -180 { decide(delete: true) }
                    else if x > 180 { decide(delete: false) }
                    else { withAnimation(.spring) { offset = .zero } }
                })
        }
    }

    private func card(_ asset: PHAsset, top: Bool, size: CGSize) -> some View {
        ZStack {
            Color.card
            AssetImage(asset: asset, size: CGSize(width: 1200, height: 1600), fill: false)
            if asset.mediaType == .video {
                Label(asset.durationText, systemImage: "play.fill")
                    .padding(12).background(.ultraThinMaterial, in: Capsule())
            }
            if top && offset.width != 0 {
                let delete = offset.width < 0
                Image(systemName: delete ? "trash.circle.fill" : "checkmark.circle.fill")
                    .font(.system(size: 90))
                    .foregroundStyle(.white, delete ? Color.clay : Color.sage)
                    .opacity(min(1, Double(abs(offset.width)) / 120))
            }
        }
        .frame(width: size.width, height: size.height)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .onTapGesture { preview = asset }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(asset.mediaType == .video ? "Видео" : "Фото")
        .accessibilityIdentifier(top ? "topCard" : "nextCard")
    }

    private var buttons: some View {
        HStack(spacing: 36) {
            round("trash.fill", .clay, "Удалить") { decide(delete: true) }
            round("arrow.uturn.backward", .gray, "Отменить", action: undo).disabled(position == 0 || flying)
            round("checkmark", .sage, "Оставить") { decide(delete: false) }
        }
    }

    private func round(_ icon: String, _ color: Color, _ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).font(.title2.bold()).foregroundStyle(.white)
                .frame(width: 64, height: 64).background(color, in: Circle())
        }
        .accessibilityLabel(title)
    }

    private func decide(delete: Bool) {
        guard let asset = current, !flying else { return }
        flying = true
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        withAnimation(.easeOut(duration: 0.18)) {
            offset = CGSize(width: delete ? -700 : 700, height: offset.height)
        } completion: {
            if delete { model.mark([asset.localIdentifier]) } else { model.keep([asset.localIdentifier]) }
            position += 1
            offset = .zero
            flying = false
        }
    }

    private func undo() {
        guard position > 0, !flying else { return }
        // Уже удалённое вернуть нельзя.
        guard model.byID[queue[position - 1].localIdentifier] != nil else { return }
        position -= 1
        model.reset([queue[position].localIdentifier])
    }
}
