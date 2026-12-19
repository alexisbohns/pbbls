import SwiftUI

/// "Its card" (plan Task 5): the moment drawn large in the selected model,
/// the row of the models it meets to swipe or tap, and one button. Serves the
/// Complete flow's card phase and the held card's "Change card"; the host
/// owns the model and leaves in `onDone`.
///
/// The host reads `model.phase`, never `confirm()`'s result (ruling R5): the
/// error line shows on `.failed`, the button spins and is disabled on
/// `.saving`, and `onDone` fires when the phase reaches `.done`, which it
/// observes, so a save whose task outlived a tap still lands.
///
/// Weight: each option is drawn once at the Path's width and scaled into its
/// slot, memoised (`MomentCardPickerObject` is equatable on its content, so a
/// selection change redraws the rings, not the objects). Nothing animates at
/// rest; the photo's ratio eases once when its probe lands, as the hosts do.
struct MomentCardPicker: View {
    let model: CardChoiceModel
    let context: MomentObjectContext
    let onDone: () -> Void

    @Environment(SnapAspectCache.self) private var aspects: SnapAspectCache?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @AccessibilityFocusState private var titleFocused: Bool
    /// The photo's ratio when the snapshot came without one; nil holds the pending square.
    @State private var probedRatio: CGFloat?

    init(model: CardChoiceModel, context: MomentObjectContext, onDone: @escaping () -> Void) {
        self.model = model
        self.context = context
        self.onDone = onDone
    }

    var body: some View {
        GeometryReader { proxy in
            ScrollView {
                MomentCardPickerContent(model: model, context: context, width: proxy.size.width,
                                        ratio: probedRatio, titleFocus: $titleFocused)
                    .padding(.bottom, Spacing.xl)
            }
        }
        .background(Color.pebbles.surface)
        .onAppear { titleFocused = true }
        .onChange(of: model.phase) { _, phase in
            if phase == .done { onDone() }
        }
        .task(id: model.snapshot.photoPath) { await probe() }
    }

    /// The ratio from the session's cache, at once when known, else probed and
    /// eased in (snapped under Reduce Motion). A snapshot that carries its
    /// ratio needs no probe.
    private func probe() async {
        guard model.snapshot.photoRatio == nil, let path = model.snapshot.photoPath, let aspects else { return }
        if let known = aspects.ratio(for: path) {
            probedRatio = known
            return
        }
        guard let ratio = await aspects.probe(path) else { return }
        if reduceMotion {
            probedRatio = ratio
        } else {
            withAnimation(.easeOut(duration: 0.24)) { probedRatio = ratio }
        }
    }
}

/// The picker at a given page width, without the scroll, so a reference can
/// render it. `titleFocus` is nil there and the row does not scroll: under
/// `ImageRenderer` a focused view and a scroll view draw nothing.
struct MomentCardPickerContent: View {
    let model: CardChoiceModel
    let context: MomentObjectContext
    let width: CGFloat
    /// A probed photo ratio, used when the model's snapshot has none.
    var ratio: CGFloat?
    var titleFocus: AccessibilityFocusState<Bool>.Binding?
    /// False lays the row out flat, for `ImageRenderer`.
    var rowScrolls = true

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// The snapshot every option draws: the model's, at the probed ratio until it carries its own.
    private var snapshot: MomentObjectSnapshot {
        let own = model.snapshot
        guard own.photoRatio == nil, own.photoPath != nil, let ratio else { return own }
        return own.with(ratio: ratio)
    }

    private var swap: Animation? { reduceMotion ? nil : .easeInOut(duration: 0.2) }

    var body: some View {
        let snapshot = snapshot
        VStack(spacing: Spacing.xl) {
            header
                .padding(.horizontal, CardLayout.pageMargin)
            preview(snapshot)
            MomentCardPickerRow(model: model, snapshot: snapshot, context: context,
                                column: SpineLayout.column(width: width), scrolls: rowScrolls)
            footer
                .padding(.horizontal, CardLayout.pageMargin)
        }
        .padding(.top, Spacing.lg)
        .frame(width: width)
    }

