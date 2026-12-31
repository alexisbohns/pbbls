import Observation
import SwiftUI
import os

/// The answer to "share the photo too" for one moment (#1849 A8). It starts on
/// the moment's own answer, or the person's usual one; the first time there is
/// neither, nothing is preselected and they must pick. That first pick becomes
/// their usual answer; changing it on one moment later does not.
@Observable
@MainActor
final class PhotoAnswer {
    enum Usual: Equatable {
        case loading
        /// `profiles.default_share_photos`; nil when never asked.
        case known(Bool?)
        /// Unreadable: the question is asked, and nothing is remembered, since
        /// a usual answer may exist.
        case failed
    }

    private(set) var usual: Usual = .loading
    private(set) var picked: Bool?
    /// The answer of a moment already shared; nil otherwise.
    private let current: Bool?

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "sharing-photo")

    init(current: Bool? = nil) {
        self.current = current
    }

    private var preselected: Bool? {
        if let current { return current }
        if case .known(let answer) = usual { return answer }
        return nil
    }

    /// Nil while the person still has to pick.
    var value: Bool? { picked ?? preselected }
    /// Drawn as two choices with none selected, not as a switch.
    var mustPick: Bool { preselected == nil }
    var isLoading: Bool { current == nil && usual == .loading }

    /// No usual answer yet: this pick becomes it.
    var setsUsual: Bool { mustPick && usual == .known(nil) }

    func pick(_ answer: Bool) { picked = answer }

    func load(_ read: () async throws -> Bool?) async {
        guard usual == .loading else { return }
        do {
            usual = .known(try await read())
        } catch is CancellationError {
            return
        } catch {
            logger.error("usual photo answer read failed: \(error.localizedDescription, privacy: .private)")
            usual = .failed
        }
    }

    /// Writes the first answer as the usual one. Best effort: when it fails the
    /// question is simply asked again next time.
    func remember(_ write: (Bool) async throws -> Void) async {
        guard setsUsual, let picked else { return }
        do {
            try await write(picked)
        } catch {
            logger.error("usual photo answer write failed: \(error.localizedDescription, privacy: .private)")
        }
    }
}

/// The question's rows, in a `List`: two choices the first time, a switch after.
struct PhotoAnswerSection: View {
    let answer: PhotoAnswer

    var body: some View {
        Section {
            if answer.isLoading {
                ProgressView()
                    .frame(maxWidth: .infinity)
                    .pebblesListRow(position: .only)
            } else if answer.mustPick {
                SharingChoiceRow(title: "Share the photo too", glyph: .cameraFocus,
                                 isSelected: answer.value == true) { answer.pick(true) }
                    .pebblesListRow(position: .top)
                SharingChoiceRow(title: "Keep the photo private", glyph: .lock,
                                 isSelected: answer.value == false) { answer.pick(false) }
                    .pebblesListRow(position: .bottom)
                if answer.setsUsual { UsualAnswerLine() }
            } else {
                Toggle(isOn: Binding(get: { answer.value ?? false }, set: { answer.pick($0) })) {
                    Text("Share the photo too").foregroundStyle(Color.pebbles.onSurface)
                }
                .tint(Color.pebbles.primary)
                .pebblesListRow(position: .only)
            }
        } header: {
            Text("Photo").pebblesSectionHeader()
        }
    }
}

/// Said with the first question. A plain row, not a `footer:`: a plain-style
/// list draws footers as opaque cells.
struct UsualAnswerLine: View {
    var body: some View {
        Text("Pick one. Your answer is kept for next time, and you can change it in Settings.")
            .pebblesFont(.subhead)
            .foregroundStyle(Color.pebbles.onSurfaceVariant)
            .listRowBackground(Color.clear)
            .listRowSeparator(.hidden)
    }
}

/// One choice of a list: its icon, its name, what it holds, a tick when chosen.
struct SharingChoiceRow: View {
    let title: LocalizedStringResource
    let glyph: PbblsGlyph
    var detail: String?
    let isSelected: Bool
    /// The row opens a list of its own.
    var opens = false
    let action: () -> Void

    var body: some View {
        Button {
            TapHaptics.play(.selection)
            action()
        } label: {
            HStack(spacing: Spacing.md) {
                PbblsGlyphView(glyph, style: AnyShapeStyle(Color.pebbles.onSurfaceVariant))
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).foregroundStyle(Color.pebbles.onSurface)
                    if let detail {
                        Text(verbatim: detail)
                            .pebblesFont(.subhead)
                            .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    }
                }
                Spacer(minLength: Spacing.sm)
                if isSelected {
                    PbblsGlyphView(.checkmarkDot, style: AnyShapeStyle(Color.pebbles.primary))
                }
                if opens {
                    Image(systemName: "chevron.right")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(Color.pebbles.outline)
                }
            }
            .frame(minHeight: 32)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(isSelected ? [.isButton, .isSelected] : .isButton)
    }
}
