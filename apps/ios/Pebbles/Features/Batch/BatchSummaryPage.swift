import SwiftUI

/// What the batch became (F6): the moments kept, what failed with Retry, and
/// those still without a name.
struct BatchSummaryPage: View {
    let model: BatchModel
    /// Done, with nil, or the page of one of the moments.
    let onLeave: (UUID?) -> Void

    @Environment(\.dynamicTypeSize) private var typeSize

    private var kept: Int { model.keptCount }
    private var failed: Int { model.failedCount }
    private var isInTrouble: Bool { failed > 0 || model.unsavedCount > 0 }

    var body: some View {
        VStack(spacing: 0) {
            KeptBar(title: title, showsTitle: false, isLeaving: model.isLeaving, onDone: { onLeave(nil) })
            ScrollView { content }
                .scrollBounceBehavior(.basedOnSize)
            if !model.unnamed.isEmpty {
                RecordBottomBar {
                    Button(action: model.nameOthers) {
                        Text(nameThem).multilineTextAlignment(.center).padding(.horizontal, Spacing.md)
                    }
                    .buttonStyle(PebblesPrimaryButtonStyle())
                }
            }
        }
        .onChange(of: model.isRetrying) { _, isRetrying in
            let said: LocalizedStringResource = isRetrying ? "Trying again."
                : isInTrouble ? "Some of it still didn’t go through." : "Everything is saved."
            AccessibilityNotification.Announcement(String(localized: said)).post()
        }
    }

    private var title: LocalizedStringResource { kept == 0 ? "No moment kept" : "\(kept) moments kept" }
    private var nameThem: LocalizedStringResource {
        model.unnamed.count == kept ? "Name all \(kept)" : "Name the other \(model.unnamed.count)"
    }

    private var content: some View {
        VStack(alignment: .leading, spacing: Spacing.lg) {
            VStack(alignment: .leading, spacing: Spacing.md) {
                Text(title)
                    .pebblesFont(.title)
                    .foregroundStyle(Color.pebbles.onSurface)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)
                if kept > 0 { BatchLockLine(text: "Only for you. Open a moment to show it.") }
            }
            BatchGrid { ForEach(model.items) { tile($0) } }
            if isInTrouble { trouble }
            if !model.unnamed.isEmpty {
                Text("\(model.unnamed.count) still have no name. You’ll find them at their dates, on your path.")
                    .spineType(.batchNote)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, Spacing.lg)
        .padding(.top, Spacing.sm)
        .padding(.bottom, Spacing.lg)
    }

    @ViewBuilder
    private func tile(_ item: BatchItem) -> some View {
        if item.state == .kept, let momentId = item.momentId {
            let name = model.name(of: item.id)
            Button { onLeave(momentId) } label: {
                VStack(alignment: .leading, spacing: Spacing.xs) {
                    BatchTile(image: model.thumbs[item.id]) { EmptyView() }
                    // One line for both, so a row keeps its height.
                    ZStack(alignment: .leading) {
                        Text(verbatim: " ").spineType(.batchName)
                        if let name {
                            // The hand's last letter runs past its width: the space gives it room.
                            Text(verbatim: "\(name) ").spineType(.batchName).lineLimit(1)
                        } else {
                            Text(verbatim: BatchWhen.time(item.happenedAt)).spineType(.batchTime)
                        }
                    }
                    .foregroundStyle(Color.pebbles.onSurface)
                }
            }
            .buttonStyle(.plain)
            .disabled(model.isLeaving)
            .accessibilityLabel(Text("Open \(name ?? BatchWhen.dayAndTime(item.happenedAt))"))
        } else {
            VStack(alignment: .leading, spacing: Spacing.xs) {
                BatchTile(image: model.thumbs[item.id], isFaded: true) { BatchTileMark(state: item.state) }
                ZStack(alignment: .leading) {
                    Text(verbatim: " ").spineType(.batchName)
                    // On its way again, the wheel says it.
                    if item.state == .failed {
                        Text("Not sent").spineType(.batchFailed).foregroundStyle(Color.pebbles.error)
                    }
                }
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text("Photo"))
            .accessibilityValue(Text(item.state == .failed ? "Not sent" : "Trying again."))
        }
    }

    // MARK: - What failed

    private var trouble: some View {
        let layout = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: Spacing.md))
            : AnyLayout(HStackLayout(spacing: Spacing.md))
        return layout {
            VStack(alignment: .leading, spacing: Spacing.xs) {
                if failed > 0 { Text(verbatim: failedLine) }
                if model.unsavedCount > 0 { Text("What you wrote on \(model.unsavedCount) moments isn’t saved.") }
            }
            .pebblesFont(.subheadEmphasized)
            .foregroundStyle(Color.pebbles.onErrorContainer)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            retry
        }
        .padding(Spacing.md + 2)
        .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Color.pebbles.errorContainer))
    }

    /// Two sentences: how many failed, and that the others did not.
    private var failedLine: String {
        guard kept > 0 else { return String(localized: "Your photos didn’t go through.") }
        return [String(localized: "\(failed) photos didn’t go through."),
                String(localized: "The other \(kept) are safe.")]
            .joined(separator: " ")
    }

    private var retry: some View {
        Button { Task { await model.retry() } } label: {
            ZStack {
                Text("Retry").pebblesFont(.subheadEmphasized).opacity(model.isRetrying ? 0 : 1)
                if model.isRetrying { ProgressView().tint(Color.pebbles.error) }
            }
            .foregroundStyle(Color.pebbles.error)
            .padding(.horizontal, Spacing.lg)
            .frame(minHeight: 44)
            .background(Capsule().fill(Color.pebbles.surfaceContainerLowest))
        }
        .buttonStyle(.plain)
        // The wheel replaces the word: VoiceOver keeps it.
        .accessibilityLabel(Text("Retry"))
        .disabled(model.isRetrying || model.isLeaving)
    }
}
