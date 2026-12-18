import Photos
import SwiftUI

// MARK: - Тяжёлые видео

struct VideosView: View {
    @EnvironmentObject private var model: AppModel
    @State private var preview: PHAsset?
    @State private var onlyRecordings = false

    private struct Row: Identifiable {
        let id: String
        let asset: PHAsset
        let bytes: Int64
    }

    private var rows: [Row] {
        model.videos
            .map { Row(id: $0.localIdentifier, asset: $0, bytes: model.sizes[$0.localIdentifier] ?? 0) }
            .filter { !onlyRecordings || model.screenRecordings.contains($0.id) }
            .sorted { $0.bytes > $1.bytes }
    }

    var body: some View {
        let rows = self.rows
        List {
            if let progress = model.sizeProgress {
                ProgressView(value: progress) { Text(t("Считаю размеры…")).font(.og(.body)) }
            }
            Toggle(isOn: $onlyRecordings) { Text(t("Только записи экрана")).font(.og(.body)) }.tint(.sage)
            ForEach(rows) { row in
                let id = row.id, asset = row.asset
                HStack(spacing: 12) {
                    Button { preview = asset } label: {
                        Tile(asset: asset).frame(width: 84, height: 84)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                    Button { model.toggle(id) } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(model.sizes[id]?.fileSize ?? "…").font(.og(.headline))
                                Text(asset.dateText).font(.og(.caption)).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Image(systemName: model.marked.contains(id) ? "trash.circle.fill" : "circle")
                                .font(.title)
                                .foregroundStyle(model.marked.contains(id) ? .red : .secondary)
                        }
                        .contentShape(Rectangle())
                    }
                    .accessibilityIdentifier("videoRow")
                }
                .buttonStyle(.plain)
            }
        }
        .overlay {
            if rows.isEmpty { OgonekNote(title: t("Здесь пусто"), mood: .sleepy) }
        }
        .navigationTitle(t("Тяжёлые видео"))
        .paper()
        .modifier(TrashBar())
        .sheet(item: $preview) { PreviewScreen(asset: $0) }
        .task { await model.scanVideos() }
    }
}

// MARK: - Похожие и копии

struct GroupsView: View {
    enum Kind { case similar, copies }
    let kind: Kind
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var scanner: Scanner
    @State private var preview: PHAsset?

    /// Группы, по которым решение уже принято, прячем.
    private var groups: [PhotoGroup] {
        (kind == .similar ? scanner.similar : scanner.copies).compactMap { group in
            if group.ids.allSatisfy({ model.settled.contains($0) }) { return nil }
            let alive = group.ids.indices.filter { model.byID[group.ids[$0]] != nil }
            guard alive.count > 1 else { return nil }
            if alive.count == group.ids.count { return group }
            return PhotoGroup(id: group.id, assets: alive.map { group.assets[$0] }, ids: alive.map { group.ids[$0] })
        }
    }

