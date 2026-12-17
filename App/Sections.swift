import Photos
import SwiftUI

// MARK: - Тяжёлые видео

struct VideosView: View {
    @EnvironmentObject private var model: AppModel
    @State private var preview: PHAsset?
    @State private var onlyRecordings = false

    private var list: [PHAsset] {
        model.videos
            .filter { !onlyRecordings || model.screenRecordings.contains($0.localIdentifier) }
            .sorted { (model.sizes[$0.localIdentifier] ?? 0) > (model.sizes[$1.localIdentifier] ?? 0) }
    }

    var body: some View {
        List {
            if let progress = model.videoProgress {
                ProgressView("Считаю размеры…", value: progress)
            }
            Toggle("Только записи экрана", isOn: $onlyRecordings)
            ForEach(list, id: \.localIdentifier) { asset in
                let id = asset.localIdentifier
                HStack(spacing: 12) {
                    Button { preview = asset } label: {
                        Tile(asset: asset).frame(width: 84, height: 84)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                    Button { model.toggle(id) } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(model.sizes[id]?.fileSize ?? "…").font(.headline)
                                Text(asset.dateText).font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Image(systemName: model.marked.contains(id) ? "trash.circle.fill" : "circle")
                                .font(.title)
                                .foregroundStyle(model.marked.contains(id) ? .red : .secondary)
                        }
                        .contentShape(Rectangle())
                    }
                }
                .buttonStyle(.plain)
            }
        }
        .overlay {
            if list.isEmpty { OgonekNote(title: "Здесь пусто", mood: .sleepy) }
        }
        .navigationTitle("Тяжёлые видео")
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

    /// Разобранные группы прячем: хотя бы один кадр оставлен, остальные решены.
    private var groups: [PhotoGroup] {
        (kind == .similar ? scanner.similar : scanner.copies).compactMap { group in
            let alive = group.assets.filter { model.byID[$0.localIdentifier] != nil }
            guard alive.count > 1 else { return nil }
            let resolved = alive.contains { model.kept.contains($0.localIdentifier) }
                && !alive.contains { model.isNew($0) }
            return resolved ? nil : PhotoGroup(id: group.id, assets: alive)
        }
    }

