import Foundation

/// What pulling Edit moment down, or its Cancel, does: a change is asked about
/// first, and a save is waited for. `EditPebbleModel.leave`, for this sheet.
struct EditMomentLeaving: Equatable {
    enum Way: Equatable { case stay, ask, leave }

    var isSaving = false
    /// A save was not answered: the moment may hold the edit.
    var isUnsure = false
    var hasChanges = false
    /// Left for good: the sheet is on its way out, and its new photo and voice with it.
    var isLeaving = false

    /// Nothing on the sheet can be changed, saved or left again.
    var isLocked: Bool { isSaving || isLeaving }
    /// The sheet does not follow a pull down.
    var holdsSheet: Bool { way != .leave }
    var way: Way {
        if isLocked { return .stay }
        return hasChanges || isUnsure ? .ask : .leave
    }
    /// Leaving surely saves nothing.
    var savesNothing: Bool { !isUnsure }
}

extension EditMomentDraft {
    /// Something would be lost with this draft: spaces around a text are not kept anyway.
    func differs(from detail: MomentDetail) -> Bool {
        let saved = EditMomentDraft(from: detail)
        func isSame(_ one: String, _ other: String) -> Bool {
            one.trimmingCharacters(in: .whitespacesAndNewlines) == other.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        return happenedAt != saved.happenedAt || !isSame(name, saved.name) || !isSame(description, saved.description)
    }
}

extension MomentDetail {
    /// The form holds another photo than the moment's, or none any more.
    func hasAnotherPhoto(_ photo: FormSnap?) -> Bool {
        switch photo {
        case nil: !snaps.isEmpty
        case .existing(let id, _): id != snaps.first?.id
        case .pending: true
        }
    }

    func hasAnotherVoice(_ voice: FormVoice?) -> Bool {
        switch voice {
        case nil: self.voice != nil
        case .existing(let note): note.id != self.voice?.id
        case .pending: true
        }
    }
}
