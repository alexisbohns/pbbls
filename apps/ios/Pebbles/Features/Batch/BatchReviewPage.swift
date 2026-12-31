import SwiftUI

/// The board (F6): the photos picked, by day, and one button that keeps them
/// all for their owner. They stay in place while they go.
struct BatchReviewPage: View {
    let model: BatchModel
    let onBack: () -> Void

    private var isKeeping: Bool { model.phase == .keeping }
    private var count: Int { model.items.count }

    var body: some View {
        VStack(spacing: 0) {
            RecordPageBar(title: "\(count) moments", leading: .back, action: onBack)
            ScrollView { board }
                .scrollBounceBehavior(.basedOnSize)
            RecordBottomBar { bar }
        }
        .onChange(of: BatchRules.announcedKept(model.keptCount, of: count)) { _, kept in
            guard isKeeping else { return }
            AccessibilityNotification.Announcement(String(localized: "\(kept) of \(count) kept")).post()
        }
    }

    private var board: some View {
        VStack(alignment: .leading, spacing: Spacing.lg) {
            if model.left > 0 {
                Text("20 photos at a time: \(model.left) were left out.")
                    .pebblesFont(.subhead)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
            }
            if model.isRead {
                ForEach(BatchRules.byDay(model.items, calendar: SpineCalendar.current)) { day in
                    VStack(alignment: .leading, spacing: Spacing.sm) {
                        Text(verbatim: BatchWhen.day(day.day))
                            .pebblesFont(.metaEmphasized)
                            .foregroundStyle(Color.pebbles.onSurfaceVariant)
                            .accessibilityAddTraits(.isHeader)
                        grid(day.items)
                    }
                }
            } else {
                grid(model.items)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, Spacing.lg)
        .padding(.top, Spacing.xs)
        .padding(.bottom, Spacing.lg)
    }

    private func grid(_ items: [BatchItem]) -> some View {
        BatchGrid {
            ForEach(items) { item in
                VStack(alignment: .leading, spacing: Spacing.xs) {
                    BatchTile(image: model.thumbs[item.id], isFaded: isKeeping && item.state != .kept) {
                        BatchTileMark(state: item.state)
                    }
                    // Its line is there before the date is read.
                    Text(verbatim: model.isRead ? caption(item) : " ")
                        .spineType(.batchTime)
                        .foregroundStyle(Color.pebbles.onSurface)
                }
                .accessibilityElement(children: .combine)
                .accessibilityLabel(Text("Photo"))
                .accessibilityValue(Text(verbatim: model.isRead ? caption(item) : ""))
            }
        }
    }

    private func caption(_ item: BatchItem) -> String {
        item.isFromPhoto ? BatchWhen.time(item.happenedAt) : String(localized: "now")
    }

    private var bar: some View {
        VStack(spacing: Spacing.md) {
            BatchLockLine(text: "Secret by default at this step")
            Button { Task { await model.keepAll() } } label: {
                Text(isKeeping ? progress : keep)
                    .monospacedDigit()
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, Spacing.md)
            }
            // Reading the dates first.
            .buttonStyle(PebblesPrimaryButtonStyle(isLoading: !model.isRead))
            .accessibilityLabel(Text(isKeeping ? progress : keep))
            .disabled(!model.isRead)
            // Not disabled while the photos go: it says how many are kept.
            .opacity(isKeeping ? 0.8 : 1)
            .allowsHitTesting(!isKeeping)
        }
    }

    private var keep: LocalizedStringResource { "Keep all \(count) for me" }
    private var progress: LocalizedStringResource { "\(model.keptCount) of \(count) kept" }
}

// MARK: - What the pages of a batch share

/// Three to a row, two at the largest text.
struct BatchGrid<Content: View>: View {
    @ViewBuilder let content: () -> Content
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let column = GridItem(.flexible(), spacing: Spacing.sm + 2, alignment: .top)
        LazyVGrid(columns: Array(repeating: column, count: typeSize.isAccessibilitySize ? 2 : 3),
                  alignment: .leading, spacing: Spacing.md, content: content)
    }
}

/// One photo of the batch, plain when it could not be read.
struct BatchTile<Mark: View>: View {
    let image: UIImage?
    var isFaded = false
    @ViewBuilder let mark: () -> Mark

    var body: some View {
        Color.pebbles.surfaceContainerHigh
            .aspectRatio(6 / 5, contentMode: .fit)
            .overlay { if let image { Image(uiImage: image).resizable().scaledToFill() } }
            .opacity(isFaded ? 0.4 : 1)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(content: mark)
            .contentShape(Rectangle())
            .accessibilityHidden(true)
    }
}

/// On its way, or kept.
struct BatchTileMark: View {
    let state: BatchItem.State

    var body: some View {
        switch state {
        case .sending:
            ProgressView()
                .tint(Color.pebbles.onSurface)
                .padding(Spacing.xs + 2)
                .background(Circle().fill(Color.pebbles.surfaceContainerLowest.opacity(0.85)))
        case .kept:
            PbblsGlyphView(.checkmark, size: 16, style: AnyShapeStyle(Color.pebbles.onSurface))
                .padding(Spacing.xs)
                .background(Circle().fill(Color.pebbles.surfaceContainerLowest.opacity(0.9)))
                .padding(Spacing.xs + 2)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
        case .waiting, .failed:
            EmptyView()
        }
    }
}

/// Who sees the moments of a batch: their owner alone.
struct BatchLockLine: View {
    let text: LocalizedStringResource

    var body: some View {
        HStack(spacing: Spacing.md) {
            PbblsGlyphView(.lock, size: 20, relativeTo: .subheadline, style: AnyShapeStyle(Color.pebbles.primary))
            Text(text)
                .pebblesFont(.subhead)
                .foregroundStyle(Color.pebbles.onSurface)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

/// How a batch says when: a day of the board, the time under a photo, both on
/// the photo being named.
enum BatchWhen {
    static func time(_ date: Date) -> String {
        date.formatted(.dateTime.hour().minute().locale(SpineStrings.dateLocale))
    }

    static func day(_ date: Date) -> String {
        let style = Date.FormatStyle.dateTime.weekday(.wide).day().month(.wide).locale(SpineStrings.dateLocale)
        let isThisYear = SpineCalendar.current.isDate(date, equalTo: .now, toGranularity: .year)
        return date.formatted(isThisYear ? style : style.year())
    }

    static func dayAndTime(_ date: Date) -> String {
        let day = date.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).year()
            .locale(SpineStrings.dateLocale))
        return "\(day.prefix(1).localizedUppercase)\(day.dropFirst()) · \(time(date))"
    }
}

extension SpineType.Style {
    /// The time under a photo, in the hand of an object's dates.
    static let batchTime = Self(size: 13, weight: 400, scaling: .text(.footnote), face: .mono)
    static let batchFailed = Self(size: 13, weight: 700, scaling: .text(.footnote), face: .mono)
    /// A name under its photo, and the one being written on the card.
    static let batchName = Self(size: 20, weight: 600, scaling: .text(.title3), face: .caveat)
    static let batchNameInput = Self(size: 28, weight: 600, scaling: .text(.title), face: .caveat)
    static let batchNote = Self(size: 18, weight: 400, features: [.lining], scaling: .text(.body))
}