    var body: some View {
        let groups = self.groups
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 24) {
                scanPanel
                if groups.isEmpty && scanner.ready && !scanner.running && scanner.done > 0 {
                    OgonekNote(title: t("Всё разобрано"), text: t("Здесь тепло и порядок."), mood: .cheer)
                }
                ForEach(groups) { group in
                    GroupCard(group: group, copies: kind == .copies, preview: $preview)
                }
            }
            .padding(.vertical)
        }
        .navigationTitle(kind == .similar ? t("Похожие кадры") : t("Копии"))
        .paper()
        .modifier(TrashBar())
        .sheet(item: $preview) { PreviewScreen(asset: $0) }
        .task { if !scanner.ready { await scanner.refresh(model.assets) } }
    }

    @ViewBuilder private var scanPanel: some View {
        VStack(alignment: .leading, spacing: 12) {
            if scanner.running {
                Ogonek(mood: .busy).frame(width: 130, height: 130).frame(maxWidth: .infinity)
                ProgressView(value: Double(scanner.done), total: Double(max(scanner.total, 1))) {
                    Text(t("Проверено {0} из {1}", scanner.done, scanner.total))
                }
                Text(t("Держите программу открытой. Можно остановить и продолжить позже."))
                    .font(.og(.footnote)).foregroundStyle(.secondary)
                Button(t("Остановить")) { scanner.stop() }.buttonStyle(.bordered)
            } else if scanner.done < scanner.total {
                Text(scanner.done == 0
                     ? t("Программа один раз просмотрит все фото прямо на телефоне. На большой галерее это займёт время, лучше поставить телефон на зарядку.")
                     : t("Проверено {0} из {1}.", scanner.done, scanner.total))
                if scanner.skipped > 0 {
                    Text(t("Пропущено {0}: их не удалось прочитать. Они остаются на месте.", files(scanner.skipped)))
                        .font(.og(.footnote)).foregroundStyle(.secondary)
                }
                Button(scanner.done == 0 ? t("Начать проверку") : t("Продолжить проверку")) {
                    scanner.start(model.assets)
                }
                .buttonStyle(.borderedProminent)
            }
            if kind == .similar && scanner.done > 0 {
                VStack(alignment: .leading) {
                    Text(t("Насколько похожие искать")).font(.og(.subheadline))
                    Slider(value: $scanner.limit, in: 0.2...0.5) {
                        Text(t("Насколько похожие искать"))
                    } minimumValueLabel: {
                        Text(t("почти одно")).font(.og(.caption))
                    } maximumValueLabel: {
                        Text(t("свободнее")).font(.og(.caption))
                    } onEditingChanged: { editing in
                        if !editing { Task { await scanner.refresh(model.assets) } }
                    }
                }
            }
        }
        .padding(.horizontal)
    }
}

struct GroupCard: View {
    let group: PhotoGroup
    let copies: Bool
    @Binding var preview: PHAsset?
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var scanner: Scanner

    var body: some View {
        // Лучший выбираем среди тех, что ещё не в корзине.
        let free = group.assets.filter { !model.marked.contains($0.localIdentifier) }
        let best = scanner.best(free.isEmpty ? group.assets : free, copies: copies)
        let anyMarked = free.count < group.assets.count

        VStack(alignment: .leading, spacing: 10) {
            Text(t("{0} · {1} шт.", group.assets.first?.dateText ?? "", group.assets.count))
                .font(.og(.subheadline)).foregroundStyle(.secondary)
                .padding(.horizontal)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(spacing: 8) {
                    ForEach(group.assets, id: \.localIdentifier) { asset in
                        Tile(asset: asset,
                             marked: model.marked.contains(asset.localIdentifier),
                             best: asset.localIdentifier == best?.localIdentifier)
                            .frame(width: 150, height: 150)
                            .clipShape(RoundedRectangle(cornerRadius: 10))
                            .onTapGesture { model.toggle(asset.localIdentifier) }
                            .onLongPressGesture { preview = asset }
                    }
                }
                .padding(.horizontal)
            }
            .frame(height: 150)
            HStack {
                // Число на кнопке честно говорит, сколько уйдёт в корзину.
                Button(t("Лучший, {0} в корзину", group.assets.count - 1)) {
                    guard let best else { return }
                    withAnimation {
                        model.keepBest(best.localIdentifier, of: group.ids)
                    }
                }
                .accessibilityIdentifier("keepBest")
                .buttonStyle(.borderedProminent)
                Button(anyMarked ? t("Готово") : t("Оставить все")) {
                    withAnimation { model.keepUnmarked(of: group.ids) }
                }
                .buttonStyle(.bordered)
                .disabled(free.isEmpty)
            }
            .padding(.horizontal)
            Text(t("Касание отмечает на удаление, долгое нажатие открывает крупно."))
                .font(.og(.caption)).foregroundStyle(.secondary).padding(.horizontal)
        }
    }
}

// MARK: - Скриншоты

struct ScreenshotsView: View {
    @EnvironmentObject private var model: AppModel
    @AppStorage("shotsGrid") private var grid = false

