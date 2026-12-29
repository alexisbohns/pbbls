import SwiftUI
import Testing
import UIKit
@testable import Pebbles

/// A stone's picture is made off the main thread, and nothing arrives on its own
/// while a reference renders. So the stones a view shows are drawn first.
extension ReferenceImage {
    /// The stones `body` looked for and did not find.
    @MainActor
    static func missingStones(_ body: () -> Void) -> Set<StoneJob> {
        let pictures = StonePictures.shared
        let former = pictures.missed
        pictures.missed = []
        body()
        let found = pictures.missed ?? []
        pictures.missed = former
        return found
    }

    /// Draws the stones `view` shows under `config`, for `renderAndSave`.
    @MainActor
    static func drawStones<V: View>(
        _ view: V, config: ReferenceConfig, sourceLocation: SourceLocation = #_sourceLocation
    ) async {
        let locale = ReferenceLocale.current
        guard isRecording, config.runs(in: locale) else { return }
        await settle(missingStones { _ = render(view, config: config, locale: locale) },
                     sourceLocation: sourceLocation)
    }

    /// `renderAndSave` for a view that shows stones.
    @MainActor
    static func renderStonesAndSave<V: View>(
        _ view: V, named name: String, config: ReferenceConfig, filePath: String = #filePath,
        sourceLocation: SourceLocation = #_sourceLocation
    ) async {
        await drawStones(view, config: config, sourceLocation: sourceLocation)
        renderAndSave(view, named: name, config: config, filePath: filePath, sourceLocation: sourceLocation)
    }

    /// The same for `renderHostedAndSave`: what a window shows, a `List`'s rows included.
    @MainActor
    static func drawHostedStones<V: View>(
        _ view: V, config: ReferenceConfig, height: CGFloat = hostedHeight,
        sourceLocation: SourceLocation = #_sourceLocation
    ) async {
        guard isRecording, config.runs(in: ReferenceLocale.current),
              let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first
        else { return }
        let pictures = StonePictures.shared
        pictures.missed = []
        var window: UIWindow? = UIWindow(windowScene: scene)
        window?.frame = CGRect(x: 0, y: 0, width: ReferenceConfig.phoneWidth, height: height)
        window?.rootViewController = UIHostingController(rootView: view
            .environment(\.colorScheme, config.scheme.colorScheme)
            .environment(\.dynamicTypeSize, config.dynamicType))
        window?.isHidden = false
        await pause(sourceLocation)
        let missing = pictures.missed ?? []
        pictures.missed = nil
        // The window's rows let go of their stones: one still asked for would not be kept.
        window?.isHidden = true
        window?.rootViewController = nil
        window = nil
        await pause(sourceLocation)
        await settle(missing, sourceLocation: sourceLocation)
    }

    private static func pause(_ sourceLocation: SourceLocation) async {
        do {
            try await Task.sleep(for: .seconds(1))
        } catch {
            Issue.record("interrupted: \(error)", sourceLocation: sourceLocation)
        }
    }

    @MainActor
    private static func settle(_ jobs: Set<StoneJob>, sourceLocation: SourceLocation) async {
        for job in jobs {
            // Twice: the launch's signed-out purge can land on the first stone drawn, which is then not kept.
            var kept = await keep(job)
            if !kept { kept = await keep(job) }
            if !kept {
                Issue.record("a stone could not be drawn: \(job.inputs.pebbleId) at \(job.inputs.displayed)",
                             sourceLocation: sourceLocation)
            }
        }
    }

    @MainActor
    private static func keep(_ job: StoneJob) async -> Bool {
        // The test host is signed out, where stones are shown and never kept.
        StonePictures.shared.sessionStarted()
        guard await StonePictures.shared.settled(job, within: .seconds(120)),
              case .ready = StonePictures.shared.look(job) else { return false }
        return true
    }
}