    private var header: some View {
        VStack(spacing: Spacing.xs) {
            Text("Its card")
                .pebblesFont(.title)
                .foregroundStyle(Color.pebbles.onSurface)
                .accessibilityAddTraits(.isHeader)
                .focusedTitle(titleFocus)
            Text("Pick how this moment looks.")
                .pebblesFont(.body)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity)
    }

    /// The selected model, large, at the held card's width: the form the opened
    /// page draws, with the model's own VoiceOver label.
    private func preview(_ snapshot: MomentObjectSnapshot) -> some View {
        ZStack {
            if let type = MomentObjects.registered(model.selection) {
                MomentCardPickerObject(type: type, snapshot: snapshot, width: CardLayout.cardWidth(available: width),
                                       context: context, form: .opened)
                    .equatable()
                    .id(model.selection)
                    .transition(.opacity)
            }
        }
        .frame(maxWidth: .infinity)
        .animation(swap, value: model.selection)
    }

    private var footer: some View {
        VStack(spacing: Spacing.sm) {
            if model.phase == .failed {
                Text("Couldn't save the card.")
                    .pebblesFont(.meta)
                    .foregroundStyle(Color.pebbles.error)
                    .multilineTextAlignment(.center)
            }
            Button {
                // Unstructured: the save outlives this view; the host leaves on `.done`.
                Task { _ = await model.confirm() }
            } label: {
                Text(model.phase == .failed ? "Try again" : "Looks good")
            }
            .buttonStyle(PebblesPrimaryButtonStyle(isLoading: model.phase == .saving))
            .disabled(model.phase == .saving || model.phase == .done)
        }
    }
}

/// The row: every option drawn at the Path's width, scaled to one height, its
/// name under it, the selection ringed. One adjustable element for VoiceOver
/// ("Card", the selected name); the thumbnails are hidden from it.
private struct MomentCardPickerRow: View {
    let model: CardChoiceModel
    let snapshot: MomentObjectSnapshot
    let context: MomentObjectContext
    /// The Path's column at this page width, as `SpineCard` is given it.
    let column: CGFloat
    let scrolls: Bool

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// Every thumbnail's height: the objects keep their aspect under it.
    static let thumbHeight: CGFloat = 132
    private static let ringInset: CGFloat = 5
    private static let ringWidth: CGFloat = 2

