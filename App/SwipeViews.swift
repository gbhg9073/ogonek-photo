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
                        Text(month.title).font(.og(.body))
                        Text(left == 0 ? t("Разобрано") : t("Осталось {0} из {1}", left, month.assets.count))
                            .font(.og(.footnote)).foregroundStyle(.secondary)
                    }
                    Spacer()
                    if left == 0 { Image(systemName: "checkmark.circle.fill").foregroundStyle(Color.sage) }
                }
            }
        }
        .navigationTitle(t("По месяцам"))
        .paper()
        .modifier(TrashBar())
    }
}

// MARK: - Все фото подряд

struct AllPhotosView: View {
    @EnvironmentObject private var model: AppModel
    @AppStorage("order") private var orderName = Order.newest.rawValue

    private var order: Order { Order(rawValue: orderName) ?? .newest }

    var body: some View {
        Group {
            if order == .biggest && model.sizeProgress != nil {
                VStack(spacing: 16) {
                    Ogonek(mood: .busy).frame(width: 130, height: 130)
                    ProgressView(value: model.sizeProgress ?? 0) {
                        Text(t("Взвешиваю фото и видео…")).font(.og(.body))
                    }
                    .tint(.coral)
                    Text(t("Один раз на телефоне: дальше будет быстро."))
                        .font(.og(.footnote)).foregroundStyle(.secondary)
                }
                .padding(32)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                SwipeDeck(source: { model.ordered(order) }, resetKey: orderName,
                          doneTitle: t("Всё просмотрено"), doneText: t("Новых фото пока нет. Отмеченное ждёт в корзине."),
                          showSize: order == .biggest)
            }
        }
        .background(Color.paper.ignoresSafeArea())
        .navigationTitle(t("Все фото"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) { TrashButton() }
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Picker(t("Порядок"), selection: $orderName) {
                        ForEach(Order.allCases, id: \.rawValue) { Text($0.title).tag($0.rawValue) }
                    }
                } label: {
                    HStack(spacing: 2) {
                        Text(order.title).font(.og(.subheadline, .medium))
                        Image(systemName: "chevron.down").font(.caption.weight(.semibold))
                    }
                }
                .accessibilityIdentifier("order")
            }
        }
        .task(id: orderName) { if order == .biggest { await model.scanAllSizes() } }
    }
}

// MARK: - Разбор одного месяца

struct SwipeView: View {
    let month: Month

    var body: some View {
        SwipeDeck(source: { month.assets }, resetKey: month.id,
                  doneTitle: t("Месяц разобран"), doneText: t("Отмеченное ждёт в корзине."))
            .background(Color.paper.ignoresSafeArea())
            .navigationTitle(month.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .topBarTrailing) { TrashButton() } }
    }
}

/// Корзина в правом верхнем углу: значок и число.
struct TrashButton: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        if !model.marked.isEmpty {
            NavigationLink(value: Screen.trash) {
                HStack(spacing: 4) {
                    Image(systemName: "trash")
                    Text(model.marked.count, format: .number).font(.og(.body))
                }
            }
            .accessibilityLabel(t("Корзина, {0}", files(model.marked.count)))
            .accessibilityIdentifier("openTrash")
        }
    }
}

// MARK: - Разбор по одному: влево в корзину, вправо оставить

/// Карточки по одной. Уже просмотренное (оставленное или отмеченное) пропускается,
/// поэтому разбор продолжается с того места, где остановились.
struct SwipeDeck: View {
    let source: () -> [PHAsset]
    let resetKey: String
    let doneTitle: String
    let doneText: String
    var showSize = false

    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var buddy: Buddy
    @AppStorage("swipeHint") private var swipeHint = true
    @State private var queue: [PHAsset] = []
    @State private var position = 0
    @State private var offset: CGSize = .zero
    @State private var flying = false
    @State private var preview: PHAsset?
    @State private var started = false

    private var current: PHAsset? { position < queue.count ? queue[position] : nil }

    var body: some View {
        VStack(spacing: 12) {
            if let asset = current {
                Text(caption(asset))
                    .font(.og(.subheadline)).foregroundStyle(.secondary)
                    .lineLimit(1).minimumScaleFactor(0.8)
                // Свайпы и кнопки стоят физически: корзина слева, «оставить» справа — и в арабском тоже.
                Group {
                    cards
                    buttons
                }
                .environment(\.layoutDirection, .leftToRight)
            } else if started {
                Spacer()
                OgonekNote(title: doneTitle, text: doneText, mood: .cheer) {
                    VStack(spacing: 12) {
                        if position > 0 { Button(t("Отменить последнее"), action: undo).font(.og(.body)) }
                        if !model.marked.isEmpty {
                            NavigationLink(value: Screen.trash) {
                                Label(t("Открыть корзину"), systemImage: "trash").font(.og(.headline))
                            }
                            .buttonStyle(.borderedProminent).tint(.clay).controlSize(.large)
                        }
                        Button(t("Просмотреть заново")) {
                            let list = source()
                            model.reset(list.map(\.localIdentifier).filter { model.kept.contains($0) })
                            start()
                        }
                        .font(.og(.body))
                    }
                    .padding(.top, 6)
                }
                Spacer()
            }
        }
        .padding(.horizontal, 16).padding(.top, 4).padding(.bottom, 8)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .sheet(item: $preview) { PreviewScreen(asset: $0) }
        .onAppear {
            buddy.onSwipeScreen = true
            if !started { start() }
        }
        .onDisappear { buddy.onSwipeScreen = false }
        .onChange(of: resetKey) { start() }
        .onChange(of: current == nil) { _, done in
            // Всё разобрано: Огонёк радуется вместе с человеком.
            if done && position > 0 { buddy.later(.done, after: 0.6) }
        }
    }

