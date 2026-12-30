#if DEBUG
import SwiftUI
import UIKit

/// The stone bench (#1900), Settings → Developer: the nine materials at the
/// sizes screens use, light and dark, and the measures of the phone gate. A
/// small app outside the repo compiles it with the engine alone, so it uses no
/// design token. `--run` starts the measures, `--background` the loop that
/// records what iOS answers off the screen. `--scroll <token>` scrolls the list
/// of 800 stones by itself and records its frames. `--births <token>` plays the 23
/// births, and draws the images the web's are compared with. `--qos utility|userInitiated`
/// sets the priority the measures run at, the engine's default without it.
/// Verbatim text throughout.
///
/// Figures taken after the gallery are warm (pipelines, fields, memory): the
/// gate reads those of a launch with `--run`.
struct StoneBenchView: View {
    private enum Mode { case gallery, measuring, background, list, scrolling, births }

    @State private var mode: Mode
    @State private var line = ""
    /// The gallery's engine, held here so that a measure can close it and wait.
    @State private var gallery: StoneEngine?
    private let token: String
    private let qos: String

    init() {
        let arguments = ProcessInfo.processInfo.arguments
        let run = arguments.firstIndex(of: "--run")
        let background = arguments.firstIndex(of: "--background")
        let priority = arguments.firstIndex(of: "--qos")
        let scroll = arguments.firstIndex(of: "--scroll")
        let births = arguments.firstIndex(of: "--births")
        let follows = { (at: Int) in arguments.indices.contains(at + 1) ? arguments[at + 1] : nil }
        token = (run ?? background ?? scroll ?? births).flatMap(follows) ?? ""
        qos = priority.flatMap(follows) ?? "userInitiated"
        let asked: Mode = run != nil ? .measuring : background != nil ? .background : .gallery
        _mode = State(initialValue: scroll != nil ? .scrolling : births != nil ? .births : asked)
    }

    var body: some View {
        VStack(spacing: 12) {
            HStack {
                Button { start(.measuring) } label: { Text(verbatim: "Measure") }
                Button { start(.background) } label: { Text(verbatim: "Background loop") }
                Button { start(.list) } label: { Text(verbatim: "List") }
                Button { start(.gallery) } label: { Text(verbatim: "Stop") }
                    .disabled(mode == .gallery)
                Button { start(.births) } label: { Text(verbatim: "Births") }
            }
            .buttonStyle(.bordered)
            .disabled(mode == .measuring || mode == .scrolling || mode == .births)
            Text(verbatim: line).font(.footnote).lineLimit(4)
            if mode == .gallery {
                Text(verbatim: "Figures taken after this gallery are warm: launch with --run for the gate.")
                    .font(.caption2)
                StoneBenchGallery(engine: $gallery)
            } else if mode == .list || mode == .scrolling {
                StoneBenchScroll(token: mode == .scrolling ? token : nil) { line = $0 }
            } else {
                Spacer()
            }
        }
        .padding(.top)
        .task(id: mode) { await work() }
    }

    private func start(_ next: Mode) { mode = next }

    private func work() async {
        guard mode != .gallery else { return }
        // The list runs itself, and holds the screen awake for itself: nothing here may let it sleep.
        if mode == .list || mode == .scrolling { return await closeGallery() }
        // A screen that locks would stop the graphics work.
        UIApplication.shared.isIdleTimerDisabled = true
        defer { UIApplication.shared.isIdleTimerDisabled = false }
        await closeGallery()
        if mode == .background {
            await StoneBenchBackground.run(token: token) { line = $0 }
            return
        }
        if mode == .births {
            let scale = Double(min(UITraitCollection.current.displayScale, 3))
            await StoneBenchBirths(token: token, device: Self.machine, density: scale) { line = $0 }.run()
            mode = .gallery
            return
        }
        let (lines, progress) = AsyncStream<String>.makeStream()
        let bench = StoneBench(
            token: token, device: Self.machine, system: UIDevice.current.systemVersion,
            scale: Double(UITraitCollection.current.displayScale), qos: qos
        ) { progress.yield($0) }
        // Off the main actor: the measures must not wait for the screen.
        let run = Task.detached {
            await bench.run()
            progress.finish()
        }
        for await next in lines { line = next }
        await run.value
        mode = .gallery
    }

    /// Returns once the gallery's paints are over: those still waiting were
    /// cancelled with their views, and the call below is queued behind the close.
    private func closeGallery() async {
        guard let engine = gallery else { return }
        gallery = nil
        engine.close()
        _ = try? await engine.material(StoneBenchInputs().nine(displayed: 56)[0])
    }

    /// The model's identifier, such as `iPhone15,4`.
    private static var machine: String {
        var name = utsname()
        uname(&name)
        return withUnsafeBytes(of: &name.machine) { bytes in
            String(bytes: bytes.prefix { $0 != 0 }, encoding: .utf8) ?? "?"
        }
    }
}

/// The nine materials, painted as they scroll into sight.
private struct StoneBenchGallery: View {
    @Binding var engine: StoneEngine?
    @State private var failure = ""

    /// With the domains' signs when the golden files are there, a drawn tree without.
    private let inputs: StoneBenchInputs = {
        let golden = StoneBench.documents.appendingPathComponent("golden")
        return (try? StoneBenchInputs.load(from: golden)) ?? StoneBenchInputs()
    }()

    var body: some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                Text(verbatim: failure).font(.footnote)
                if let engine {
                    ForEach(0..<9, id: \.self) { index in
                        ForEach([false, true], id: \.self) { night in
                            panel(engine, index, night: night)
                        }
                    }
                }
            }
        }
        .task {
            guard engine == nil else { return }
            do {
                let opened = try await StoneEngine.open()
                // A measure was asked for while it opened: it must not stay.
                if Task.isCancelled { opened.close() } else { engine = opened }
            } catch {
                failure = StoneBench.describe(error)
            }
        }
    }

    private func panel(_ engine: StoneEngine, _ index: Int, night: Bool) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                ForEach([34, 44, 56, 96], id: \.self) { size in
                    StoneBenchPicture(engine: engine, stone: inputs.nine(displayed: size)[index], night: night)
                }
            }
            StoneBenchPicture(engine: engine, stone: inputs.nine(displayed: 240)[index], night: night)
        }
        .frame(maxWidth: .infinity)
        .background(Color(uiColor: .systemBackground))
        .environment(\.colorScheme, night ? .dark : .light)
    }
}

private struct StoneBenchPicture: View {
    let engine: StoneEngine
    let stone: StoneInputs
    let night: Bool

    @Environment(\.displayScale) private var scale
    @State private var picture: CGImage?
    @State private var failure: String?

    var body: some View {
        let side = CGFloat(stone.displayed) * 1.5
        ZStack {
            if let picture {
                Image(decorative: picture, scale: 1).resizable()
            } else if let failure {
                Text(verbatim: failure).font(.caption2)
            }
        }
        .frame(width: side, height: side)
        .task {
            do {
                picture = try await engine.paint(
                    StoneJob(inputs: stone, density: Double(min(scale, 3)), night: night))
            } catch is CancellationError {
                // Scrolled away before its turn.
            } catch {
                failure = StoneBench.describe(error)
            }
        }
    }
}
#endif