    var body: some View {
        Group {
            if scrolls {
                ScrollViewReader { proxy in
                    ScrollView(.horizontal, showsIndicators: false) {
                        options
                    }
                    .onAppear { proxy.scrollTo(model.selection, anchor: .center) }
                    .onChange(of: model.selection) { _, slug in
                        if reduceMotion {
                            proxy.scrollTo(slug, anchor: .center)
                        } else {
                            withAnimation(.easeInOut(duration: 0.25)) { proxy.scrollTo(slug, anchor: .center) }
                        }
                    }
                }
            } else {
                options
                    .fixedSize()
                    .frame(minWidth: 0, maxWidth: .infinity, alignment: .leading)
                    .clipped()
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("Card"))
        .accessibilityValue(Text(MomentObjectNames.name(for: model.selection)))
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: model.step(by: 1)
            case .decrement: model.step(by: -1)
            @unknown default: break
            }
        }
    }

    private var options: some View {
        HStack(alignment: .top, spacing: Spacing.md) {
            ForEach(model.options, id: \.self) { slug in
                option(slug)
                    .id(slug)
            }
        }
        .padding(.horizontal, CardLayout.pageMargin)
    }

    @ViewBuilder
    private func option(_ slug: String) -> some View {
        if let type = MomentObjects.registered(slug) {
            let selected = slug == model.selection
            Button {
                model.select(slug)
            } label: {
                VStack(spacing: Spacing.sm) {
                    MomentCardPickerObject(type: type, snapshot: snapshot, width: pathWidth(type), context: context,
                                           form: .path)
                        .equatable()
                        .frame(width: thumbWidth(type), height: Self.thumbHeight)
                        .padding(Self.ringInset)
                        .overlay {
                            RoundedRectangle(cornerRadius: Spacing.sm, style: .continuous)
                                .strokeBorder(selected ? Color.pebbles.primary : Color.clear,
                                              lineWidth: Self.ringWidth)
                        }
                    Text(MomentObjectNames.name(for: slug))
                        .pebblesFont(selected ? .metaEmphasized : .meta)
                        .foregroundStyle(selected ? Color.pebbles.onSurface : Color.pebbles.onSurfaceVariant)
                        .lineLimit(1)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }

    /// The width `SpineCard` gives the model on the Path: today's card at
    /// `CardSizes`' width in its shell, a model with its own ground at `ObjectSizes.pathWidth`.
    private func pathWidth(_ type: any MomentObject.Type) -> CGFloat {
        if type.wearsCardShell {
            return CardSizes.cardSize(intensity: snapshot.intensity, ratio: snapshot.photoRatio, column: column).width
        }
        return ObjectSizes.pathWidth(aspect: type.aspect(for: snapshot), intensity: snapshot.intensity,
                                     column: column, slug: type.slug)
    }

    /// The thumbnail's width at `thumbHeight`, from the model's aspect (the
    /// pending square until the photo's ratio is known).
    private func thumbWidth(_ type: any MomentObject.Type) -> CGFloat {
        let aspect = type.aspect(for: snapshot)
        let usable = aspect.isFinite && aspect > 0 ? aspect : CardSizes.pendingRatio
        return Self.thumbHeight * usable
    }
}

/// One model drawing the snapshot as a host does: today's card in its shell, a
/// model with its own ground bare. In the Path form it is a thumbnail: drawn at
/// `width`, then scaled to the frame its parent gives it, hidden from
/// VoiceOver. In the opened form it is the large preview, drawn at its size
/// with the model's own label.
///
/// Equatable on what it draws (the model, the content, the width, the form):
/// the context is the picker's, fixed for its life, so it is left out and a
/// selection change does not redraw an option.
private struct MomentCardPickerObject: View, Equatable {
    let type: any MomentObject.Type
    let snapshot: MomentObjectSnapshot
    let width: CGFloat
    let context: MomentObjectContext
    let form: MomentObjectForm

    static func == (lhs: Self, rhs: Self) -> Bool {
        lhs.type.slug == rhs.type.slug && lhs.snapshot == rhs.snapshot && lhs.width == rhs.width
            && lhs.form == rhs.form
    }

    var body: some View {
        switch form {
        case .path:
            drawn
                .frame(width: width, height: width / usableAspect)
                .modifier(ScaledToFit(width: width, height: width / usableAspect))
                .accessibilityHidden(true)
                .allowsHitTesting(false)
        case .opened:
            if type.wearsCardShell {
                drawn.accessibilityElement(children: .contain)
            } else {
                drawn.accessibilityElement(children: .combine)
            }
        }
    }

    private var usableAspect: CGFloat {
        let aspect = type.aspect(for: snapshot)
        return aspect.isFinite && aspect > 0 ? aspect : CardSizes.pendingRatio
    }

    @ViewBuilder
    private var drawn: some View {
        let object = MomentObjects.view(type, snapshot: snapshot, width: width, context: objectContext)
        if type.wearsCardShell {
            SpineCardShell(emotion: context.palette, polarity: snapshot.valence.polarity,
                           intensity: snapshot.intensity) {
                object
            }
        } else {
            object
        }
    }

    /// The picker's context in this form: the Path's three named souls on a
    /// thumbnail, the opened page's eight and its VoiceOver reading on the preview.
    private var objectContext: MomentObjectContext {
        var objectContext = context
        objectContext.form = form
        objectContext.titleFocus = nil
        objectContext.accessible = form == .opened
        objectContext.namedInFull = form == .opened ? PeopleLines.namedOnCard : 3
        return objectContext
    }
}

/// Scales a view drawn at `width` × `height` to fit the frame its parent proposes.
private struct ScaledToFit: ViewModifier {
    let width: CGFloat
    let height: CGFloat

    func body(content: Content) -> some View {
        GeometryReader { proxy in
            let scale = min(proxy.size.width / max(width, 1), proxy.size.height / max(height, 1))
            content
                .scaleEffect(scale)
                .frame(width: proxy.size.width, height: proxy.size.height)
        }
    }
}

private extension View {
    /// `accessibilityFocused` when the picker passes a binding; nothing under `ImageRenderer`.
    @ViewBuilder
    func focusedTitle(_ binding: AccessibilityFocusState<Bool>.Binding?) -> some View {
        if let binding {
            accessibilityFocused(binding)
        } else {
            self
        }
    }
}
