import SwiftUI

/// The When step as a chip (record-flow D4): "Today, 21:10 ▾" or "From your
/// photo · Sun 3 Nov ▾", opening the graphical calendar in a sheet. The EXIF
/// seed and its label stay; a user edit always wins.
struct RecordWhenChip: View {
    @Binding var happenedAt: Date
    let source: CaptureFlowModel.WhenSource

    @State private var isPresented = false
    /// The graphical picker's own height, measured, so the sheet fits it.
    @State private var pickerHeight: CGFloat = 420

    /// The sheet's navigation bar and grabber above the picker.
    private static let barAllowance: CGFloat = 72

    private var locale: Locale { SpineStrings.appLocale }

    var body: some View {
        Button { isPresented = true } label: {
            HStack(spacing: Spacing.xs + 2) {
                PbblsGlyphView(source == .photo ? .sparkle : .calendarDay, size: 16, relativeTo: .subheadline,
                               style: AnyShapeStyle(Color.pebbles.onSecondaryContainer))
                Text(verbatim: label)
                    .pebblesFont(.subheadEmphasized)
                    .foregroundStyle(Color.pebbles.onSecondaryContainer)
                    .lineLimit(1)
                Image(systemName: "chevron.down")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(Color.pebbles.onSecondaryContainer)
            }
            .padding(.horizontal, Spacing.md)
            .frame(height: 36)
            .background(Capsule().fill(Color.pebbles.secondaryContainer))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text("When"))
        .accessibilityValue(Text(verbatim: label))
        .sheet(isPresented: $isPresented) {
            NavigationStack {
                ScrollView {
                    DatePicker("When", selection: $happenedAt, displayedComponents: [.date, .hourAndMinute])
                        .datePickerStyle(.graphical)
                        .labelsHidden()
                        .tint(Color.pebbles.primary)
                        .padding(.horizontal, Spacing.lg)
                        .padding(.bottom, Spacing.lg)
                        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { pickerHeight = $0 }
                }
                .scrollBounceBehavior(.basedOnSize)
                .pebblesToolbarTitle("When did it happen?")
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        PebbleToolbarButton("Done") { isPresented = false }
                    }
                }
                .pebblesScreen()
            }
            // The calendar and its time row both fit without a drag (a
            // medium detent cut the time off); large stays for big type.
            .presentationDetents([.height(pickerHeight + Self.barAllowance), .large])
            .presentationDragIndicator(.visible)
            .presentationBackground(Color.pebbles.surface)
        }
    }

    /// Today keeps the time; another day shows the weekday and date.
    private var label: String {
        let calendar = SpineCalendar.current
        let day: String
        if calendar.isDateInToday(happenedAt) {
            day = String(localized: "Today")
        } else if calendar.isDateInYesterday(happenedAt) {
            day = String(localized: "Yesterday")
        } else {
            day = happenedAt.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).locale(locale))
        }
        let time = happenedAt.formatted(.dateTime.hour().minute().locale(locale))
        let when = "\(day), \(time)"
        return source == .photo ? String(localized: "From your photo · \(when)") : when
    }
}
