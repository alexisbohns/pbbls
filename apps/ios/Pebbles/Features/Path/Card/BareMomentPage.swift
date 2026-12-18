import SwiftUI

/// A moment with no pebble (part C2, Decision 6): its object at the top, the
/// unsealed `CardRecto` the host hands in (the flight's `Flying` view, as a
/// pebble's card is), then the page's blocks as for a pebble but with no turn
/// and no privacy: the date row, the note, the voice, and last the place where
/// it becomes a pebble: "Not a pebble yet" (or "You started this" with a
/// draft), one sentence, **Make it a pebble** (Continue with a draft), the
/// page's one call to action, and "Add a few words" while the moment has none.
/// The object carries the title and the photo; the date row the date.
///
/// The blocks fade with the host's chrome and never fly. A completion's print
/// (`MarkPrint`) lands the pebble's mark on the object; it starts from the
/// object's frame (`BareMomentPageID.object`, `PrintStart`).
///
/// VoiceOver: the object (the title focus lands there after the open), the
/// date, the note, the voice, the place's kicker and sentence, then the buttons.
struct BareMomentPage<Object: View>: View {
    let detail: MomentDetail
    /// The moment's object at the card's width, flight modifiers included.
    let object: Object
    let onComplete: () -> Void
    var isCompleteDisabled = false
    /// The place's global frame (the print reads the object's now).
    var onPlaceFrame: (CGRect) -> Void = { _ in }
    /// D14: a Complete draft waits for this moment, so the place says "You
    /// started this" and the button reads Continue.
    var hasDraft = false
    /// D14: "Add a few words", offered by the host only while the moment has none.
    var onAddWords: (() -> Void)?
    /// The page's player for the moment's voice, owned by the host so it can stop
    /// it when the user leaves (#1728). Without one the voice machine is not drawn.
    var voicePlayback: VoicePlayback?

    var body: some View {
        VStack(spacing: CardLayout.blocksGap) {
            object
                .id(BareMomentPageID.object)
            BareMomentBlocks(detail: detail, onComplete: onComplete, isCompleteDisabled: isCompleteDisabled,
                             onPlaceFrame: onPlaceFrame, hasDraft: hasDraft, onAddWords: onAddWords,
                             voicePlayback: voicePlayback)
        }
        .padding(.horizontal, CardLayout.pageMargin)
        .frame(maxWidth: CardLayout.maxWidth + 2 * CardLayout.pageMargin)
        .frame(maxWidth: .infinity)
    }
}

/// The bare page's blocks under its object: the date row, the note, the voice
/// and the place. On their own so the mark's print (`MarkPrint`) can fade them
/// into the pebble's blocks while the object above stays put.
struct BareMomentBlocks: View {
    let detail: MomentDetail
    let onComplete: () -> Void
    var isCompleteDisabled = false
    var onPlaceFrame: (CGRect) -> Void = { _ in }
    var hasDraft = false
    var onAddWords: (() -> Void)?
    var voicePlayback: VoicePlayback?

    /// Absent in the references, where the blocks show at full opacity.
    @Environment(HeldCardHostModel.self) private var host: HeldCardHostModel?

    private var chrome: Double { host?.chrome ?? 1 }

    var body: some View {
        // The time in the device's hour cycle, as a pebble's page prints it.
        let dateline = CardDateline.text(detail.happenedAt, calendar: SpineCalendar.current,
                                         locale: SpineStrings.dateLocale)
        MomentPageBlocks(dateline: dateline, datelineLabel: dateline, words: detail.description,
                         hasVoice: detail.voice != nil && voicePlayback != nil, visibility: nil, turn: nil,
                         stone: Color.pebbles.outline, turnDisabled: true) {
            if let voice = detail.voice, let voicePlayback {
                MomentVoiceMachine(voice: voice, playback: voicePlayback, date: detail.happenedAt)
                    .id(voice.id)
            }
        } place: {
            BarePlace(onComplete: onComplete, isDisabled: isCompleteDisabled,
                      hasDraft: hasDraft, onAddWords: onAddWords)
                .id(BareMomentPageID.place)
                .anchorPreference(key: PrintAnchors.self, value: .bounds) { [.place: $0] }
                .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { onPlaceFrame($0) }
        }
        .opacity(chrome)
        // With the bar faded the blocks are neither pressed nor read.
        .allowsHitTesting(chrome > 0)
        .accessibilityHidden(chrome == 0)
    }
}

/// The bare page's scroll targets, outside the generic page so callers name
/// them without its object's type.
enum BareMomentPageID {
    /// The object at the page's top.
    static let object = "bare-object"
    /// The place block at the page's foot.
    static let place = "bare-place"
}

/// "Not a pebble yet": the kicker, one sentence, and the one call to action.
/// With a draft waiting it reads "You started this" and offers to continue;
/// "Add a few words" sits under the button while the moment has none (D14).
private struct BarePlace: View {
    let onComplete: () -> Void
    let isDisabled: Bool
    let hasDraft: Bool
    let onAddWords: (() -> Void)?

    var body: some View {
        VStack(spacing: 0) {
            Text(hasDraft ? CardStrings.placeStartedKicker : CardStrings.placeKicker)
                .spineType(.sectionLabel)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .accessibilityAddTraits(.isHeader)
            Text(CardStrings.placeBodyObject)
                .spineType(.placeBody)
                .foregroundStyle(Color.pebbles.onSurface)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 8)
            Button(action: onComplete) {
                Label { Text(hasDraft ? "Continue" : "Make it a pebble") } icon: {
                    PbblsGlyphView(.plusCircle, .row)
                }
            }
            .buttonStyle(PebblesPrimaryButtonStyle())
            .disabled(isDisabled)
            .padding(.top, 22)
            if let onAddWords {
                Button(action: onAddWords) {
                    Label { Text("Add a few words") } icon: {
                        PbblsGlyphView(.abstractPen, size: 20, relativeTo: .subheadline)
                    }
                }
                .pebblesFont(.subheadEmphasized)
                .foregroundStyle(Color.pebbles.primary)
                .frame(minHeight: 44)
                .padding(.top, Spacing.xs)
            }
        }
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity)
    }
}

/// The stone its card will carry, as a dashed outline: a medium neutral pebble,
/// whatever comes. The valence picker draws it for a stone not chosen yet.
struct GhostStone: View {
    var width: CGFloat = 64

    var body: some View {
        let stone = CardLayout.versoStoneSize(.medium)
        Canvas { context, size in
            let style = StrokeStyle(lineWidth: 1.25, dash: [4, 4])
            guard let outline = StoneRingGeometry.forStone(.neutralMedium)?.outline,
                  !outline.boundingRect.isEmpty else {
                context.stroke(Path(ellipseIn: CGRect(origin: .zero, size: size).insetBy(dx: 1, dy: 1)),
                               with: .color(Color.pebbles.outline), style: style)
                return
            }
            let box = outline.boundingRect
            let scale = min((size.width - 2) / box.width, (size.height - 2) / box.height)
            let fitted = outline.applying(CGAffineTransform(translationX: -box.minX, y: -box.minY)
                .concatenating(CGAffineTransform(scaleX: scale, y: scale))
                .concatenating(CGAffineTransform(translationX: 1, y: 1)))
            context.stroke(fitted, with: .color(Color.pebbles.outline), style: style)
        }
        .frame(width: width, height: width * stone.height / stone.width)
        .accessibilityHidden(true)
    }
}
