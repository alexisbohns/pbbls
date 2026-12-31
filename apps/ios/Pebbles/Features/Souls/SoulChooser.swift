import SwiftUI
import os

/// The one chooser, three hosts (souls spec Summary): a header slot (the
/// People tab's prompts), the Usual tiles, then everyone A to Z or the search
/// results, and the bottom bar. In `.pick` the tray carries the pills and the
/// button; in `.browse` tiles and rows open a person.
///
/// The host passes `model` (its selection is the host's answer), the souls to
/// render come from `ReferenceDataService` and are refreshed on appear because
/// the cache only refreshes on soul mutations, so counts would lag every pebble
/// recorded since launch.
struct SoulChooser<Header: View>: View {
    let model: SoulChooserModel
    let title: LocalizedStringResource?
    /// Browse mode: a tile or row was tapped.
    var onOpen: (SoulWithGlyph) -> Void = { _ in }
    /// Pick mode: the tray's button.
    var onConfirm: () -> Void = {}
    /// Pick mode: the host is writing the choice, nothing can be touched.
    var isConfirming = false
    /// Pick mode: why the last confirm failed; the button offers to try again.
    var confirmError: String?
    /// Pick mode: asks whether someone picked is also a connection (F16); nil asks nothing.
    var linking: SoulLinking?
    /// A soul was created inline; the host decides what follows (a picker
    /// selects it, the People tab opens it).
    var onCreated: (SoulWithGlyph) -> Void = { _ in }
    /// Browse mode, when set: a long press on a tile or a row offers Delete
    /// and the host confirms (the People tab owns the dialog and the delete).
    var onDeleteRequest: ((SoulWithGlyph) -> Void)?
    /// Reference renders only: `ImageRenderer` draws neither ScrollView content nor TextFields.
    var scrolls = true
    @ViewBuilder var header: () -> Header

    @Environment(SupabaseService.self) private var supabase
    @Environment(ReferenceDataService.self) private var refs
    @Environment(AchievementsService.self) private var achievements
    @Environment(\.dynamicTypeSize) private var typeSize

