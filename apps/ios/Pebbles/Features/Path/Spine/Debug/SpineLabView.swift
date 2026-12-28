#if DEBUG
import SwiftUI

/// The Spine's debug lab (#1130), Settings → Developer:
/// the Spine's pieces on their own, one section each, pressable on a device.
/// Verbatim text throughout, so nothing reaches the string catalogue.
struct SpineLabView: View {
    enum Section: String, CaseIterable, Identifiable {
        case stones, cards, feed, dense, pager, month, home
        var id: String { rawValue }
    }

    @Environment(\.dismiss) private var dismiss
    @State private var section: Section = .stones
    @State private var model: PathModel?
    @State private var denseModel: PathModel?
    @State private var pagerModel: PathModel?
    @State private var lastOpen = ""
    /// The Path's layout for the feed, dense and pager sections (#1796): the open page is reached here only.
    @State private var layout: PathLayout = .rail
    /// The Month tab's intro: its own ledger, so *Replay intro* forgets October without touching the Path's.
    @State private var introLedger = IntroLedger()
    @State private var introRun = 0
    /// The Month tab's intro tempo (#1241 D9): the page's clock takes it as it is built, on *Replay intro*.
    @State private var introTempo = IntroTempo.standard
    @AccessibilityFocusState private var slotFocus: UUID?
    /// The Home section's state and its loaded models, one per state (#1255).
    @State private var homeState: HomeFixture.State = .newUser
    @State private var homeModels: [HomeFixture.State: HomeModel] = [:]
    @State private var homeLog = ""

    var body: some View {
        NavigationStack {
            Group {
                if section == .pager {
                    pager
                } else if section == .month {
                    month
                } else if section == .home {
                    home
                } else {
                    gallery
                }
            }
            .background(Color.pebbles.surface)
            .task {
                model = await SpineFixtureWeek.model()
                let dense = PathModel(calendar: SpineFixtureWeek.calendar, now: { SpineFixtureWeek.today })
                await dense.load { SpineFixtureWeek.dense }
                dense.updateSouls(names: SpineFixtureWeek.soulNames, glyphs: SpineFixtureWeek.soulGlyphs)
                denseModel = dense
                let august = MomentSummary(id: UUID(), name: "Late August",
                                           happenedAt: ISO8601Flexible.parse("2026-08-26T10:00:00Z") ?? .now,
                                           createdAt: .now, firstSnapPath: nil, pebble: nil)
                let paged = PathModel(calendar: SpineFixtureWeek.calendar, now: { SpineFixtureWeek.today })
                await paged.load { SpineFixtureWeek.moments + [august] }
                paged.updateSouls(names: SpineFixtureWeek.soulNames, glyphs: SpineFixtureWeek.soulGlyphs)
                pagerModel = paged
                for state in HomeFixture.State.allCases {
                    homeModels[state] = await HomeFixture.model(state)
                }
            }
            .toolbar {
                ToolbarItem(placement: .principal) {
                    Picker(selection: $section) {
                        ForEach(Section.allCases) { Text(verbatim: $0.rawValue).tag($0) }
                    } label: {
                        Text(verbatim: "Section")
                    }
                    .pickerStyle(.segmented)
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button { dismiss() } label: { Text(verbatim: "Done") }
                }
            }
        }
    }

    private var gallery: some View {
        ScrollView {
            switch section {
            case .stones:
                SpineStoneGallery(pressable: true)
            case .cards:
                SpineCardGallery(numbers: [1, 4, 7, 9, 13, 15])
            case .feed:
                layoutPicker
                lazyDays(model)
            case .dense:
                layoutPicker
                lazyDays(denseModel)
            case .pager, .month, .home:
                EmptyView()
            }
        }
    }

    /// The days in a `LazyVStack`, as the page will lay them out: the stone budget's test bed.
    @ViewBuilder
    private func lazyDays(_ model: PathModel?) -> some View {
        if let model, let page = model.page(for: SpineFixtureWeek.weekStart) {
            let context = SpineFixtureWeek.context(model, page: page, layout: layout)
            LazyVStack(spacing: 0) {
                ForEach(SpineWeekRows.days(page, layout: layout)) { row in
                    SpineRowView(row: row, context: context, slotFocus: $slotFocus)
                }
            }
            .modifier(SpineFeedGround(layout: layout))
        }
    }

    /// The Path's layout, with the rail or without (#1796), for the sections that draw a week.
    private var layoutPicker: some View {
        Picker(selection: $layout) {
            Text(verbatim: "With the rail").tag(PathLayout.rail)
            Text(verbatim: "Without the rail").tag(PathLayout.open)
        } label: {
            Text(verbatim: "Layout")
        }
        .pickerStyle(.segmented)
        .padding(.horizontal, 16)
    }

