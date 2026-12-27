#if DEBUG
import Foundation
import os
import UIKit

/// Paints in a loop while the app leaves the screen and comes back, and counts
/// what iOS answers, in `Documents/background.json`.
@MainActor
enum StoneBenchBackground {
    private struct Record: Codable {
        /// The token of the launch, so that an earlier file is not taken for this one.
        var run = ""
        var painted: [String: Int] = [:]
        /// By the app's state, then the error.
        var errors: [String: Int] = [:]
    }

    private static let logger = Logger(subsystem: "app.pbbls.stones.bench", category: "background")

    /// Runs until the task is cancelled, ten minutes at most.
    static func run(token: String, progress: (String) -> Void) async {
        let url = StoneBench.documents.appendingPathComponent("background.json")
        let application = UIApplication.shared
        var record = Record(run: token)
        var task = UIBackgroundTaskIdentifier.invalid
        defer { if task != .invalid { application.endBackgroundTask(task) } }
        do {
            let engine = try await StoneEngine.open()
            defer { engine.close() }
            let inputs = StoneBenchInputs()
            let clock = ContinuousClock()
            let end = clock.now + .seconds(600)
            var index = 0
            while !Task.isCancelled, clock.now < end {
                // Without this the app is suspended at once, and there is no answer to read.
                if task == .invalid, application.applicationState != .active {
                    task = application.beginBackgroundTask {
                        application.endBackgroundTask(task)
                        task = .invalid
                    }
                }
                let state = application.applicationState == .active ? "active" : "not active"
                do {
                    let stone = inputs.fresh(index, displayed: 56)
                    _ = try await engine.paint(StoneJob(inputs: stone, density: 3, night: false))
                    record.painted[state, default: 0] += 1
                } catch {
                    record.errors["\(state): \(StoneBench.describe(error))", default: 0] += 1
                    logger.error("\(state, privacy: .public): \(StoneBench.describe(error), privacy: .public)")
                    try await Task.sleep(for: .milliseconds(200))
                }
                index += 1
                if index % 10 == 0 || !record.errors.isEmpty {
                    try JSONEncoder().encode(record).write(to: url, options: .atomic)
                    progress("painted \(record.painted), errors \(record.errors)")
                }
            }
        } catch is CancellationError {
            progress("stopped")
        } catch {
            logger.error("background loop: \(StoneBench.describe(error), privacy: .public)")
            progress(StoneBench.describe(error))
        }
    }
}
#endif
