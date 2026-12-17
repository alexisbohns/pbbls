import Foundation

/// The words every model writes the same way (#1751).
enum ObjectWords {
    /// The title a model writes: the moment's name, trimmed; for an untitled
    /// moment its emotion's name; for a moment with neither, the catalog's
    /// "untitled", capitalised. `ObjectSpeech` reads the same title.
    static func title(_ snapshot: MomentObjectSnapshot, locale: Locale) -> String {
        if let name = trimmedName(snapshot) { return name }
        if let emotion = snapshot.emotion { return emotion.localizedName }
        let untitled = SpineCopy.untitled(locale: locale)
        return untitled.prefix(1).uppercased(with: locale) + untitled.dropFirst()
    }

    /// Whether the moment has a name of its own (not only whitespace).
    static func isTitled(_ snapshot: MomentObjectSnapshot) -> Bool {
        trimmedName(snapshot) != nil
    }

    static func trimmedName(_ snapshot: MomentObjectSnapshot) -> String? {
        guard let name = snapshot.name?.trimmingCharacters(in: .whitespacesAndNewlines), !name.isEmpty
        else { return nil }
        return name
    }
}

extension MomentObjectSnapshot {
    /// The stone's palette on an object: a moment with no pebble wears the
    /// blank ramp, an unknown emotion the brand's.
    func stone(_ context: MomentObjectContext) -> StonePalette {
        SpineColors.palette(context.palette, isBlank: !hasPebble)
    }
}
