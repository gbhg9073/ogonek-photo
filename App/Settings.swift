import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var buddy: Buddy
    @AppStorage("theme") private var theme = ThemeMode.system.rawValue
    @AppStorage("swipeHint") private var swipeHint = true
    @State private var guide = false
    @State private var languages = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                Button { guide = true } label: {
                    HStack(spacing: 14) {
                        Image(systemName: "questionmark.circle")
                            .font(.title2)
                            .foregroundStyle(Color.clay)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(t("Как пользоваться")).font(.og(.body, .medium)).foregroundStyle(.primary)
                            Text(t("Короткая инструкция с картинками")).font(.og(.footnote)).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Image(systemName: "chevron.forward").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                    }
                    .padding(16)
                    .background(Color.card, in: RoundedRectangle(cornerRadius: 22))
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("openGuide")

                group(t("Язык")) {
                    Button { languages = true } label: {
                        HStack(spacing: 14) {
                            Image(systemName: "globe").font(.title3).foregroundStyle(Color.clay)
                            Text(I18n.language.name).font(.og(.body)).foregroundStyle(.primary)
                            Spacer()
                            Image(systemName: "chevron.forward").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                        }
                        .padding(16)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("language")
                }

                group(t("Оформление")) {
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

                group(t("Огонёк")) {
                    HStack(spacing: 10) {
                        Ogonek(mood: buddy.enabled ? .happy : .sleepy).frame(width: 44, height: 44)
                        Toggle(isOn: Binding(get: { buddy.enabled }, set: { buddy.changeEnabled($0) })) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(t("Огонёк заглядывает в гости")).font(.og(.body))
                                Text(t("Иногда выглядывает из-за края экрана и говорит доброе слово. Нажмите на него, чтобы он отдохнул."))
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
                            Text(t("Отдыхает до {0}", buddy.sleepUntil.formatted(date: .omitted, time: .shortened)))
                                .font(.og(.subheadline)).foregroundStyle(.secondary)
                            Spacer()
                            Button(t("Разбудить")) { buddy.wake() }.font(.og(.subheadline, .medium))
                        }
                        .padding(.horizontal, 16).padding(.vertical, 12)
                    }
                }

                group(t("Удаление")) {
                    Toggle(isOn: $model.trial) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(t("Пробный режим")).font(.og(.body))
                            Text(t("За один раз удаляется не больше {0} файлов", AppModel.trialLimit))
                                .font(.og(.footnote)).foregroundStyle(.secondary)
                        }
                    }
                    .tint(.sage)
                    .padding(16)
                    Divider()
                    HStack {
                        Text(t("Подсказка «как листать»")).font(.og(.body))
                        Spacer()
                        Button(swipeHint ? t("Покажется") : t("Показать снова")) { swipeHint = true }
                            .font(.og(.subheadline, .medium))
                            .disabled(swipeHint)
                    }
                    .padding(.horizontal, 16).padding(.vertical, 12)
                }

                Text(t("Фото не покидают телефон: всё проверяется прямо на нём. Без вашего подтверждения ничего не удаляется, а удалённое ещё 30 дней можно вернуть из альбома «Недавно удалённые»."))
                    .font(.og(.footnote)).foregroundStyle(.secondary)
            }
            .padding(.horizontal, 20).padding(.vertical, 12)
        }
        .paper()
        .navigationTitle(t("Настройки"))
        .fullScreenCover(isPresented: $guide) { GuideView { guide = false } }
        .sheet(isPresented: $languages) { LanguageSheet() }
    }

    private func group<Content: View>(_ title: String, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Overline(title).padding(.leading, 6)
            VStack(spacing: 0) { content() }
                .background(Color.card, in: RoundedRectangle(cornerRadius: 22))
        }
    }
}