    var body: some View {
        Group {
            if model.screenshots.isEmpty {
                OgonekNote(title: t("Скриншотов нет"))
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if grid {
                ScreenshotsGrid()
            } else {
                SwipeDeck(source: { model.screenshots }, resetKey: "shots",
                          doneTitle: t("Все скриншоты просмотрены"),
                          doneText: t("Отмеченное ждёт в корзине. Сеткой можно выбрать сразу много."))
            }
        }
        .background(Color.paper.ignoresSafeArea())
        .navigationTitle(t("Скриншоты"))
        .navigationBarTitleDisplayMode(grid ? .automatic : .inline)
        .toolbar {
            if !grid { ToolbarItem(placement: .topBarTrailing) { TrashButton() } }
            if !model.screenshots.isEmpty {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        grid.toggle()
                    } label: {
                        Label(grid ? t("Крупно") : t("Сеткой"), systemImage: grid ? "rectangle.portrait" : "square.grid.3x3")
                            .labelStyle(.titleAndIcon)
                            .font(.og(.subheadline, .medium))
                    }
                    .accessibilityIdentifier("shotsMode")
                }
            }
        }
    }
}

/// Сеткой по месяцам: удобно отметить сразу много.
struct ScreenshotsGrid: View {
    @EnvironmentObject private var model: AppModel
    @State private var preview: PHAsset?

    var body: some View {
        ScrollView {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 2), count: 4), spacing: 2) {
                ForEach(model.screenshotMonths) { month in
                    Section {
                        ForEach(month.assets, id: \.localIdentifier) { asset in
                            Tile(asset: asset, marked: model.marked.contains(asset.localIdentifier))
                                .onTapGesture { model.toggle(asset.localIdentifier) }
                                .onLongPressGesture { preview = asset }
                        }
                    } header: {
                        header(month)
                    }
                }
            }
            Text(t("Касание отмечает на удаление, долгое нажатие открывает крупно."))
                .font(.og(.footnote)).foregroundStyle(.secondary).padding()
        }
        .scrollContentBackground(.hidden)
        .modifier(TrashBar())
        .sheet(item: $preview) { PreviewScreen(asset: $0) }
    }

    private func header(_ month: Month) -> some View {
        // «Избранное» общей кнопкой не трогаем.
        let ids = month.assets.filter { !$0.isFavorite }.map(\.localIdentifier)
        let all = !ids.isEmpty && ids.allSatisfy { model.marked.contains($0) }
        return HStack {
            Text(month.title).font(.og(.headline))
            Spacer()
            Button(all ? t("Снять") : t("Отметить все")) {
                if all { model.unmark(ids) } else { model.mark(ids) }
            }
            .font(.og(.subheadline, .medium))
            .disabled(ids.isEmpty)
        }
        .padding(.horizontal).padding(.top, 14).padding(.bottom, 4)
    }
}

// MARK: - Корзина

struct TrashBar: ViewModifier {
    @EnvironmentObject private var model: AppModel

    func body(content: Content) -> some View {
        content.safeAreaInset(edge: .bottom) {
            if !model.marked.isEmpty {
                NavigationLink(value: Screen.trash) { TrashLabel() }
                    .buttonStyle(.borderedProminent)
                    .tint(.clay)
                    .controlSize(.large)
                    .padding()
                    .background(BarShade())
                    .accessibilityIdentifier("trashBar")
            }
        }
    }
}

/// Мягкий переход под нижней кнопкой, чтобы список не просвечивал вплотную к ней.
struct BarShade: View {
    var body: some View {
        LinearGradient(stops: [.init(color: .paper.opacity(0), location: 0), .init(color: .paper, location: 0.45)],
                       startPoint: .top, endPoint: .bottom)
            .ignoresSafeArea()
            .allowsHitTesting(false)
    }
}

/// Значок «вернуть»: зелёный кружок со стрелкой назад.
struct RestoreBadge: View {
    var body: some View {
        Image(systemName: "arrow.uturn.backward")
            .font(.system(size: 15, weight: .bold))
            .foregroundStyle(.white)
            .frame(width: 32, height: 32)
            .background(Color.sage, in: Circle())
            .shadow(color: .black.opacity(0.2), radius: 2)
            .accessibilityHidden(true)
    }
}

struct TrashView: View {
    @EnvironmentObject private var model: AppModel
    @State private var preview: PHAsset?
    @State private var working = false
    @State private var slow = false
    @State private var message: String?
    @State private var result: AppModel.Deletion?