    @State private var addError: String?

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "souls.chooser")

    var body: some View {
        Group {
            if scrolls {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 0) { list }
                        .padding(.bottom, Spacing.xxl)
                }
                .scrollDismissesKeyboard(.interactively)
                .safeAreaInset(edge: .bottom, spacing: 0) { bottomBar }
            } else {
                VStack(spacing: 0) {
                    // A flexible frame grows to a taller child; the clear canvas keeps the remaining height.
                    Color.clear
                        .overlay(alignment: .top) {
                            VStack(alignment: .leading, spacing: 0) { list }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        .clipped()
                    bottomBar.fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .disabled(isConfirming)
        .task {
            // An empty cache after a failed refetch is not a journal without anyone.
            if await refs.refreshSouls() { model.replaceSouls(refs.souls) }
        }
        .onChange(of: refs.souls) { _, souls in model.replaceSouls(souls) }
        .onChange(of: model.isSearching) { _, searching in
            if !searching { addError = nil }
        }
    }

    // MARK: Sections

    @ViewBuilder
    private var list: some View {
        if let title {
            Text(title)
                .pebblesFont(.title)
                .foregroundStyle(Color.pebbles.onSurface)
                .padding(.horizontal, Spacing.lg)
                .padding(.bottom, Spacing.md)
        }
        header()
        if model.isSearching && !model.trimmedQuery.isEmpty {
            results
        } else {
            usual
            sections
        }
    }

    private var bottomBar: some View {
        VStack(spacing: Spacing.sm) {
            if let confirmError {
                Text(verbatim: confirmError)
                    .pebblesFont(.subhead)
                    .foregroundStyle(Color.pebbles.error)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, Spacing.lg)
            }
            // Not over the keyboard: the rows for someone new ask it there.
            if let linking, !model.isSearching {
                SoulLinkQuestionLine(linking: linking, staged: model.staged)
                    .padding(.horizontal, Spacing.lg)
            }
            if let label = model.buttonLabel {
                SoulPillTray(
                    selected: model.staged,
                    label: confirmError == nil ? label : .retry,
                    isBusy: isConfirming,
                    onRemove: { model.remove($0) },
                    onConfirm: { if !isLinking { model.confirm(onConfirm) } },
                    isConfirmDisabled: model.isAdding || isLinking,
                    scrolls: scrolls
                )
                .padding(.horizontal, Spacing.lg)
            }
            SoulChooserBottomBar(model: model, onAdd: { name in Task { await add(name) } }, addError: addError,
                                 rendersStatic: !scrolls)
                .disabled(model.isAdding || isLinking)
        }
        .padding(.vertical, Spacing.sm)
        .background(
            LinearGradient(colors: [Color.pebbles.surface.opacity(0), Color.pebbles.surface],
                           startPoint: .top, endPoint: .bottom)
                .frame(height: 24),
            alignment: .top
        )
        .background(Color.pebbles.surface.opacity(0.92).ignoresSafeArea(edges: .bottom))
    }

    private var isLinking: Bool { linking?.isSaving == true }

    @ViewBuilder
    private var usual: some View {
        let people = model.usual
        if !people.isEmpty {
            sectionTitle(Text("Usual"))
            // Three across from the accessibility sizes so a name still fits its tile (S8).
            let columns = typeSize.isAccessibilitySize ? 3 : 4
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 4), count: columns), spacing: 4) {
                ForEach(people) { soul in
                    deletable(soul) {
                        SoulTile(soul: soul, isSelected: model.isSelected(soul.id),
                                 showsSelection: model.mode != .browse,
                                 isLinked: linking?.isLinked(soul.id) == true) {
                            tapped(soul)
                        }
                    }
                }
            }
            .padding(.horizontal, Spacing.md)
            .padding(.bottom, Spacing.sm)
        }
    }

    @ViewBuilder
    private var sections: some View {
        ForEach(model.sections) { section in
            sectionTitle(Text(verbatim: section.letter))
            VStack(spacing: 0) {
                ForEach(section.souls) { soul in
                    row(soul)
                }
            }
            .padding(.horizontal, Spacing.lg)
        }
    }

    @ViewBuilder
    private var results: some View {
        VStack(spacing: 0) {
            if model.canAdd {
                addRows(model.trimmedQuery)
                    .disabled(model.isAdding || isLinking)
                    .padding(.horizontal, Spacing.lg)
                    .padding(.bottom, Spacing.sm)
            }
            ForEach(model.results) { soul in
                row(soul)
            }
            .padding(.horizontal, Spacing.lg)
        }
        usual
    }

    /// Someone new; when a connection has that name, linked to it or not.
    @ViewBuilder
    private func addRows(_ name: String) -> some View {
        if let linking, let match = linking.match(name) {
            VStack(spacing: Spacing.sm) {
                SoulAddRow(name: name, kind: .linked(match)) {
                    Task { await adding(name) { await linking.addAndLink(to: match, create: $0) } }
                }
                SoulAddRow(name: name, kind: .apart) {
                    Task { await adding(name) { await linking.addApart(from: match, create: $0) } }
                }
            }
        } else {
            SoulAddRow(name: name) { Task { await add(name) } }
        }
    }

    private func row(_ soul: SoulWithGlyph) -> some View {
        deletable(soul) {
            SoulRow(soul: soul, trailing: trailing(for: soul),
                    isLinked: linking?.isLinked(soul.id) == true) { tapped(soul) }
                .overlay(alignment: .bottom) { Divider().overlay(Color.pebbles.rule) }
        }
    }

    /// The host's Delete on a long press, only when it asked for one.
    @ViewBuilder
    private func deletable<Content: View>(_ soul: SoulWithGlyph, @ViewBuilder content: () -> Content) -> some View {
        if let onDeleteRequest {
            content()
                .pebblesContextMenu([.delete { onDeleteRequest(soul) }])
        } else {
            content()
        }
    }

    private func trailing(for soul: SoulWithGlyph) -> SoulRow.Trailing {
        if model.mode == .browse { return .chevron }
        return model.isSelected(soul.id) ? .tick : .plus
    }

    private func sectionTitle(_ text: Text) -> some View {
        text
            .pebblesFont(.cardHeading)
            .foregroundStyle(Color.pebbles.onSurfaceVariant)
            .padding(.horizontal, Spacing.lg)
            .padding(.top, Spacing.md)
            .padding(.bottom, Spacing.xs)
    }

    // MARK: Actions

    private func tapped(_ soul: SoulWithGlyph) {
        switch model.mode {
        case .browse:
            onOpen(soul)
        case .pick:
            TapHaptics.play(.selection)
            model.toggle(soul.id)
        }
    }

    private func add(_ name: String) async {
        await adding(name) { create in
            if let created = await create() { linking?.created(created.id, name: created.name) }
        }
    }

    private func adding(_ name: String, _ step: (_ create: () async -> (id: UUID, name: String)?) async -> Void) async {
        await model.adding({
            var isCreated = false
            await step {
                let created = await create(name)
                isCreated = created != nil
                return created
            }
            return isCreated
        }, refresh: { await refs.refreshSouls() })
    }

    /// The person, chosen already; nil when they could not be created, and the bar says so.
    private func create(_ name: String) async -> (id: UUID, name: String)? {
        guard let userId = supabase.session?.user.id else {
            logger.error("inline soul create without a session")
            return nil
        }
        addError = nil
        do {
            let created = try await SoulInlineCreate.create(name: name, userId: userId, client: supabase.client)
            achievements.fireCheck()
            model.didCreate(created)
            onCreated(created)
            return (created.id, created.name)
        } catch {
            logger.error("inline soul create failed: \(error.localizedDescription, privacy: .private)")
            let message = String(localized: "Couldn't save the soul. Please try again.")
            addError = message
            SpokenFailure.say(message)
            return nil
        }
    }
}

extension SoulChooser where Header == EmptyView {
    init(model: SoulChooserModel, title: LocalizedStringResource?,
         onOpen: @escaping (SoulWithGlyph) -> Void = { _ in },
         onConfirm: @escaping () -> Void = {},
         isConfirming: Bool = false,
         confirmError: String? = nil,
         linking: SoulLinking? = nil,
         onCreated: @escaping (SoulWithGlyph) -> Void = { _ in },
         onDeleteRequest: ((SoulWithGlyph) -> Void)? = nil,
         scrolls: Bool = true) {
        self.init(model: model, title: title, onOpen: onOpen, onConfirm: onConfirm,
                  isConfirming: isConfirming, confirmError: confirmError, linking: linking, onCreated: onCreated,
                  onDeleteRequest: onDeleteRequest, scrolls: scrolls) {
            EmptyView()
        }
    }
}
