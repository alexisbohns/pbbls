import CoreGraphics
import Foundation
import ImageIO
import SwiftUI
import Testing
import UIKit
import UniformTypeIdentifiers

/// The iOS reference renders (#1159). Renders a named view with `ImageRenderer`
/// under fixed pins and writes it as a PNG to `apps/ios/build/references/<Suite>/`
/// when the process sees `PBBLS_RECORD_REFERENCES=1` (xcodebuild passes it in as
/// `TEST_RUNNER_PBBLS_RECORD_REFERENCES=1`).
///
/// A tool for looking at a screen without a device, not a gate: since 2026-12-17
/// nothing is compared and no render is committed (decision log, "The native
/// reference renders are an on-demand tool"). Without the variable the whole
/// `References` suite is skipped. `ios-renders.yml` renders on demand on CI;
/// a local run works the same way.
enum ReferenceImage {
    /// 2× keeps PNGs small; parity with Android is judged by eye.
    static let scale: CGFloat = 2

    /// sRGB, 8 bits per channel, RGBA order with premultiplied alpha last: the
    /// one layout every reader of these bytes expects.
    struct Pixels: Equatable {
        let bytes: [UInt8]
        let width: Int
        let height: Int
    }

    enum ReferenceError: Error {
        case cannotWrite(URL)
    }

    static var isRecording: Bool {
        ProcessInfo.processInfo.environment["PBBLS_RECORD_REFERENCES"] == "1"
    }

    // MARK: - Pixels

    /// Draws `image` into the `Pixels` layout; nil when no colour space or
    /// bitmap context could be made, never a zero-filled buffer.
    static func pixels(_ image: CGImage) -> Pixels? {
        guard let space = CGColorSpace(name: CGColorSpace.sRGB) else { return nil }
        var bytes = [UInt8](repeating: 0, count: image.width * image.height * 4)
        let drawn = bytes.withUnsafeMutableBytes { buffer -> Bool in
            guard let context = CGContext(
                data: buffer.baseAddress, width: image.width, height: image.height, bitsPerComponent: 8,
                bytesPerRow: image.width * 4, space: space, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            ) else { return false }
            context.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
            return true
        }
        return drawn ? Pixels(bytes: bytes, width: image.width, height: image.height) : nil
    }

    /// The `Pixels` bytes of `image`, or nil when it cannot be decoded.
    static func rgba(_ image: CGImage) -> [UInt8]? {
        pixels(image)?.bytes
    }

    static func image(fromRGBA bytes: [UInt8], width: Int, height: Int) -> CGImage? {
        guard bytes.count == width * height * 4,
              let space = CGColorSpace(name: CGColorSpace.sRGB),
              let provider = CGDataProvider(data: Data(bytes) as CFData) else { return nil }
        return CGImage(
            width: width, height: height, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: width * 4,
            space: space, bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
            provider: provider, decode: nil, shouldInterpolate: false, intent: .defaultIntent
        )
    }

    /// Re-draws any image into the `Pixels` layout, so every render is written
    /// in the same bytes.
    static func normalized(_ image: CGImage) -> CGImage? {
        pixels(image).flatMap { Self.image(fromRGBA: $0.bytes, width: $0.width, height: $0.height) }
    }

    // MARK: - Files

    /// `filePath` is the suite file's `#filePath`; the simulator shares the host
    /// filesystem, so the render lands in the checkout's git-ignored `build/`.
    static func outputURL(file: String, filePath: String) -> URL {
        let suiteFile = URL(fileURLWithPath: filePath)
        let suite = suiteFile.deletingPathExtension().lastPathComponent
        let iosRoot = suiteFile.deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        return iosRoot.appendingPathComponent("build/references/\(suite)/\(file)")
    }

    static func readPNG(at url: URL) -> CGImage? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        return CGImageSourceCreateImageAtIndex(source, 0, nil)
    }

    static func writePNG(_ image: CGImage, to url: URL) throws {
        try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        guard let destination = CGImageDestinationCreateWithURL(url as CFURL, UTType.png.identifier as CFString, 1, nil)
        else { throw ReferenceError.cannotWrite(url) }
        CGImageDestinationAddImage(destination, image, nil)
        guard CGImageDestinationFinalize(destination) else { throw ReferenceError.cannotWrite(url) }
    }

    // MARK: - Render

    /// Renders under every pin of `config` and `locale`, then normalises the bytes.
    @MainActor
    static func render<V: View>(_ view: V, config: ReferenceConfig, locale: ReferenceLocale) -> CGImage? {
        let content = view
            .frame(width: config.width)
            .environment(\.colorScheme, config.scheme.colorScheme)
            .environment(\.locale, Locale(identifier: locale.rawValue))
            .environment(\.timeZone, TimeZone(identifier: "Europe/Paris") ?? .gmt)
            .environment(\.dynamicTypeSize, config.dynamicType)
        let renderer = ImageRenderer(content: content)
        renderer.scale = scale
        renderer.proposedSize = ProposedViewSize(width: config.width, height: nil)
        var image: CGImage?
        // A UIColor resolved against `UITraitCollection.current` ignores the
        // SwiftUI environment; this makes it follow the scheme too.
        UITraitCollection(userInterfaceStyle: config.scheme.userInterfaceStyle).performAsCurrent {
            image = renderer.cgImage
        }
        return image.flatMap(normalized)
    }

    /// Renders `view` and writes it to `build/references/<Suite>/<name>-<scheme>-<locale>[-ax2].png`.
    /// Does nothing outside a recording run, or in a locale pass the config does
    /// not declare. A view that renders nothing is still a failure.
    @MainActor
    static func renderAndSave<V: View>(
        _ view: V,
        named name: String,
        config: ReferenceConfig,
        filePath: String = #filePath,
        sourceLocation: SourceLocation = #_sourceLocation
    ) {
        let locale = ReferenceLocale.current
        guard isRecording, config.runs(in: locale) else { return }
        let url = outputURL(file: config.fileName(name, locale: locale), filePath: filePath)
        guard let image = render(view, config: config, locale: locale) else {
            Issue.record("\(name): ImageRenderer produced no image", sourceLocation: sourceLocation)
            return
        }
        do {
            try writePNG(image, to: url)
        } catch {
            Issue.record("\(name): could not write \(url.path): \(error)", sourceLocation: sourceLocation)
        }
    }
}

