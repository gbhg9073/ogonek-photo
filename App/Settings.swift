import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var buddy: Buddy
    @AppStorage("theme") private var theme = ThemeMode.system.rawValue
    @AppStorage("swipeHint") private var swipeHint = true
    @State private var guide = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                Button { guide = true } label: {
                    HStack(spacing: 14) {
                        Image(systemName: "questionmark.circle")
                            .font(.title2)
                            .foregroundStyle(Color.clay)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Как пользоваться").font(.og(.body, .medium)).foregroundStyle(.primary)
                            Text("Короткая инструкция с картинками").font(.og(.footnote)).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                    }
                    .padding(16)
                    .background(Color.card, in: RoundedRectangle(cornerRadius: 22))
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("openGuide")

                group("Оформление") {
                    ForEach(Array(ThemeMode.allCases.enumerated()), id: \.element) { i, mode in
                        if i > 0 { Divider().padding(.leading, 52) }
                        Button { theme = mode.rawValue } label: {
                            HStack(spacing: 14) {
                                Image(systemName: theme == mode.rawValue ? "largecircle.fill.circle" : "circle")
                                    .font(.title3)
                                    .foregroundStyle(theme == mode.rawValue ? Color.clay : Color.secondary)
                                Text(mode.title).font(.og(.body)).foregroundStyle(.primary)
                                Spacer()
                            }
                            .padding(.horizontal, 16).padding(.vertical, 12)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(theme == mode.rawValue ? .isSelected : [])
                        .accessibilityIdentifier("theme_\(mode.rawValue)")
                    }
                }

                group("Огонёк") {
                    HStack(spacing: 10) {
                        Ogonek(mood: buddy.enabled ? .happy : .sleepy).frame(width: 44, height: 44)
                        Toggle(isOn: Binding(get: { buddy.enabled }, set: { buddy.changeEnabled($0) })) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Огонёк заглядывает в гости").font(.og(.body))
                                Text("Иногда выглядывает из-за края экрана и говорит доброе слово. Нажмите на него, чтобы он отдохнул.")
                                    .font(.og(.footnote)).foregroundStyle(.secondary)
                            }
                        }
                        .tint(.sage)
                        .accessibilityIdentifier("buddySwitch")
                    }
                    .padding(16)
                    if buddy.sleeping {
                        Divider()
                        HStack {
                            Text("Отдыхает до \(buddy.sleepUntil.formatted(date: .omitted, time: .shortened))")
                                .font(.og(.subheadline)).foregroundStyle(.secondary)
                            Spacer()
                            Button("Разбудить") { buddy.wake() }.font(.og(.subheadline, .medium))
                        }
                        .padding(.horizontal, 16).padding(.vertical, 12)
                    }
                }

                group("Удаление") {
                    Toggle(isOn: $model.trial) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Пробный режим").font(.og(.body))
                            Text("За один раз удаляется не больше \(AppModel.trialLimit) файлов")
                                .font(.og(.footnote)).foregroundStyle(.secondary)
                        }
                    }
                    .tint(.sage)
                    .padding(16)
                    Divider()
                    HStack {
                        Text("Подсказка «как листать»").font(.og(.body))
                        Spacer()
                        Button(swipeHint ? "Покажется" : "Показать снова") { swipeHint = true }
                            .font(.og(.subheadline, .medium))
                            .disabled(swipeHint)
                    }
                    .padding(.horizontal, 16).padding(.vertical, 12)
                }

                Text("Фото не покидают телефон: всё проверяется прямо на нём. Без вашего подтверждения ничего не удаляется, а удалённое ещё 30 дней можно вернуть из альбома «Недавно удалённые».")
                    .font(.og(.footnote)).foregroundStyle(.secondary)
            }
            .padding(.horizontal, 20).padding(.vertical, 12)
        }
        .paper()
        .navigationTitle("Настройки")
        .fullScreenCover(isPresented: $guide) { GuideView { guide = false } }
    }

    private func group<Content: View>(_ title: String, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Overline(title).padding(.leading, 6)
            VStack(spacing: 0) { content() }
                .background(Color.card, in: RoundedRectangle(cornerRadius: 22))
        }
    }
}