    /// The harness's October as its page: the cover, the sections, the sheets.
    /// Week taps and opens are logged on screen; *Replay intro* plays the
    /// intro again (#1241) at the sliders' tempo, for tuning on a device.
    @ViewBuilder
    private var month: some View {
        if let october = SpineFixtureMonth.october {
            VStack(spacing: 0) {
                HStack {
                    Text(verbatim: lastOpen).font(.caption.monospaced()).foregroundStyle(Color.pebbles.outline)
                    Spacer(minLength: 8)
                    Button {
                        introLedger.reset(october.month)
                        introRun += 1
                    } label: {
                        Text(verbatim: "Replay intro").font(.caption)
                    }
                }
                .padding(.horizontal, 16)
                tempo
                    .padding(.horizontal, 16)
                MonthPage(wrap: october, lookups: SpineFixtureMonth.lookups(october), isFocused: true,
                          returnFocus: .constant(nil),
                          onWeek: { lastOpen = "week of \($0.iso)" },
                          onOpen: { lastOpen = "open \($0.name ?? "untitled")" },
                          intro: IntroContext(ledger: introLedger, haptics: IntroHaptics.shared, tempo: introTempo))
                    .id(introRun)
            }
        }
    }

    /// The Home page (#1255) in three fixed states, drawn with the fixture's
    /// service on its Monday-morning clock; every action is logged on screen.
    @ViewBuilder
    private var home: some View {
        VStack(spacing: 0) {
            Picker(selection: $homeState) {
                ForEach(HomeFixture.State.allCases) { Text(verbatim: $0.rawValue).tag($0) }
            } label: {
                Text(verbatim: "State")
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 16)
            Text(verbatim: homeLog).font(.caption.monospaced()).foregroundStyle(Color.pebbles.outline)
            if let model = homeModels[homeState] {
                ScrollView {
                    HomeContent(
                        model: model, lookups: HomeFixture.lookups, liveMonth: HomeFixture.liveMonth,
                        clock: HomeFixture.clock, zone: HomeFixture.zone, locale: SpineStrings.appLocale,
                        onCamera: { homeLog = "camera shortcut" },
                        onQuick: { homeLog = "quick moment" },
                        onPebble: { homeLog = "pebble" },
                        onOpenWrap: { homeLog = "open wrap \($0.month.firstDay.iso)" },
                        onRetryWraps: { homeLog = "retry wraps" },
                        onTask: { homeLog = "task \($0.slug)" },
                        onClaim: { homeLog = "claim" },
                        onDismissCameraError: { homeLog = "dismiss camera error" }
                    )
                }
                .id(homeState)
            }
        }
    }

    /// The intro's two knobs (#1241 D9): the garland's length in seconds, and how much slower the sections play.
    private var tempo: some View {
        let garland = Binding(get: { introTempo.cover * IntroScore.garlandSpan },
                              set: { introTempo.cover = $0 / IntroScore.garlandSpan })
        return HStack(spacing: 16) {
            VStack(alignment: .leading, spacing: 0) {
                Text(verbatim: "Garland \(String(format: "%.1f", garland.wrappedValue)) s")
                Slider(value: garland, in: 1.5...3.5)
            }
            VStack(alignment: .leading, spacing: 0) {
                Text(verbatim: "Sections ×\(String(format: "%.1f", introTempo.sections))")
                Slider(value: $introTempo.sections, in: 1...4)
            }
        }
        .font(.caption.monospaced())
        .foregroundStyle(Color.pebbles.outline)
    }

    /// The fixture week and a late-August week: the strip (the feed's weeks
    /// standing in, no server here), the pager, the links (week 35 ↔ week 41)
    /// and the contents → press. Opens are logged on screen.
    @ViewBuilder
    private var pager: some View {
        if let pagerModel {
            VStack(spacing: 0) {
                PathStrip(items: pagerModel.stripItems, focus: pagerModel.focusedPage, calendar: pagerModel.calendar) {
                    pagerModel.focus($0)
                }
                layoutPicker
                Text(verbatim: lastOpen).font(.caption.monospaced()).foregroundStyle(Color.pebbles.outline)
                SpinePager(
                    model: pagerModel,
                    palette: { SpineFixtureWeek.palette(for: $0) },
                    families: { SpineFixtureWeek.families(for: $0) },
                    onOpen: { lastOpen = "open \($0.summary.name ?? "untitled")" },
                    onDelete: { lastOpen = "delete \($0.name ?? "untitled")" },
                    onCreate: { lastOpen = "create" },
                    layout: layout
                )
                .environment(\.spineSnapSource, .none)
            }
        }
    }
}
#endif