    var body: some View {
        let list = model.markedAssets
        ScrollView {
            if !list.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    Text(t("Это ещё не удаление: фото лежат здесь, пока вы не нажмёте «Удалить» внизу."))
                        .font(.og(.body))
                    HStack(spacing: 8) {
                        RestoreBadge()
                        Text(t("— не удалять, вернуть на место. Нажмите на фото, чтобы рассмотреть крупно."))
                            .font(.og(.footnote)).foregroundStyle(.secondary)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 20).padding(.top, 8)
            }
            Toggle(isOn: $model.trial) {
                Text(t("Пробный режим")).font(.og(.body))
                Text(t("За один раз удаляется не больше {0} файлов", AppModel.trialLimit)).font(.og(.footnote))
            }
            .tint(.sage)
            .padding(16)
            .background(Color.card, in: RoundedRectangle(cornerRadius: 22))
            .padding(.horizontal, 20).padding(.vertical, 8)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 2), count: 4), spacing: 2) {
                ForEach(list, id: \.localIdentifier) { asset in
                    Tile(asset: asset)
                        .onTapGesture { preview = asset }
                        .accessibilityIdentifier("trashTile")
                        .overlay(alignment: .bottomTrailing) {
                            Button {
                                // Пока открыт запрос к iOS, список менять нельзя: запрос уже отправлен.
                                guard !working else { return }
                                withAnimation { model.unmark([asset.localIdentifier]) }
                            } label: {
                                RestoreBadge()
                            }
                            .padding(4)
                            .accessibilityLabel(t("Не удалять"))
                            .accessibilityIdentifier("restoreOne")
                        }
                }
            }
        }
        .overlay { if list.isEmpty { OgonekNote(title: t("Корзина пуста"), mood: .sleepy) } }
        .paper()
        .navigationTitle(t("Корзина"))
        .safeAreaInset(edge: .bottom) {
            if !list.isEmpty {
                VStack(spacing: 10) {
                if working {
                    ProgressView(t("Подтвердите удаление в окне iOS…")).font(.og(.footnote))
                    if slow {
                        Text(t("Окно не появилось? Так бывает из-за ошибки iOS. Закройте «Огонёк» совсем и откройте снова: отметки сохранены. Если после этого появится окно удаления, оно про эти же файлы."))
                            .font(.og(.footnote)).foregroundStyle(.secondary).multilineTextAlignment(.center)
                            .accessibilityIdentifier("slowHelp")
                    }
                } else if model.rawWaits {
                    Text(t("Снимки RAW удаляются отдельно, следующим нажатием."))
                        .font(.og(.footnote)).foregroundStyle(.secondary)
                }
                Button(role: .destructive, action: delete) {
                    Label(t("Удалить {0}{1}", files(model.nextBatch.count), model.nextBatchBytes.sizeSuffix), systemImage: "trash")
                        .font(.og(.headline))
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent).tint(.red).controlSize(.large)
                .disabled(working)
                .accessibilityIdentifier("deleteButton")
                }
                .padding()
                .background(BarShade())
            }
        }
        .sheet(item: $preview) { PreviewScreen(asset: $0) }
        .sheet(isPresented: Binding(get: { result != nil }, set: { if !$0 { result = nil } })) {
            if let result { DeletedSheet(count: result.count, bytes: result.bytes, exact: result.exact) }
        }
        .alert(t("Корзина"), isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } })) {
            Button(t("Понятно")) {}
        } message: {
            Text(message ?? "")
        }
    }

    private func delete() {
        working = true
        slow = false
        let hint = Task {
            try? await Task.sleep(for: .seconds(25))
            if !Task.isCancelled { withAnimation { slow = true } }
        }
        Task {
            do {
                result = try await model.deleteMarked()
            } catch let error as PHPhotosError where error.code == .userCancelled {
                // Отмена в системном окне: всё остаётся в корзине.
            } catch {
                message = t("Не получилось удалить: {0}", error.localizedDescription)
            }
            hint.cancel()
            working = false
        }
    }
}