    var body: some View {
        let groups = self.groups
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 24) {
                scanPanel
                if groups.isEmpty && scanner.ready && !scanner.running && scanner.done > 0 {
                    OgonekNote(title: "Всё разобрано", text: "Здесь тепло и порядок.", mood: .cheer)
                }
                ForEach(groups) { group in
                    GroupCard(group: group, preview: $preview)
                }
            }
            .padding(.vertical)
        }
        .navigationTitle(kind == .similar ? "Похожие кадры" : "Копии")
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
                    Text("Проверено \(scanner.done) из \(scanner.total)")
                }
                Text("Держите программу открытой. Можно остановить и продолжить позже.")
                    .font(.footnote).foregroundStyle(.secondary)
                Button("Остановить") { scanner.stop() }.buttonStyle(.bordered)
            } else if scanner.done < scanner.total {
                Text(scanner.done == 0
                     ? "Программа один раз просмотрит все фото прямо на телефоне. На большой галерее это займёт время, лучше поставить телефон на зарядку."
                     : "Проверено \(scanner.done) из \(scanner.total).")
                if scanner.skipped > 0 {
                    Text("Пропущено \(files(scanner.skipped)): их уменьшенных копий нет на телефоне, только в iCloud.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
                Button(scanner.done == 0 ? "Начать проверку" : "Продолжить проверку") {
                    scanner.start(model.assets)
                }
                .buttonStyle(.borderedProminent)
            }
            if kind == .similar && scanner.done > 0 {
                VStack(alignment: .leading) {
                    Text("Насколько похожие искать").font(.subheadline)
                    Slider(value: $scanner.limit, in: 0.2...0.75) {
                        Text("Насколько похожие искать")
                    } minimumValueLabel: {
                        Text("почти одно").font(.caption)
                    } maximumValueLabel: {
                        Text("свободнее").font(.caption)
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
    @Binding var preview: PHAsset?
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var scanner: Scanner

    var body: some View {
        // Лучший выбираем среди тех, что ещё не в корзине.
        let free = group.assets.filter { !model.marked.contains($0.localIdentifier) }
        let best = scanner.best(free.isEmpty ? group.assets : free)
        let anyMarked = free.count < group.assets.count

        VStack(alignment: .leading, spacing: 10) {
            Text("\(group.assets.first?.dateText ?? "") · \(group.assets.count) шт.")
                .font(.subheadline).foregroundStyle(.secondary)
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
                Button("Оставить лучший") {
                    guard let best else { return }
                    withAnimation {
                        model.keepBest(best.localIdentifier, of: group.assets.map(\.localIdentifier))
                    }
                }
                .buttonStyle(.borderedProminent)
                Button(anyMarked ? "Готово" : "Оставить все") {
                    withAnimation { model.keep(free.map(\.localIdentifier)) }
                }
                .buttonStyle(.bordered)
                .disabled(free.isEmpty)
            }
            .padding(.horizontal)
            Text("Касание отмечает на удаление, долгое нажатие открывает крупно.")
                .font(.caption2).foregroundStyle(.secondary).padding(.horizontal)
        }
    }
}

// MARK: - Скриншоты

struct ScreenshotsView: View {
    @EnvironmentObject private var model: AppModel
    @State private var preview: PHAsset?

    private var sections: [Month] {
        model.months.compactMap { month in
            let shots = month.assets.filter { $0.mediaSubtypes.contains(.photoScreenshot) }
            return shots.isEmpty ? nil : Month(id: month.id, title: month.title, assets: shots)
        }
    }

    var body: some View {
        ScrollView {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 2), count: 4), spacing: 2) {
                ForEach(sections) { month in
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
        }
        .overlay {
            if model.screenshots.isEmpty { OgonekNote(title: "Скриншотов нет") }
        }
        .navigationTitle("Скриншоты")
        .paper()
        .modifier(TrashBar())
        .sheet(item: $preview) { PreviewScreen(asset: $0) }
    }

    private func header(_ month: Month) -> some View {
        // «Избранное» общей кнопкой не трогаем.
        let ids = month.assets.filter { !$0.isFavorite }.map(\.localIdentifier)
        let all = !ids.isEmpty && ids.allSatisfy { model.marked.contains($0) }
        return HStack {
            Text(month.title).font(.headline)
            Spacer()
            Button(all ? "Снять" : "Отметить все") {
                if all { model.unmark(ids) } else { model.mark(ids) }
            }
            .font(.subheadline)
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
            }
        }
    }
}

struct TrashView: View {
    @EnvironmentObject private var model: AppModel
    @State private var preview: PHAsset?
    @State private var working = false
    @State private var message: String?
    @State private var result: AppModel.Deletion?

    var body: some View {
        let list = model.markedAssets
        ScrollView {
            Text("Пока ничего не удалено. Касание возвращает файл, долгое нажатие открывает крупно.")
                .font(.footnote).foregroundStyle(.secondary).padding(.horizontal)
            Toggle(isOn: $model.trial) {
                Text("Пробный режим")
                Text("За один раз удаляется не больше \(AppModel.trialLimit) файлов")
            }
            .padding(16)
            .background(Color.card, in: RoundedRectangle(cornerRadius: 22))
            .padding(.horizontal, 20).padding(.vertical, 8)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 2), count: 4), spacing: 2) {
                ForEach(list, id: \.localIdentifier) { asset in
                    Tile(asset: asset)
                        .onTapGesture { withAnimation { model.unmark([asset.localIdentifier]) } }
                        .onLongPressGesture { preview = asset }
                }
            }
        }
        .overlay { if list.isEmpty { OgonekNote(title: "Корзина пуста", mood: .sleepy) } }
        .paper()
        .navigationTitle("Корзина")
        .safeAreaInset(edge: .bottom) {
            if !list.isEmpty {
                Button(role: .destructive, action: delete) {
                    Label("Удалить \(files(model.nextBatch.count)) · \(model.nextBatchBytes.fileSize)", systemImage: "trash")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent).tint(.red).controlSize(.large)
                .disabled(working)
                .accessibilityIdentifier("deleteButton")
                .padding()
            }
        }
        .sheet(item: $preview) { PreviewScreen(asset: $0) }
        .sheet(isPresented: Binding(get: { result != nil }, set: { if !$0 { result = nil } })) {
            if let result { DeletedSheet(count: result.count, bytes: result.bytes, exact: result.exact) }
        }
        .alert("Корзина", isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } })) {
            Button("Понятно") {}
        } message: {
            Text(message ?? "")
        }
    }

    private func delete() {
        working = true
        Task {
            do {
                result = try await model.deleteMarked()
            } catch let error as PHPhotosError where error.code == .userCancelled {
                // Отмена в системном окне: всё остаётся в корзине.
            } catch {
                message = "Не получилось удалить: \(error.localizedDescription)"
            }
            working = false
        }
    }
}
