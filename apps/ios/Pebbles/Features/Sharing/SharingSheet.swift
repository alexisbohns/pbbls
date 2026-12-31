import SwiftUI

/// Who sees each part of a moment (#1851). From the opened page it starts on
/// the four parts; from the end of the Complete flow, straight on the choices.
/// One Save, on either.
struct SharingSheet: View {
    enum Opening { case parts, choices }
    enum Route: Hashable { case choices, people }

    let model: SharingModel
    let opening: Opening
    /// The sharing saved, and how it reads on a row.
    let onSaved: (MomentSharing, String) -> Void
    /// The moment was deleted meanwhile, and the sheet closes. Nil: the sheet says it.
    var onGone: (() -> Void)?
    /// A save was not answered: who sees the moment is not known. The sheet stays up.
    var onUnsure: (MomentSharing) -> Void = { _ in }

    @Environment(\.dismiss) private var dismiss
    @State private var path: [Route] = []

    var body: some View {
        NavigationStack(path: $path) {
            root
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        PebbleToolbarButton("Cancel") { dismiss() }.disabled(model.isSaving)
                    }
                }
                .navigationDestination(for: Route.self) { route in
                    switch route {
                    case .choices: choices
                    case .people: SharingPeopleList(model: model)
                    }
                }
        }
        .interactiveDismissDisabled(model.isSaving)
        .task { await model.load() }
    }

    @ViewBuilder
    private var root: some View {
        switch opening {
        case .parts:
            SharingPartsList(model: model, onChoose: { path.append(.choices) })
                .pebblesToolbarTitle("Who can see it")
                .toolbar { saveItem }
                .pebblesScreen()
        case .choices: choices
        }
    }

    private var choices: some View {
        SharingChoicesList(model: model, onPeople: { path.append(.people) })
            .pebblesToolbarTitle("Who can see it")
            .toolbar { saveItem }
            .pebblesScreen()
    }

    private var saveItem: some ToolbarContent {
        ToolbarItem(placement: .confirmationAction) {
            if model.isSaving {
                ProgressView()
            } else {
                PebbleToolbarButton("Save") { Task { await save() } }.disabled(!model.canSave)
            }
        }
    }

    private func save() async {
        guard let saved = await model.save() else {
            if let asked = model.unanswered { onUnsure(asked) }
            if model.isGone, let onGone {
                onGone()
                dismiss()
            }
            return
        }
        TapHaptics.play(.selection)
        onSaved(saved, saved.summary(connections: model.connections))
        dismiss()
    }
}

/// The four parts of a moment and who sees each. The last two never leave the
/// owner in this version: they are there to answer "what will Léa not see?".
struct SharingPartsList: View {
    let model: SharingModel
    let onChoose: () -> Void

    var body: some View {
        List {
            Section {
                Button(action: onChoose) {
                    part("Moment", note: "Name, date and description") {
                        Text(verbatim: model.summary)
                        Image(systemName: "chevron.right").font(.footnote.weight(.semibold))
                    }
                }
                .buttonStyle(.plain)
                .pebblesListRow(position: .only)
            }
            if model.hasPhoto {
                if model.asksPhoto {
                    PhotoAnswerSection(answer: model.photo)
                } else {
                    Section { locked("Photo").pebblesListRow(position: .only) }
                }
            }
            Section {
                locked("Emotions").pebblesListRow(position: .top)
                locked("Voice and cards").pebblesListRow(position: .bottom)
            }
            SharingNotices(model: model)
        }
        .pebblesList()
        .disabled(model.isSaving)
    }

    private func locked(_ title: LocalizedStringResource) -> some View {
        part(title) {
            Text("Only you")
            Image(systemName: "lock.fill").font(.footnote).accessibilityHidden(true)
        }
        .accessibilityElement(children: .combine)
    }

    private func part(_ title: LocalizedStringResource, note: LocalizedStringResource? = nil,
                      @ViewBuilder trailing: () -> some View) -> some View {
        HStack(spacing: Spacing.sm) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).foregroundStyle(Color.pebbles.onSurface)
                if let note {
                    Text(note).pebblesFont(.subhead).foregroundStyle(Color.pebbles.onSurfaceVariant)
                }
            }
            Spacer(minLength: Spacing.sm)
            HStack(spacing: Spacing.sm) { trailing() }
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .multilineTextAlignment(.trailing)
        }
        .frame(minHeight: 32)
        .contentShape(Rectangle())
    }
}

