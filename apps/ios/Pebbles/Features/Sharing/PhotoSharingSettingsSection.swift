import SwiftUI
import os

/// Settings' usual answer to "share the photo too" (#1849 A8), saved as it is
/// switched. It preselects new choices only and never touches a moment already
/// shared. Never asked reads as off.
struct PhotoSharingSettingsSection: View {
    @Environment(SupabaseService.self) private var supabase

    @State private var answer: Bool?
    @State private var isBusy = true
    @State private var failed = false

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "settings-sharing")

    var body: some View {
        Section {
            Toggle(isOn: Binding(get: { answer ?? false }, set: { new in Task { await save(new) } })) {
                Text("Share photos with the moment")
            }
            .tint(Color.pebbles.primary)
            .disabled(isBusy)
            .pebblesListRow(position: .only)
            .task { await load() }
        } header: {
            Text("Sharing").pebblesSectionHeader()
        } footer: {
            if failed {
                Text("Couldn't save your changes. Please try again.").foregroundStyle(Color.pebbles.error)
            } else {
                Text("For the next moments you share. Moments already shared don't change.")
            }
        }
    }

    /// An unreadable answer keeps the switch off limits, rather than showing a wrong one.
    private func load() async {
        guard isBusy else { return }
        do {
            answer = try await MomentsService(client: supabase.client).usualPhotoAnswer()
            isBusy = false
        } catch {
            logger.error("usual photo answer read failed: \(error.localizedDescription, privacy: .private)")
        }
    }

    private func save(_ new: Bool) async {
        guard let userId = supabase.session?.user.id else { return }
        let previous = answer
        answer = new
        failed = false
        isBusy = true
        defer { isBusy = false }
        do {
            try await MomentsService(client: supabase.client).setUsualPhotoAnswer(new, userId: userId)
        } catch {
            logger.error("usual photo answer write failed: \(error.localizedDescription, privacy: .private)")
            answer = previous
            failed = true
        }
    }
}