// MARK: - Hosted capture

/// `ImageRenderer` cannot draw anything UIKit backs: a `List`, a `ScrollView`, a
/// `NavigationStack` and its toolbar, a text field, a `Picker`. It paints a
/// yellow "no" placeholder in their place. A screen made of those (every sheet
/// with a nav bar) is captured instead from a real window: the view is hosted in
/// a `UIHostingController`, laid out, and drawn with `drawHierarchy`. Same pins,
/// same PNG layout, same compare; the width is the 393 pt phone width and the
/// type size is `.large` only. A screen that loads its own data in `.task` is
/// not a fit: the capture would race the network.
extension ReferenceImage {
    /// The window's height: an iPhone 15's screen, so a full sheet reads as it does on the device.
    static let hostedHeight: CGFloat = 852

    /// Run-loop turns the hosted view gets to lay out and settle, 50 ms each. The toolbar's glass buttons
    /// take a good second to stop moving: at 0.4 s the Cancel pill still differed between two recordings.
    private static let settleTurns = 24

    @MainActor
    static func renderHosted<V: View>(
        _ view: V, config: ReferenceConfig, locale: ReferenceLocale, height: CGFloat
    ) -> CGImage? {
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else {
            return nil
        }
        let content = view
            .environment(\.colorScheme, config.scheme.colorScheme)
            .environment(\.locale, Locale(identifier: locale.rawValue))
            .environment(\.timeZone, TimeZone(identifier: "Europe/Paris") ?? .gmt)
            .environment(\.dynamicTypeSize, config.dynamicType)
        let window = UIWindow(windowScene: scene)
        window.frame = CGRect(x: 0, y: 0, width: ReferenceConfig.phoneWidth, height: height)
        window.overrideUserInterfaceStyle = config.scheme.userInterfaceStyle
        window.rootViewController = UIHostingController(rootView: content)
        window.isHidden = false
        defer { window.isHidden = true }
        UIView.setAnimationsEnabled(false)
        defer { UIView.setAnimationsEnabled(true) }
        for _ in 0..<settleTurns {
            RunLoop.current.run(until: Date(timeIntervalSinceNow: 0.05))
        }
        window.layoutIfNeeded()
        let format = UIGraphicsImageRendererFormat()
        format.scale = scale
        var image: CGImage?
        UITraitCollection(userInterfaceStyle: config.scheme.userInterfaceStyle).performAsCurrent {
            image = UIGraphicsImageRenderer(size: window.bounds.size, format: format).image { _ in
                window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
            }.cgImage
        }
        return image.flatMap(normalized)
    }

    /// `assertMatches` for a screen `ImageRenderer` cannot draw: same file names,
    /// same record switch, same missing-reference failure, same threshold.
    @MainActor
    static func assertHostedMatches<V: View>(
        _ view: V,
        named name: String,
        config: ReferenceConfig,
        height: CGFloat = hostedHeight,
        filePath: String = #filePath,
        sourceLocation: SourceLocation = #_sourceLocation
    ) {
        let locale = ReferenceLocale.current
        guard config.runs(in: locale) else { return }
        let paths = paths(file: config.fileName(name, locale: locale), filePath: filePath)
        guard let actual = renderHosted(view, config: config, locale: locale, height: height) else {
            Issue.record("\(name): the hosted capture produced no image (no window scene?)",
                         sourceLocation: sourceLocation)
            return
        }
        if isRecording {
            do {
                try writePNG(actual, to: paths.reference)
            } catch {
                Issue.record("\(name): could not record \(paths.reference.path): \(error)",
                             sourceLocation: sourceLocation)
            }
            return
        }
        guard let reference = readPNG(at: paths.reference) else {
            try? writePNG(actual, to: paths.actual)
            Issue.record("""
                \(name): no reference at \(paths.reference.path). References are rendered on CI only: \
                add the rebaseline-ios-screenshots label to the PR. Actual at \(paths.actual.path)
                """, sourceLocation: sourceLocation)
            return
        }
        check(actual, against: reference, named: name, paths: paths, sourceLocation: sourceLocation)
    }
}