/// The four choices, the photo question when it applies, and what stays private.
struct SharingChoicesList: View {
    let model: SharingModel
    let onPeople: () -> Void

    var body: some View {
        List {
            Section {
                ForEach(Array(MomentAudience.allCases.enumerated()), id: \.element) { index, level in
                    SharingChoiceRow(title: level.label, glyph: level.glyph,
                                     detail: detail(of: level),
                                     isSelected: model.level == level, opens: level == .people) {
                        model.choose(level)
                        if level == .people { onPeople() }
                    }
                    .pebblesListRow(position: pebblesRowPosition(index: index, count: MomentAudience.allCases.count))
                }
            }
            if model.asksPhoto { PhotoAnswerSection(answer: model.photo) }
            SharingNotices(model: model)
        }
        .pebblesList()
        .disabled(model.isSaving)
    }

    private func detail(of level: MomentAudience) -> String? {
        switch level {
        case .people: model.selectedNames
        case .public: String(localized: "Anyone with the link")
        case .secret, .connections: nil
        }
    }
}

/// The lines under either list: what is missing, what nobody would see, what
/// always stays private, and a failed save.
private struct SharingNotices: View {
    let model: SharingModel

    var body: some View {
        Section {
            if let error = model.saveError { line(Text(verbatim: error), color: Color.pebbles.error) }
            if model.needsPeople { line(Text("Pick at least one person.")) }
            if model.showsNothing {
                line(model.hasPhoto
                     ? Text("Nothing would show: this moment has no name or description, and its photo stays private.")
                     : Text("Nothing would show: this moment has no name or description."))
            }
            line(Text("Your emotions, voice notes and cards stay private."))
        }
    }

    private func line(_ text: Text, color: Color = Color.pebbles.onSurfaceVariant) -> some View {
        text
            .pebblesFont(.subhead)
            .foregroundStyle(color)
            .listRowBackground(Color.clear)
            .listRowSeparator(.hidden)
    }
}

/// The caller's connections, any number of them picked.
struct SharingPeopleList: View {
    let model: SharingModel

    var body: some View {
        content
            .pebblesToolbarTitle("Some people")
            .pebblesScreen()
    }

    @ViewBuilder
    private var content: some View {
        switch model.peoplePhase {
        case .loading:
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        case .failed:
            ContentUnavailableView {
                Label("Couldn't load connections", systemImage: "person.2.slash")
            } actions: {
                Button("Try again") { Task { await model.loadPeople() } }
            }
        case .loaded where model.connections.isEmpty:
            ContentUnavailableView {
                Label { Text("No connections yet") } icon: { PbblsGlyphView(.people, .hero) }
            } description: {
                Text("Share your invite link and whoever accepts shows up here.")
            }
        case .loaded:
            List {
                ForEach(Array(model.connections.enumerated()), id: \.element.id) { index, connection in
                    row(connection)
                        .pebblesListRow(position: pebblesRowPosition(index: index, count: model.connections.count))
                }
            }
            .pebblesList()
        }
    }

    private func row(_ connection: Connection) -> some View {
        let isSelected = model.selectedIds.contains(connection.id)
        return Button {
            TapHaptics.play(.selection)
            model.toggle(connection.id)
        } label: {
            HStack(spacing: Spacing.sm) {
                PeerGlyphView(glyph: connection.peer.glyph, side: 32)
                Text(verbatim: connection.displayName).foregroundStyle(Color.pebbles.onSurface)
                Spacer(minLength: 0)
                if isSelected {
                    PbblsGlyphView(.checkCircle, style: AnyShapeStyle(Color.pebbles.primary))
                } else {
                    Image(systemName: "circle")
                        .font(.title3)
                        .foregroundStyle(Color.pebbles.outline)
                        .frame(width: 24)
                        .accessibilityHidden(true)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}
