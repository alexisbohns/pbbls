import SwiftUI
import os

/// The Home tab root (spec §1): the greeting, then the sections the later
/// parts add (shortcuts, wraps, the first five, About). Built from system
/// parts in the Spine's type and paper (D2).
struct HomeView: View {
    var onFirstLoad: () -> Void = {}

    @Environment(SupabaseService.self) private var supabase
    @Environment(TabNavigation.self) private var nav
    @Environment(MomentsRevision.self) private var revision
    @Environment(OnboardingHandoff.self) private var handoff
    @State private var model = HomeModel()
    @State private var showsQuick = false
    /// The composer's first title after the onboarding (#1510 D9); gone when it closes.
    @State private var quickPrompt: LocalizedStringResource?
    /// The quick composer on screen is the hand-off's: the unlock cards the flow held come back
    /// with its first save or its close (#1565). A later Quick moment leaves this false.
    @State private var quickIsHandoff = false
    @State private var showsCapture = false
    @Environment(AchievementsService.self) private var achievements
    @State private var showsCamera = false
    @State private var showsCameraUnavailable = false
    @State private var camera: CameraMomentCoordinator?
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "home")
    @State private var cameraError: String?
    @State private var naming: MomentDetail?
    @State private var completing: CompleteTarget?
    @State private var openWrap: CalendarMonth?
    @State private var taskSheet: HomeChecklist.Task?
    /// The task whose flow opens once its sheet is gone, so the two never race.
    @State private var pendingTask: HomeChecklist.Task?
    @Environment(EmotionPaletteService.self) private var palettes
    @Environment(ReferenceDataService.self) private var references

    private struct CompleteTarget: Identifiable, Equatable {
        let momentId: UUID
        let name: String?
        /// For the end screen's week row.
        var happenedAt: Date?
        /// The end screen offers "Add a few words" only when the moment has none.
        var hasWords = false
        /// The moment's note, first photo and voice, for the proposed card model.
        let content: CompletingContent
        var id: UUID { momentId }
    }

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView {
                HomeContent(
                    model: model, lookups: lookups, liveMonth: liveMonth,
                    zone: SpineCalendar.current.timeZone, locale: SpineStrings.appLocale,
                    cameraSaving: camera?.isSaving == true, cameraError: cameraError,
                    onCamera: openCamera,
                    onQuick: { showsQuick = true },
                    onPebble: { showsCapture = true },
                    onOpenWrap: { openWrap = $0.month },
                    onWeek: { nav.go(.path, intent: .focusWeek($0)) },
                    onRetryWraps: { Task { await model.loadWraps() } },
                    onTask: { taskSheet = $0 },
                    onClaim: { Task { await model.claim() } },
                    onDismissCameraError: { cameraError = nil }
                )
            }
            .onChange(of: nav.scrollToTop[.home, default: 0]) {
                withAnimation { proxy.scrollTo(TabNavigation.scrollTopAnchor, anchor: .top) }
            }
        }
        .pebblesScreen()
        // Like the Path root: the greeting is the title, so the bar stays hidden.
        .toolbar(.hidden, for: .navigationBar)
        // D13: the quick moment is a native sheet, no photo screen; Save keeps it as a moment.
        // The capture list reads the prompt in `body`, so the content never holds a stale one.
        .sheet(isPresented: $showsQuick, onDismiss: {
            quickPrompt = nil
            if quickIsHandoff { handoff.composerClosed() }
            quickIsHandoff = false
        }, content: { [quickPrompt] in
            CaptureFlowView(onMomentChanged: { _ in
                if quickIsHandoff { handoff.composerSaved() }
                revision.bump(from: .home)
                reloadChecklist()
            }, startsAtMomentPage: true, prompt: quickPrompt)
        })
        .fullScreenCover(item: $completing) { target in
            CompleteFlowView(momentId: target.momentId, momentName: target.name, content: target.content,
                             onCompleted: { _ in
                                 revision.bump(from: .home)
                                 reloadChecklist()
                             },
                             momentHappenedAt: target.happenedAt, momentHasWords: target.hasWords)
        }
        .fullScreenCover(isPresented: $showsCapture) {
            CaptureFlowView(onMomentChanged: { _ in
                revision.bump(from: .home)
                reloadChecklist()
            }, chainsComplete: true)
        }
        .fullScreenCover(isPresented: $showsCamera) {
            CameraPicker(
                onCapture: { image, shutter in
                    showsCamera = false
                    Task { await capture(image, at: shutter) }
                },
                onCancel: { showsCamera = false }
            )
            .ignoresSafeArea()
        }
        .alert("home.camera.unavailable", isPresented: $showsCameraUnavailable) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("home.camera.unavailableBody")
        }
        .sheet(item: $openWrap) { month in
            HomeWrapSheet(monthId: month, lookups: lookups, model: model,
                          onWeek: { nav.go(.path, intent: .focusWeek($0)) })
        }
        .sheet(item: $taskSheet, onDismiss: {
            if let task = pendingTask {
                pendingTask = nil
                go(task)
            }
        }) { task in
            ChecklistTaskSheet(task: task, onGo: { pendingTask = task })
        }
        .sheet(item: $naming) { detail in
            EditMomentSheet(detail: detail, onSaved: { revision.bump(from: .home) })
        }
        .safeAreaInset(edge: .bottom) {
            if let landed = camera?.landed {
                MomentToast(landed: landed, onName: { name(landed) }, onDismiss: { dismissToast() })
                    .padding(.horizontal, Spacing.lg)
                    .padding(.bottom, Spacing.sm)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .animation(.snappy, value: camera?.landed)
        .navigationDestination(for: HomeRoute.self) { route in
            switch route {
            case .guide(let slug): guideDestination(slug)
            }
        }
        // The onboarding ended (#1510 D9). `.task(id:)` also runs on first appearance, so a Home built
        // late still sees it. The name reloads whatever `take` says: with no note (a parked invite took
        // over, or the note was another user's) the greeting loaded under the cover is just as stale.
        .task(id: handoff.revision) {
            guard handoff.revision > 0 else { return }
            attachService()
            if let note = handoff.take(userId: OnboardingGate.userKey(userId)) {
                quickPrompt = note.prompt
                quickIsHandoff = true
                showsQuick = true
            }
            await model.reloadName()
        }
        // The month's weeks (#1382 D8): again when the clock crosses into a new month…
        .task(id: liveMonth) {
            attachService()
            await model.loadMonth(liveMonth)
        }
        // …and whenever a pebble is saved, here or on another tab.
        .onChange(of: revision.value) {
            Task { await model.loadMonth(liveMonth) }
        }
        // Reselecting Home inside the TabView re-runs this task (the root re-appears), which
        // also ticks what the user did on a tab the checklist sent them to. `onFirstLoad()`
        // re-firing is harmless: its latch (`firstRootLoaded`) only sets once.
        .task {
            attachService()
            if model.achievements == nil { model.achievements = achievements }
            // Spec §1.6: the loader waits at most 1.5 s for the profile; the load
            // goes on in its own Task so the name still lands after the hand-off.
            let load = Task { await model.load() }
            let deadline = Task { try? await Task.sleep(for: .seconds(1.5)) }
            await withTaskGroup(of: Void.self) { group in
                group.addTask { await load.value }
                group.addTask { await deadline.value }
                await group.next()
                group.cancelAll()
            }
            deadline.cancel()
            onFirstLoad()
        }
    }

    /// A pushed guide, by slug: the list may not have landed yet when a snapshot
    /// restores the route, so the page waits on it rather than reporting a miss.
    /// A failed first read is a miss, not a spinner that never ends.
    private func guideResolution(_ slug: String) -> RouteResolution<Guide> {
        guard let guides = model.guides else { return model.guidesFailed ? .missing : .loading }
        return guides.first { $0.slug == slug }.map { .found($0) } ?? .missing
    }

    @ViewBuilder
    private func guideDestination(_ slug: String) -> some View {
        switch guideResolution(slug) {
        case .loading:
            ProgressView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .pebblesScreen()
        case .found(let guide):
            GuidePage(guide: guide)
        case .missing:
            ContentUnavailableView("home.about.missing", systemImage: "book.closed")
                .pebblesScreen()
        }
    }

    private var lookups: WrapLookups { HomeLookups.make(palettes: palettes, refs: references) }

    private func attachService() {
        guard model.service == nil else { return }
        model.service = HomeService(client: supabase.client, owner: supabase.session?.user.id.uuidString.lowercased())
    }

    /// The month the clock is in, in the device's zone.
    private var liveMonth: CalendarMonth {
        let parts = SpineCalendar.current.dateComponents([.year, .month], from: .now)
        return CalendarMonth(year: parts.year ?? 1970, month: parts.month ?? 1)
    }

    private func openCamera() {
        if CameraPicker.isAvailable { showsCamera = true } else { showsCameraUnavailable = true }
    }

    private func capture(_ image: UIImage, at shutter: Date) async {
        cameraError = nil
        guard let userId else {
            logger.error("camera moment: no session")
            cameraError = String(localized: "home.quick.error")
            return
        }
        let coordinator = camera ?? CameraMomentCoordinator(client: supabase.client, userId: userId)
        camera = coordinator
        await coordinator.capture(image, at: shutter)
        if coordinator.landed != nil {
            achievements.fireCheck()
            revision.bump(from: .home)
            reloadChecklist()
        }
        cameraError = coordinator.error
    }

    private func name(_ landed: CameraMomentCoordinator.LandedMoment) {
        dismissToast()
        Task {
            do {
                naming = try await MomentsService(client: supabase.client).moment(id: landed.momentId)
            } catch {
                logger.error("moment(id:) failed: \(error.localizedDescription, privacy: .private)")
                cameraError = String(localized: "home.toast.openFailed")
            }
        }
    }

    private func reloadChecklist() {
        Task { await model.loadChecklist() }
    }

    /// A task sheet's call to action, run once the sheet is gone.
    private func go(_ task: HomeChecklist.Task) {
        switch task {
        case .moment: showsQuick = true
        case .pebble: Task { await completeNewestBare() }
        case .collection: nav.go(.collections, intent: .createCollection)
        case .soul: nav.go(.people, intent: .createSoul)
        case .glyph: nav.go(.you, intent: .carveGlyph)
        }
    }

    /// The pebble task completes the newest bare moment; with none (or an
    /// unreadable Path) it records one and chains into Complete. The row is only
    /// undone for a user who has never completed a pebble, so the first moment of
    /// the feed is the answer and the read is bounded in practice.
    private func completeNewestBare() async {
        do {
            let service = MomentsService(client: supabase.client)
            let moments = try await service.pathMoments()
            if let bare = moments.first(where: { !$0.isCompleted }) {
                let detail = try await service.moment(id: bare.id)
                completing = CompleteTarget(
                    momentId: detail.id, name: detail.name, happenedAt: detail.happenedAt,
                    hasWords: !(detail.description ?? "").trimmingCharacters(in: .whitespaces).isEmpty,
                    content: CompletingContent(detail: detail))
                return
            }
        } catch {
            logger.error("path_moments for the pebble task failed: \(error.localizedDescription, privacy: .private)")
        }
        showsCapture = true
    }

    private func dismissToast() { camera?.clearLanded() }

    private var userId: UUID? { supabase.session?.user.id }
}

/// The greeting block alone, so the reference pins it without a service.
/// Ysabeau's display cut (#1382 D10): the dateline in `primary`, the greeting
/// on one line (shrinking to 75 %) until accessibility sizes, where it may take
/// two lines instead of shrinking further, then the italic line.
struct HomeGreetingView: View {
    let lines: HomeGreeting.Lines

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(verbatim: lines.dateline)
                .spineType(.homeDateline)
                .foregroundStyle(Color.pebbles.primary)
            Text(verbatim: lines.title)
                .spineType(.greeting)
                .foregroundStyle(Color.pebbles.onSurface)
                .lineLimit(typeSize.isAccessibilitySize ? 2 : 1)
                .minimumScaleFactor(typeSize.isAccessibilitySize ? 1 : 0.75)
            Text(verbatim: lines.line)
                .spineType(.greetingLine)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: "\(lines.title). \(lines.line). \(lines.dateline)"))
    }
}
