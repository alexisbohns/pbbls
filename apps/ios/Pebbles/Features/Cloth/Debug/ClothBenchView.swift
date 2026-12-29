#if DEBUG
import SwiftUI
import UIKit

/// The cloth's bench (#1934), Settings → Developer: the approved pieces drawn by this phone on the
/// approved boards' paper, and the measures. A small app outside the repo compiles it with the engine
/// alone, so it uses no design token. `--cloth <token>` measures at launch, `--night` starts it in the
/// dark. Verbatim text throughout.
///
/// Figures taken after the gallery are warm (shaders, font, memory): the limits are read from those of
/// a launch with `--cloth`.
struct ClothBenchView: View {
    @State private var measuring: Bool
    @State private var night: Bool
    @State private var line = ""
    /// The gallery's engine, held here so that a measure can close it and wait.
    @State private var engine: ClothEngine?
    @State private var package: ClothBenchPackage?
    private let token: String

    @Environment(\.displayScale) private var scale
    private var density: Double { Double(min(scale, 3)) }

    init() {
        let arguments = ProcessInfo.processInfo.arguments
        let asked = arguments.firstIndex(of: "--cloth")
        token = asked.flatMap { arguments.indices.contains($0 + 1) ? arguments[$0 + 1] : nil } ?? ""
        _measuring = State(initialValue: asked != nil)
        _night = State(initialValue: arguments.contains("--night"))
    }

    var body: some View {
        VStack(spacing: 12) {
            HStack {
                Button { measuring = true } label: { Text(verbatim: "Measure") }
                    .buttonStyle(.bordered)
                Spacer()
                Text(verbatim: "Density \(density.formatted())").font(.footnote)
                Spacer()
                Toggle(isOn: $night) { Text(verbatim: "Dark") }.fixedSize()
            }
            .disabled(measuring)
            .padding(.horizontal)
            if !line.isEmpty { Text(verbatim: line).font(.footnote).padding(.horizontal) }
            if measuring {
                Spacer()
            } else {
                ClothBenchGallery(engine: $engine, package: $package, density: density, night: night)
            }
        }
        .padding(.top)
        .background { if let paper { Color(cgColor: paper).ignoresSafeArea() } }
        .preferredColorScheme(night ? .dark : .light)
        .task(id: measuring) { if measuring { await measure() } }
    }

    private var paper: CGColor? { night ? package?.paper.night : package?.paper.day }

    private func measure() async {
        // A screen that locks would stop the graphics work.
        UIApplication.shared.isIdleTimerDisabled = true
        defer { UIApplication.shared.isIdleTimerDisabled = false }
        await closeGallery()
        let (lines, progress) = AsyncStream<String>.makeStream()
        let bench = ClothBench(
            token: token, device: Self.machine, system: UIDevice.current.systemVersion, density: density, night: night,
            fromGallery: package != nil
        ) { progress.yield($0) }
        // Off the main actor: the measures must not wait for the screen.
        let run = Task.detached {
            let summary = await bench.run()
            progress.finish()
            return summary
        }
        for await next in lines { line = next }
        line = await run.value
        measuring = false
    }

    /// Returns once the gallery's paints are over: those still waiting were
    /// cancelled with their views, and the call below is queued behind the close.
    private func closeGallery() async {
        guard let engine else { return }
        self.engine = nil
        engine.close()
        _ = try? await engine.watchCore()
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

/// The approved pieces, drawn as they scroll into sight.
private struct ClothBenchGallery: View {
    @Binding var engine: ClothEngine?
    @Binding var package: ClothBenchPackage?
    let density: Double
    let night: Bool

    @State private var pictures: [ClothBenchPicture] = []
    @State private var failure: String?

    var body: some View {
        ScrollView {
            LazyVStack(spacing: 28) {
                if let failure { Text(verbatim: failure).font(.footnote).padding() }
                if let engine {
                    ForEach(pictures) { picture in
                        VStack(spacing: 4) {
                            Text(verbatim: picture.title).font(.caption)
                            // Drawn again in the other light.
                            ClothBenchPictureView(engine: engine, picture: picture, density: density, night: night)
                                .id(night)
                        }
                    }
                }
            }
            .padding(.vertical)
            .frame(maxWidth: .infinity)
        }
        .task { await open() }
    }

    private func open() async {
        guard engine == nil else { return }
        do {
            let inputs = try ClothBenchInputs.load(from: ClothBench.inputsURL)
            let package = try ClothBenchPackage()
            pictures = try ClothBenchPicture.all(inputs, package)
            self.package = package
            let opened = try await ClothEngine.open()
            // A measure was asked for while it opened: it must not stay.
            if Task.isCancelled { opened.close() } else { engine = opened }
        } catch {
            failure = ClothBench.describe(error)
        }
    }
}

/// One piece at its true size. A band wider than the screen scrolls.
private struct ClothBenchPictureView: View {
    let engine: ClothEngine
    let picture: ClothBenchPicture
    let density: Double
    let night: Bool

    @State private var drawn: CGImage?
    @State private var failure: String?

    var body: some View {
        ZStack {
            if let drawn {
                ViewThatFits(in: .horizontal) {
                    image(drawn)
                    ScrollView(.horizontal, showsIndicators: false) { image(drawn) }
                }
            } else {
                Text(verbatim: failure ?? "…").font(.caption2).frame(height: 160)
            }
        }
        .task {
            do {
                drawn = try await picture.draw(engine, density: density, night: night)
            } catch is CancellationError {
                // Scrolled away before its turn.
            } catch {
                failure = ClothBench.describe(error)
            }
        }
    }

    private func image(_ picture: CGImage) -> some View { Image(decorative: picture, scale: density) }
}
#endif
