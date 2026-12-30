#if DEBUG
import SwiftUI
import UIKit

/// The cloth's bench (#1934), Settings → Developer: the approved pieces drawn by this phone on the
/// approved boards' paper, and the measures. The gallery is made of `ClothView`, as the app's screens will
/// be; the measures open engines of their own. `--cloth <token>` measures at launch, `--night` starts it in
/// the dark. Verbatim text throughout.
///
/// Figures taken after the gallery are warm (shaders, font, memory): the limits are read from those of
/// a launch with `--cloth`.
struct ClothBenchView: View {
    @State private var measuring: Bool
    @State private var night: Bool
    @State private var settles = true
    @State private var line = ""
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
            if !measuring {
                Toggle(isOn: $settles) { Text(verbatim: "Bands settle on a person") }
                    .font(.footnote)
                    .padding(.horizontal)
            }
            if measuring {
                Text(verbatim: line).font(.footnote).padding(.horizontal)
                Spacer()
            } else {
                ClothBenchGallery(package: $package, settles: settles, found: line)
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
        defer { ClothPictures.shared.setPaused(false) }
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

    /// Paused, the pictures close their engine once the one under way is drawn.
    private func closeGallery() async {
        let pictures = ClothPictures.shared
        pictures.setPaused(true)
        while !pictures.isIdle, !Task.isCancelled { try? await Task.sleep(for: .milliseconds(20)) }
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
    @Binding var package: ClothBenchPackage?
    let settles: Bool
    /// What the last measures found, a line for each piece. It scrolls away.
    let found: String

    @State private var pictures: [ClothBenchPicture] = []
    @State private var failure: String?

    var body: some View {
        ScrollView {
            LazyVStack(spacing: 28) {
                if !found.isEmpty { Text(verbatim: found).font(.footnote).monospacedDigit().padding(.horizontal) }
                if let failure { Text(verbatim: failure).font(.footnote).padding() }
                ForEach(pictures) { picture in
                    // A tongue's cloth runs up past its place, by its pad.
                    VStack(spacing: ClothFlatRules.cottonPad + 4) {
                        Text(verbatim: picture.title).font(.caption)
                        ClothBenchPictureView(picture: picture, settles: settles)
                    }
                }
            }
            .padding(.vertical)
            .frame(maxWidth: .infinity)
        }
        .task { open() }
    }

    private func open() {
        do {
            let package = try ClothBenchPackage()
            self.package = package
            pictures = try ClothBenchPicture.all(ClothBenchInputs.load(from: ClothBench.inputsURL), package)
        } catch {
            failure = ClothBench.describe(error)
        }
    }
}

/// One piece at its true size, its patches laid on it. A band wider than the screen scrolls.
private struct ClothBenchPictureView: View {
    let picture: ClothBenchPicture
    let settles: Bool

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale
    @State private var hasFailed = false

    var body: some View {
        let jobs = jobs
        VStack(spacing: ClothFlatRules.cottonPad + 4) {
            ViewThatFits(in: .horizontal) {
                cloth
                ClothBandScroll(people: picture.people, settles: settles) { cloth }
                    .scrollClipDisabled()
            }
            .environment(\.layoutDirection, .leftToRight)
            if hasFailed { Text(verbatim: "Could not be drawn: see the log").font(.footnote) }
        }
        .task(id: jobs) { await check(jobs) }
    }

    /// What the cloth views ask for.
    private var jobs: [ClothJob] {
        let pieces = [(picture.piece, picture.names)] + picture.laid.map { (ClothPiece.patch($0.patch), []) }
        return pieces.map { piece, names in
            ClothJob(piece: piece, names: names, density: Double(min(displayScale, 3)), night: colorScheme == .dark)
        }
    }

    /// The flat cloth says nothing of a failure. The same asks are made here: each is drawn once for all.
    private func check(_ jobs: [ClothJob]) async {
        hasFailed = false
        for job in jobs {
            let drawn = await ClothPictures.shared.picture(job)
            guard !Task.isCancelled else { return }
            if drawn == nil, ClothPictures.shared.isOpen { hasFailed = true }
        }
    }

    private var cloth: some View {
        ClothView(piece: picture.piece, names: picture.names)
            .overlay {
                ForEach(Array(picture.laid.enumerated()), id: \.offset) { _, laid in
                    ClothView(piece: .patch(laid.patch)).position(laid.place)
                }
            }
    }
}
#endif