    private func caption(_ asset: PHAsset) -> String {
        var text = t("{0} из {1} · {2}", position + 1, queue.count, asset.dateText)
        if showSize, let bytes = model.sizes[asset.localIdentifier] { text += " · " + bytes.fileSize }
        return text
    }

    private func start() {
        queue = source().filter { model.isNew($0) }
        position = 0
        offset = .zero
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
                if swipeHint && offset == .zero { SwipeHint().allowsHitTesting(false) }
            }
            .gesture(DragGesture(minimumDistance: 12)
                .onChanged { if !flying { offset = $0.translation } }
                .onEnded { value in
                    guard !flying else { return }
                    let x = value.predictedEndTranslation.width
                    let limit = geo.size.width * 0.3
                    if x < -limit { decide(delete: true) }
                    else if x > limit { decide(delete: false) }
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
                    .font(.og(.body, .semibold))
                    .padding(12).background(.ultraThinMaterial, in: Capsule())
            }
            if top && offset.width != 0 {
                let delete = offset.width < 0
                Image(systemName: delete ? "trash.fill" : "checkmark")
                    .font(.system(size: 46, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(width: 96, height: 96)
                    .background(delete ? Color.clay : Color.sage, in: Circle())
                    .opacity(min(1, Double(abs(offset.width)) / 120))
            }
        }
        .frame(width: size.width, height: size.height)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .onTapGesture { preview = asset }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(asset.mediaType == .video ? t("Видео") : t("Фото"))
        .accessibilityHint(t("Нажмите, чтобы открыть крупно"))
        .accessibilityIdentifier(top ? "topCard" : "nextCard")
    }

    private var buttons: some View {
        HStack(alignment: .bottom, spacing: 28) {
            RoundButton(icon: "trash.fill", color: .clay, title: t("В корзину"), id: "swipeDelete") { decide(delete: true) }
            RoundButton(icon: "arrow.uturn.backward", color: .gray, title: t("Отменить"), id: "swipeUndo", small: true, action: undo)
                .disabled(position == 0 || flying)
            RoundButton(icon: "checkmark", color: .sage, title: t("Оставить"), id: "swipeKeep") { decide(delete: false) }
        }
    }

    private func decide(delete: Bool) {
        guard let asset = current, !flying else { return }
        flying = true
        if swipeHint { swipeHint = false }
        buddy.onSwipe(delete: delete)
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

/// Круглая кнопка с подписью снизу: понятно и без свайпов.
struct RoundButton: View {
    let icon: String
    let color: Color
    let title: String
    let id: String
    var small = false
    let action: () -> Void

    @Environment(\.isEnabled) private var enabled

    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: icon)
                    .font(.system(size: small ? 20 : 24, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(width: small ? 52 : 64, height: small ? 52 : 64)
                    .background(color.opacity(enabled ? 1 : 0.4), in: Circle())
                Text(title).font(.og(.footnote)).foregroundStyle(enabled ? .primary : .secondary)
            }
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(title)
        .accessibilityAddTraits(.isButton)
        .accessibilityIdentifier(id)
    }
}

/// Подсказка для первого раза: рука водит по фото, стрелки объясняют, что куда. Касания не ловит.
struct SwipeHint: View {
    var body: some View {
        TimelineView(.animation(minimumInterval: 1 / 30)) { timeline in
            let tm = timeline.date.timeIntervalSinceReferenceDate
            VStack(spacing: 18) {
                Text(t("Проведите пальцем по фото"))
                    .font(.og(.title3, .semibold))
                    .foregroundStyle(.white)
                Image(systemName: "hand.point.up.left.fill")
                    .font(.system(size: 54))
                    .foregroundStyle(.white)
                    .offset(x: sin(tm * 2.2) * 70)
                HStack(spacing: 12) {
                    pill(t("← В корзину"), .clay)
                    pill(t("Оставить →"), .sage)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Color.black.opacity(0.38), in: RoundedRectangle(cornerRadius: 18))
        }
        .accessibilityHidden(true)
    }

    private func pill(_ text: String, _ color: Color) -> some View {
        Text(text)
            .font(.og(.body, .semibold))
            .foregroundStyle(.white)
            .padding(.horizontal, 16).padding(.vertical, 8)
            .background(color, in: Capsule())
    }
}
