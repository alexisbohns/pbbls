import SwiftUI

/// Edit pebble (R5, spec F24): the sentence written out, each answer opening it at its question, and
/// the collection, saved through `complete_pebble` only. The moment's fields edit in `EditMomentSheet`,
/// and who was there on the opened page (`WhoWasThereSheet`).
///
/// A save says what the edit earned (A4: karma after − before, capsule with `pebbleEnriched`), then runs
/// `check_achievements` once. No stone is born again. Orchestration only: the rules live in
/// `EditPebbleModel`.
struct EditPebbleSheet: View {
    @Bindable var model: EditPebbleModel
    /// Saved, or the page behind may show an old pebble: it reads the moment again.
    let onChanged: () -> Void
    /// The moment was deleted meanwhile. The sheet stays, and says so.
    let onGone: () -> Void

    @Environment(ReferenceDataService.self) private var refs
    @Environment(KarmaNotificationService.self) private var karma
    @Environment(AchievementsService.self) private var achievements
    @Environment(\.dismiss) private var dismiss

    @AccessibilityFocusState private var focus: SentenceQuestion?

    var body: some View {
        NavigationStack {
            PebbleFormView(draft: model.draft, collections: refs.collections, failure: model.failure, focus: $focus,
                           onOpen: model.open, onFile: model.file, onRetry: save)
                .disabled(model.isSaving)
                .navigationTitle("Edit pebble")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    // `pebblesToolbarTitle` on two lines: in French the buttons leave no room for one.
                    ToolbarItem(placement: .principal) {
                        Text("Edit pebble")
                            .pebblesFont(.meta)
                            .foregroundStyle(Color.pebbles.onSurfaceVariant)
                            .multilineTextAlignment(.center)
                            .lineLimit(2)
                            // Larger, "MODIFIER" would break between the larger buttons.
                            .dynamicTypeSize(...DynamicTypeSize.large)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    ToolbarItem(placement: .cancellationAction) {
                        PebbleToolbarButton("Cancel", action: leave)
                            .disabled(model.isSaving)
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        if model.isSaving {
                            ProgressView().accessibilityLabel(Text("Save"))
                        } else {
                            PebbleToolbarButton("Save", action: save)
                                .disabled(!model.canSave)
                        }
                    }
                }
                .pebblesScreen()
        }
        .holdsSheet(model.holdsSheet, onPull: leave)
        .alert("Discard changes?", isPresented: $model.asksToLeave) {
            Button("Keep editing", role: .cancel) {}
            Button("Discard", role: .destructive, action: discard)
        } message: {
            if model.leavingSavesNothing { Text("Your edits won't be saved.") }
        }
        .fullScreenCover(isPresented: isOpen, onDismiss: { focus = model.openedAt }, content: {
            EditPebbleSentence(model: model, onSave: save)
        })
        .onChange(of: model.failure) { _, failure in
            // Over the page, the sentence says it itself.
            if let failure, !model.isOpen { AccessibilityNotification.Announcement(failure.message).post() }
        }
        .onChange(of: model.gone) { _, gone in
            switch gone {
            case .moment: onGone()
            case .pebble: onChanged()
            case nil: break
            }
        }
    }

    private var isOpen: Binding<Bool> {
        Binding(get: { model.isOpen }, set: { if !$0 { model.closeSentence() } })
    }

    private func leave() {
        if model.leave() { dismiss() }
    }

    private func discard() {
        // A save nobody answered may have landed since.
        if model.isBehind { onChanged() }
        dismiss()
    }

    private func save() {
        Task {
            guard let outcome = await model.save() else { return }
            if case .written(let earned) = outcome {
                if let earned { karma.notifyEarned(amount: earned, reason: .pebbleEnriched) }
                // After the karma read (A4): an edit can change the emotion, newly qualifying an
                // emotion badge.
                achievements.fireCheck()
                onChanged()
            }
            dismiss()
        }
    }
}

/// The sentence over Edit pebble: a whole screen, opened at one question, ending on Save.
struct EditPebbleSentence: View {
    let model: EditPebbleModel
    let onSave: () -> Void

    var body: some View {
        SentenceView(
            state: model.sentence,
            withPeople: !model.people.isEmpty,
            name: model.name,
            untitled: "Edit pebble",
            people: model.people,
            opensAt: model.openedAt,
            end: SentenceEnd(label: "Save", isBusy: model.isSaving, failure: model.failure, press: onSave),
            actions: SentenceActions(
                answer: { answer in Task { await model.answer(answer) } },
                send: model.send,
                closeAll: model.closeAll,
                back: model.goBack,
                close: model.closeSentence))
            .background(Color.pebbles.surface)
            .pebblesScreen()
    }
}
