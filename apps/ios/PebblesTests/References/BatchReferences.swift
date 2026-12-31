import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// Several photos at once (spec F6): the board, the photos on their way, naming, and the summary.
    @Suite("Several photos references") @MainActor
    struct BatchReferences {
        private static let phone = CGSize(width: ReferenceConfig.phoneWidth, height: 790)
        /// An iPhone SE under its status bar.
        private static let small = CGSize(width: 375, height: 647)
        private static let keyboard: CGFloat = 300

        private static let dates = ["2026:12:19 10:08:00", "2026:12:19 11:42:00", "2026:12:19 16:20:00",
                                    "2026:12:20 09:12:00", "2026:12:20 13:05:00", "2026:12:20 18:31:00"]

        /// A sky over a ground, in other colours each time.
        private static let pictures: [UIImage] = [
            (0.55, 0.12), (0.08, 0.62), (0.6, 0.3), (0.1, 0.05), (0.75, 0.5), (0.5, 0.9)
        ]
            .map { sky, ground in
                let size = CGSize(width: 600, height: 450)
                return UIGraphicsImageRenderer(size: size).image { context in
                    UIColor(hue: sky, saturation: 0.35, brightness: 0.85, alpha: 1).setFill()
                    context.fill(CGRect(origin: .zero, size: size))
                    UIColor(hue: ground, saturation: 0.45, brightness: 0.55, alpha: 1).setFill()
                    context.cgContext.fillEllipse(in: CGRect(x: -100, y: 230, width: 800, height: 500))
                }
            }

        private static func world() -> BatchWorld {
            let world = BatchWorld()
            world.pictures = pictures
            return world
        }

        private static func read(_ world: BatchWorld, _ dates: [String?] = dates) async -> BatchModel {
            let model = world.batch(dates)
            await model.read()
            return model
        }

        /// The third did not leave, and two are named.
        private static func summary(failing: Set<Int> = [2]) async -> BatchModel {
            let world = world(), model = await read(world)
            let offline = URLError(.notConnectedToInternet)
            for place in failing { world.photos.failures[model.items[place].id] = [offline, offline] }
            await model.keepAll()
            for name in ["Café, tôt", "Le canal"] {
                model.edit(name: name)
                model.next()
            }
            model.finishLater()
            await world.settle()
            return model
        }

        private static func save(_ config: ReferenceConfig, size: CGSize, suffix: String) async {
            func save(_ view: some View, _ name: String, height: CGFloat? = nil) {
                let height = height ?? size.height
                let host = ScreenHost.wrap(
                    view.background(Color.pebbles.surface).pebblesScreen().frame(width: size.width, height: height))
                ReferenceImage.renderHostedAndSave(host, named: name + suffix, config: config, height: height + 62)
            }
            let review = { (model: BatchModel) in BatchReviewPage(model: model, onBack: {}) }

            save(review(world().batch(dates)), "reading")
            save(review(await read(world())), "board")
            let many = Array(repeating: nil, count: 3) + (0..<22).map { dates[$0 % 6] }
            save(review(await read(world(), many)), "boardLeftOut")

            // Two kept, two on their way.
            let sending = world(), going = await read(sending)
            var uploads = 0
            sending.photos.onUpload = {
                uploads += 1
                if uploads == 3 { sending.photos.isHeld = true }
            }
            let keeping = Task { await going.keepAll() }
            await sending.settle()
            save(review(going), "keeping")
            sending.photos.open()
            await keeping.value

            func naming(_ model: BatchModel, _ focus: MomentField? = nil) -> some View {
                model.naming.map { BatchNamingPage(model: model, naming: $0, stillFocus: focus) }
            }
            save(naming(going), "naming")
            going.edit(name: "Café, tôt")
            save(naming(going), "namingNamed")
            save(naming(going, .name), "namingKeyboard", height: size.height - keyboard)
            going.edit(words: "On a parlé jusqu’à la fermeture.")
            save(naming(going, .words), "namingWordsKeyboard", height: size.height - keyboard)

            let end = { (model: BatchModel) in BatchSummaryPage(model: model, onLeave: { _ in }) }
            save(end(await summary()), "summary")
            save(end(await summary(failing: [])), "summaryAllKept")
            save(end(await summary(failing: Set(0..<6))), "summaryNoneKept")
        }

        @Test(arguments: ReferenceScheme.allCases)
        func pages(scheme: ReferenceScheme) async {
            await Self.save(ReferenceConfig(scheme: scheme, locales: [.en, .fr]), size: Self.phone, suffix: "")
        }

        @Test func smallPages() async {
            await Self.save(ReferenceConfig(scheme: .paper, locales: [.en, .fr]), size: Self.small, suffix: "Small")
        }

        @Test func largeText() async {
            await Self.save(ReferenceConfig(scheme: .paper, locales: [.en, .fr], dynamicType: .accessibility2),
                            size: Self.small, suffix: "Large")
        }
    }
}
