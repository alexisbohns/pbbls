import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The redesigned record flow (record-flow spec D5, D7, D8, D10, D12) at
    /// the phone width, both schemes, English and French on Paper; the Life
    /// screen once more at accessibility2 (the device-pass gate).
    @Suite("Record flow references") @MainActor
    struct RecordFlowReferences {
        private static let pageHeight: CGFloat = 760
        private static let sheetHeight: CGFloat = 560
        /// The Life screen at accessibility2 does not scroll under ImageRenderer:
        /// one domain column and a two-line pill need a taller page to draw whole.
        private static let lifeAx2Height: CGFloat = 1100
        /// An iPhone SE's height: the shortest page the pause must fit at accessibility sizes.
        private static let shortPageHeight: CGFloat = 667

        /// A Wednesday, so the when chip and the week row never read "Today".
        private static let wednesday: Date = {
            var components = DateComponents()
            components.year = 2026; components.month = 10; components.day = 14
            components.hour = 10; components.minute = 30
            components.timeZone = TimeZone(identifier: "Europe/Paris")
            return Calendar(identifier: .gregorian).date(from: components)!
        }()

        private static func uuid(_ n: Int) -> UUID {
            UUID(uuidString: String(format: "00000000-0000-4000-9000-%012d", n))!
        }

        private static let domains: [Domain] = {
            let cross = [GlyphStroke(d: "M40 40 L 160 160 M160 40 L 40 160", width: 6)]
            let ringPath = "M100 30 C 140 30 170 60 170 100 S 140 170 100 170 S 30 140 30 100 S 60 30 100 30"
            let ring = [GlyphStroke(d: ringPath, width: 6)]
            return [
                Domain(id: uuid(1), slug: "health", name: "Health",
                       label: "Your body, energy, and well-being", strokes: cross, viewBox: "0 0 200 200"),
                Domain(id: uuid(2), slug: "work", name: "Work",
                       label: "Your job, career, and professional life", strokes: nil, viewBox: nil),
                Domain(id: uuid(3), slug: "family", name: "Family",
                       label: "The people you grew up with and raise", strokes: ring, viewBox: "0 0 200 200"),
                Domain(id: uuid(4), slug: "friends", name: "Friends",
                       label: "The people you choose", strokes: cross, viewBox: "0 0 200 200"),
                Domain(id: uuid(5), slug: "learning", name: "Learning",
                       label: "What you study and discover", strokes: ring, viewBox: "0 0 200 200"),
                Domain(id: uuid(6), slug: "home", name: "Home",
                       label: "Where you live and how it feels", strokes: nil, viewBox: nil)
            ]
        }()

        private static let collections = [
            PebbleCollection(id: uuid(11), name: "Summer 2026"),
            PebbleCollection(id: uuid(12), name: "Family dinners")
        ]

        /// Every service the steps read, with the reference data seeded.
        private static func host<V: View>(height: CGFloat, @ViewBuilder _ content: () -> V) -> some View {
            let supabase = SupabaseService()
            let refs = ReferenceDataService(client: supabase.client)
            refs.replace(domains: domains, souls: SoulFixtures.sixteen, collections: collections)
            return content()
                .frame(width: ReferenceConfig.phoneWidth, height: height)
                .background(Color.pebbles.surface)
                .environment(supabase)
                .environment(refs)
                .environment(AchievementsService(client: supabase.client))
                .environment(ConnectionsService(supabase: supabase))
                .environment(EmotionPaletteService(client: supabase.client))
                // The sweep is clocked from .now: two recordings would differ.
                .environment(\.stoneSweeps, false)
        }

        private static func locales(_ scheme: ReferenceScheme) -> Set<ReferenceLocale> {
            scheme == .paper ? [.en, .fr] : [.en]
        }

        private static func config(_ scheme: ReferenceScheme) -> ReferenceConfig {
            ReferenceConfig(scheme: scheme, locales: locales(scheme))
        }

        // MARK: - Views

        /// What a page that keeps a moment holds, and who it is for.
        private struct Page {
            var name = ""
            var words = ""
            var hasPhoto = true
            var voice: FormVoice?
            var picked = 0
            var level: MomentAudience?
            /// The usual answer about photos; nil asks.
            var usual: Bool?
            var answer: Bool?
            var focus: RecordMomentStep.Field?
            var title: LocalizedStringResource = "Your moment"
            var size = CGSize(width: ReferenceConfig.phoneWidth, height: 780)
            /// What the keyboard leaves, on the same phone.
            static let overKeyboard = CGSize(width: ReferenceConfig.phoneWidth, height: 450)
            static let small = CGSize(width: 375, height: 647)
        }

        private static let people: [Connection] = {
            let signs = ["M100 60 C 122 60 140 78 140 100 S 122 140 100 140 S 60 122 60 100 S 78 60 100 60 M100 20 L 100 36 "
                         + "M100 164 L 100 180 M20 100 L 36 100 M164 100 L 180 100",
                         "M20 160 L 80 50 L 120 120 L 140 90 L 180 160 Z",
                         "M80 150 L 80 40 L 150 30 L 150 130",
                         "M40 160 C 40 80 90 40 160 40 C 160 110 120 160 40 160"]
            return ["Léa", "Tom", "Inès", "Maman", "Théo", "Camille", "Jules", "Nour", "Sacha"].enumerated().map {
                Connection(connectionId: uuid(100 + $0.offset), connectedAt: wednesday, peer: ConnectionPeer(
                    displayName: $0.element,
                    glyph: PeerGlyph(strokes: [GlyphStroke(d: signs[$0.offset % 4], width: 6)], viewBox: "0 0 200 200")))
            }
        }()

        private static func audience(_ page: Page) async -> AudienceChoice {
            let choice = AudienceChoice(store: AudienceChoice.Store(
                connections: { people }, suggestions: { people.map(\.id) },
                usualPhotoAnswer: { page.usual }, setUsualPhotoAnswer: { _ in }))
            await choice.load()
            choice.moment = .init(hasPhoto: page.hasPhoto, hasVoice: page.voice != nil,
                                  name: page.name, words: page.words)
            people.prefix(page.picked).forEach { choice.tap($0.id) }
            if let level = page.level { choice.choose(level) }
            if let answer = page.answer { choice.photo.pick(answer) }
            return choice
        }

        private static func momentPage(_ page: Page) async -> some View {
            let choice = await audience(page)
            let model = CaptureFlowModel(haptic: { _ in }, startingAt: .moment)
            model.draft.happenedAt = wednesday
            if page.hasPhoto { model.applyCaptureDate(wednesday) }
            model.setName(page.name)
            model.setDescription(page.words)
            model.hasSnap = page.hasPhoto
            model.hasVoice = page.voice != nil
            return host(height: page.size.height) {
                VStack(spacing: 0) {
                    RecordPageBar(title: page.title, leading: .back) {}
                    RecordMomentStep(
                        model: model, choice: choice,
                        photo: page.hasPhoto
                            ? RecordPagePhoto(snap: photo, image: picture, canCrop: true, canRemove: true)
                            : RecordPagePhoto(),
                        voice: page.voice, player: VoicePlayer(), blockedMessage: nil,
                        actions: RecordPageActions(), isStill: true, stillFocus: page.focus)
                }
                .frame(width: page.size.width)
            }
        }

        /// The canal of the drawings, in the app's own colours.
        private static let picture: UIImage = {
            let size = CGSize(width: 700, height: 500)
            return UIGraphicsImageRenderer(size: size).image { context in
                UIColor.pebbles(.primaryContainer).setFill()
                context.fill(CGRect(origin: .zero, size: size))
                UIColor.pebbles(.primary).setFill()
                context.fill(CGRect(x: 80, y: 120, width: 200, height: 200))
                context.fill(CGRect(x: 0, y: 260, width: 700, height: 90))
                UIColor.pebbles(.onSurfaceVariant).setFill()
                context.fill(CGRect(x: 0, y: 350, width: 700, height: 150))
            }
        }()

        private static let photo: FormSnap = .pending(
            AttachedSnap(id: uuid(41), localThumb: Data(), state: .uploaded)
        )

        private static let voice: FormVoice = .pending(
            AttachedVoice(id: uuid(42), localURL: nil, durationMs: 42_000, state: .uploaded)
        )

        /// The start page. The system's picker is drawn by another process: a flat ground stands for it.
        private static func startPage() -> some View {
            host(height: 780) {
                VStack(spacing: 0) {
                    RecordPageBar(title: CaptureStep.photo.title(prompt: nil), leading: .close) {}
                    RecordStartPage(onJustWrite: {}, onCamera: {}, onVoice: {}) {
                        Color.pebbles.surfaceContainerHighest
                    }
                }
            }
        }

        private static func peopleList() async -> some View {
            let choice = await audience(Page(picked: 8))
            return host(height: 640) {
                PeopleFacesList(choice: choice, connections: people)
                    .padding(Spacing.lg)
                    .frame(maxHeight: .infinity, alignment: .top)
            }
        }

        private static func valenceEmpty() -> some View {
            host(height: pageHeight) {
                RecordStepScaffold(
                    title: "How did it land?",
                    action: .primary("Continue", enabled: false, loading: false) {},
                    scrolls: false
                ) {
                    ValencePickerContent(selected: nil, onSelect: { _ in })
                }
            }
        }

        private static func valenceHelp() -> some View {
            host(height: sheetHeight) {
                ValenceHelpSheet(scrolls: false)
            }
        }

        private static func life(height: CGFloat = pageHeight) -> some View {
            let model = CompleteFlowModel(haptic: { _ in })
            model.draft.valence = .highlightMedium
            // A complete draft, so the bar's button renders enabled.
            model.draft.emotionId = uuid(23)
            model.draft.domainIds = [domains[0].id, domains[2].id]
            model.draft.soulIds = [SoulFixtures.sixteen[0].id]
            return host(height: height) {
                RecordStepScaffold(
                    title: "What part of life?",
                    contentFillsHeight: true,
                    contentHasGutters: false
                ) {
                    CompleteLifeStep(model: model, onComplete: {}, scrolls: false)
                }
            }
        }

        /// The fixture glyph of the lit-stone tests: a bar and a curve, so the stone wears a sign.
        private static let glyph = PebbleGlyph(
            id: uuid(31), name: nil,
            strokes: [
                GlyphStroke(d: "M 40 100 L 160 100", width: 6),
                GlyphStroke(d: "M 100 40 Q 120 100 100 160", width: 4)
            ],
            viewBox: "0 0 200 200", source: nil
        )

        /// The success step on a frozen ceremony (#1691 D8): the pause, or the settled page.
        private static func richer(frozen: StoneCeremonyFreeze, valence: Valence = .highlightMedium,
                                   glyph: PebbleGlyph? = nil, happenedAt: Date? = wednesday,
                                   height: CGFloat = pageHeight) -> some View {
            var draft = CompleteDraft()
            draft.valence = valence
            draft.domainIds = [domains[0].id]
            return host(height: height) {
                CompleteRicherStep(
                    momentId: uuid(21), name: "Coffee with Léa", happenedAt: happenedAt,
                    result: CompletionResult(pebbleId: uuid(22), karmaDelta: 3, glyph: glyph, sharing: .onlyMe),
                    draft: draft, hasWords: false, onExit: {}, onRecordAnother: {}, onEdited: {},
                    scrolls: false, frozen: frozen
                )
            }
        }

        // MARK: - Tests

        private func render(_ page: Page, _ name: String, _ scheme: ReferenceScheme) async {
            let view = await Self.momentPage(page)
            let config = ReferenceConfig(scheme: scheme, locales: [.en, .fr])
            if page.usual == nil || page.focus != nil {
                ReferenceImage.renderAndSave(view, named: name, config: config)
            } else {
                // The switch is UIKit's: only a real window draws it.
                ReferenceImage.renderHostedAndSave(view, named: name, config: config, height: page.size.height)
            }
        }

        @Test(arguments: ReferenceScheme.allCases)
        func startPage(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(Self.startPage(), named: "startPage",
                                         config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
        }

        /// Drawing A2: a photo, nothing written, at Me.
        @Test(arguments: ReferenceScheme.allCases)
        func momentPage(scheme: ReferenceScheme) async {
            await render(Page(), "momentPage", scheme)
        }

        /// Drawing A3: written, shown to one person with the photo.
        @Test(arguments: ReferenceScheme.allCases)
        func momentPageShown(scheme: ReferenceScheme) async {
            await render(Page(name: "The canal with Léa", words: "We talked until the light went.",
                              picked: 1, usual: true), "momentPageShown", scheme)
        }

        /// Drawing S8: eight people, and the first photo question.
        @Test(arguments: ReferenceScheme.allCases)
        func momentPageStack(scheme: ReferenceScheme) async {
            await render(Page(name: "The canal with Léa", picked: 8, answer: true), "momentPageStack", scheme)
        }

        /// Public, with what the level means under the button.
        @Test(arguments: ReferenceScheme.allCases)
        func momentPagePublic(scheme: ReferenceScheme) async {
            await render(Page(name: "The canal with Léa", hasPhoto: false, level: .public), "momentPagePublic", scheme)
        }

        /// Drawing C3: a voice alone, and why the button waits.
        @Test(arguments: ReferenceScheme.allCases)
        func momentPageVoice(scheme: ReferenceScheme) async {
            await render(Page(hasPhoto: false, voice: Self.voice, picked: 1), "momentPageVoice", scheme)
        }

        /// Drawing A2k: the photo beside the name, over the keyboard.
        @Test(arguments: ReferenceScheme.allCases)
        func typingName(scheme: ReferenceScheme) async {
            await render(Page(name: "The canal wi", focus: .name, size: Page.overKeyboard), "typingName", scheme)
        }

        /// Drawing A3k: the words, shown to one person.
        @Test(arguments: ReferenceScheme.allCases)
        func typingWords(scheme: ReferenceScheme) async {
            await render(Page(name: "The canal with Léa", words: "We talked until the light went. She told me about "
                              + "the move, and we laughed about", picked: 1, usual: true, focus: .words,
                              size: Page.overKeyboard), "typingWords", scheme)
        }

        /// Drawing S8k: eight people folded, and a photo that waits for its first answer.
        @Test(arguments: ReferenceScheme.allCases)
        func typingPhotoDue(scheme: ReferenceScheme) async {
            await render(Page(name: "The canal with Léa", picked: 8, focus: .words, size: Page.overKeyboard),
                         "typingPhotoDue", scheme)
        }

        /// Drawing C3k: a voice, someone to show it to, and no name yet.
        @Test(arguments: ReferenceScheme.allCases)
        func typingVoice(scheme: ReferenceScheme) async {
            await render(Page(hasPhoto: false, voice: Self.voice, picked: 1, focus: .name, size: Page.overKeyboard),
                         "typingVoice", scheme)
        }

        /// The first composer after the onboarding (#1510 D9): the same page under the longest prompt.
        @Test(arguments: ReferenceScheme.allCases)
        func momentPagePrompted(scheme: ReferenceScheme) async {
            let prompt = OnboardingHandoffNote(userId: "u", reason: .keepRecord).prompt
            await render(Page(hasPhoto: false, title: CaptureStep.moment.title(prompt: prompt)),
                         "momentPagePrompted", scheme)
        }

        /// An iPhone SE, with the fullest bar.
        @Test(arguments: ReferenceScheme.allCases)
        func momentPageSmall(scheme: ReferenceScheme) async {
            await render(Page(name: "The canal with Léa", picked: 8, answer: false, size: Page.small),
                         "momentPageSmall", scheme)
        }

        /// The largest text: the row goes into the page, in lines of three.
        @Test
        func momentPageAx2() async {
            let pages = [("momentPageShown", Page(name: "The canal with Léa", picked: 1, usual: true,
                                                  size: CGSize(width: ReferenceConfig.phoneWidth, height: 1500))),
                         ("typingWords", Page(name: "The canal with Léa", words: "We talked.", picked: 8, usual: true,
                                              focus: .words, size: Page.overKeyboard))]
            for (name, page) in pages {
                let view = await Self.momentPage(page)
                ReferenceImage.renderAndSave(view, named: name, config: ReferenceConfig(
                    scheme: .paper, locales: [.en, .fr], dynamicType: .accessibility2))
            }
        }

        /// Drawing S8L.
        @Test(arguments: ReferenceScheme.allCases)
        func peopleList(scheme: ReferenceScheme) async {
            let view = await Self.peopleList()
            ReferenceImage.renderAndSave(view, named: "peopleList", config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func valenceEmpty(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(Self.valenceEmpty(), named: "valenceEmpty", config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func valenceHelp(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(Self.valenceHelp(), named: "valenceHelp", config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func life(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(Self.life(), named: "life", config: Self.config(scheme))
        }

        /// The device-pass gate: one column at this size, the bar still holds the strip and the button.
        @Test
        func lifeAx2() {
            ReferenceImage.renderAndSave(Self.life(height: Self.lifeAx2Height), named: "life",
                                         config: ReferenceConfig(scheme: .paper, dynamicType: .accessibility2))
        }

        /// The ceremony's pause: the hero stone, its name and karma, Continue.
        @Test(arguments: ReferenceScheme.allCases)
        func richerPause(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(
                Self.richer(frozen: .pause, glyph: Self.glyph), named: "richerPause", config: Self.config(scheme))
        }

        /// A quiet pebble's pause: the calm sentence, and Get support under Continue.
        @Test
        func richerPauseQuiet() async {
            await ReferenceImage.renderStonesAndSave(
                Self.richer(frozen: .pause, valence: .lowlightLarge, glyph: Self.glyph),
                named: "richerPauseQuiet", config: ReferenceConfig(scheme: .paper))
        }

        /// The name and the karma line under the hero stone never run under Continue.
        @Test
        func richerPauseAx2() async {
            await ReferenceImage.renderStonesAndSave(
                Self.richer(frozen: .pause, glyph: Self.glyph), named: "richerPause",
                config: ReferenceConfig(scheme: .paper, dynamicType: .accessibility2))
        }

        /// The worst case for the pause: the large stone, the calm sentence and both quiet links at
        /// accessibility2 on a short phone. The stone rises; the whole sentence stays above the bar.
        @Test
        func richerPauseQuietAx2() async {
            await ReferenceImage.renderStonesAndSave(
                Self.richer(frozen: .pause, valence: .lowlightLarge, glyph: Self.glyph, height: Self.shortPageHeight),
                named: "richerPauseQuiet", config: ReferenceConfig(scheme: .paper, dynamicType: .accessibility2))
        }

        /// The settled page: the stone on its day, the rows, Done and Record another.
        @Test(arguments: ReferenceScheme.allCases)
        func richer(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(
                Self.richer(frozen: .settled), named: "richer", config: Self.config(scheme))
        }

        /// No known day (D12): the stone lands in its own slot above the name.
        @Test
        func richerNoDay() async {
            await ReferenceImage.renderStonesAndSave(
                Self.richer(frozen: .settled, happenedAt: nil), named: "richerNoDay",
                config: ReferenceConfig(scheme: .paper))
        }
    }
}
