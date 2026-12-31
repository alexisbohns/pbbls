import SwiftUI

/// "Who can see it", where a moment is kept or shown: the faces, the photo
/// question when it applies, and what is worth saying before the button.
struct WhoSeesIt: View {
    let choice: AudienceChoice

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            Text("Who can see it")
                .pebblesFont(.meta)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .accessibilityAddTraits(.isHeader)
            FacesRow(choice: choice)
            if choice.asksPhoto { PhotoTooQuestion(answer: choice.photo) }
            AudienceNotice(choice: choice)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Under the button that shows a moment: how far it goes, and what never does.
struct StaysYours: View {
    let level: MomentAudience

    var body: some View {
        if level != .secret {
            VStack(spacing: Spacing.xs) {
                if level == .public { Text("Anyone with the link").bold() }
                Text("Your pebble, voices and cards stay yours.")
            }
            .pebblesFont(.subhead)
            .foregroundStyle(Color.pebbles.onSurfaceVariant)
            .multilineTextAlignment(.center)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity)
        }
    }
}

/// The orange reason the button waits, or a plain hint.
struct AudienceNotice: View {
    let choice: AudienceChoice

    var body: some View {
        if let reason = choice.blockedReason {
            Text(verbatim: reason)
                .pebblesFont(.subheadEmphasized)
                .foregroundStyle(Color.pebbles.error)
                .fixedSize(horizontal: false, vertical: true)
        } else if let hint = choice.hint {
            Text(verbatim: hint)
                .pebblesFont(.subhead)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

/// The row, from closed to open (F7): Me, two people or a stack, Other,
/// Connections, Public. At the large text sizes it breaks into lines.
struct FacesRow: View {
    private enum Opened: String, Identifiable {
        case people, invite
        var id: String { rawValue }
    }

    let choice: AudienceChoice

    @State private var opened: Opened?
    @Environment(\.dynamicTypeSize) private var typeSize

    /// How far a stacked hexagon slides under the next one.
    private static let overlap: CGFloat = 13

    /// Nil: all on one line. From `.xxLarge` the names no longer fit side by side.
    /// Three a line; four beside a stack, which takes three: it would have a line of
    /// its own, and the bar would leave a small phone no page.
    static func columns(for typeSize: DynamicTypeSize, hasStack: Bool) -> CGFloat? {
        guard typeSize >= .xxLarge else { return nil }
        return hasStack && !typeSize.isAccessibilitySize ? 4 : 3
    }

    private var hasStack: Bool {
        choice.faces.contains { if case .stack = $0 { true } else { false } }
    }

    var body: some View {
        FacesLayout(columns: Self.columns(for: typeSize, hasStack: hasStack), lineSpacing: Spacing.md) {
            ForEach(Array(choice.faces.enumerated()), id: \.element.key) { _, face in
                button(for: face)
            }
        }
        .sheet(item: $opened) { opened in
            switch opened {
            case .people: PeopleFacesSheet(choice: choice)
            case .invite:
                // Someone may have accepted while it was up.
                InviteSheet().onDisappear { Task { await choice.loadPeople() } }
            }
        }
    }

    @ViewBuilder
    private func button(for face: Face) -> some View {
        switch face {
        case .me(let isOn): level(.secret, isOn: isOn, label: Text("Me"))
        case .connections(let isOn): level(.connections, isOn: isOn, label: Text("Connections")).faceWeight(1.3)
        case .everyone(let isOn): level(.public, isOn: isOn, label: Text("Public"))
        case .person(let id, let isOn):
            tile(isOn: isOn, label: Text(verbatim: name(of: id))) {
                PersonFace(connection: connection(id), tone: isOn ? .lit : .faded)
            } action: { choice.tap(id) }
        case .other:
            tile(isOn: false, label: Text("Other")) {
                FaceMark(shape: .person, tone: .add) { ink, size in
                    PbblsGlyphView(.plusCircle, size: size, style: AnyShapeStyle(ink))
                }
            } action: { open() }
        case .stack(let ids, let more): stack(ids, more: more)
        }
    }

    private func level(_ level: MomentAudience, isOn: Bool, label: Text) -> some View {
        tile(isOn: isOn, label: label) { LevelFace(level: level, isOn: isOn) } action: { choice.choose(level) }
    }

    private func stack(_ ids: [UUID], more: Int) -> some View {
        let names = ids.map(name(of:)).joined(separator: ", ") + (more > 0 ? " +\(more)" : "")
        return tile(isOn: true, label: Text(verbatim: names)) {
            HStack(spacing: -Self.overlap) {
                ForEach(ids, id: \.self) { PersonFace(connection: connection($0), tone: .lit, isStacked: true) }
                if more > 0 { CountFace(more: more) }
            }
        } action: { open() }
        .accessibilityLabel(Text("\(names). Change who is picked"))
        .faceWeight(3)
    }

    private func tile(isOn: Bool, label: Text, @ViewBuilder mark: () -> some View,
                      action: @escaping () -> Void) -> some View {
        Button {
            TapHaptics.play(.selection)
            action()
        } label: {
            VStack(spacing: Spacing.xs + 3) {
                mark()
                label
                    .pebblesFont(.captionEmphasized)
                    .foregroundStyle(isOn ? Color.pebbles.primary : Color.pebbles.onSurfaceVariant)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(isOn ? [.isButton, .isSelected] : .isButton)
    }

    /// With nobody to pick, Other leads to where connections are made.
    private func open() {
        opened = choice.connections?.isEmpty == true ? .invite : .people
    }

    private func connection(_ id: UUID) -> Connection? { choice.connections?.first { $0.id == id } }

    private func name(of id: UUID) -> String { connection(id)?.displayName ?? String(localized: "Someone") }
}

private extension Face {
    /// Keeps a face the same view while its light changes.
    var key: String {
        switch self {
        case .me: "me"
        case .person(let id, _): id.uuidString
        case .stack: "stack"
        case .other: "other"
        case .connections: "connections"
        case .everyone: "public"
        }
    }
}

// MARK: - Layout

private struct FaceWeight: LayoutValueKey {
    static let defaultValue: CGFloat = 1
}

private extension View {
    func faceWeight(_ weight: CGFloat) -> some View { layoutValue(key: FaceWeight.self, value: weight) }
}

/// Shares the width by weight, on one line or on lines of `columns`.
private struct FacesLayout: Layout {
    let columns: CGFloat?
    let lineSpacing: CGFloat

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 340
        let lines = lines(of: subviews, width: width)
        return CGSize(width: width, height: lines.map(\.height).reduce(0, +)
            + lineSpacing * CGFloat(max(0, lines.count - 1)))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var top = bounds.minY
        for line in lines(of: subviews, width: bounds.width) {
            var left = bounds.minX
            for item in line.items {
                item.view.place(at: CGPoint(x: left, y: top), proposal: ProposedViewSize(width: item.width, height: nil))
                left += item.width
            }
            top += line.height + lineSpacing
        }
    }

    private struct Line {
        var items: [(view: LayoutSubview, width: CGFloat)]
        var height: CGFloat
    }

    private func lines(of subviews: Subviews, width: CGFloat) -> [Line] {
        // In lines, every face has the same width: only the stack takes its three.
        func weight(_ view: LayoutSubview) -> CGFloat {
            columns == nil ? view[FaceWeight.self] : view[FaceWeight.self].rounded(.down)
        }
        let whole = columns ?? subviews.map(weight).reduce(0, +)
        var rows: [[LayoutSubview]] = [[]]
        var used: CGFloat = 0
        for view in subviews {
            if used + weight(view) > whole + 0.01 {
                rows.append([])
                used = 0
            }
            rows[rows.count - 1].append(view)
            used += weight(view)
        }
        return rows.map { row in
            let items = row.map { (view: $0, width: width * weight($0) / max(whole, 1)) }
            let height = items.map { $0.view.sizeThatFits(ProposedViewSize(width: $0.width, height: nil)).height }.max()
            return Line(items: items, height: height ?? 0)
        }
    }
}
