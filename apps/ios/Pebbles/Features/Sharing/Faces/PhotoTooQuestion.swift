import SwiftUI

/// "The photo too?" under the faces (F9): two answers the first time, none of
/// them picked, then a switch on the usual one.
struct PhotoTooQuestion: View {
    let answer: PhotoAnswer

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: Spacing.sm) {
                question
                Spacer(minLength: Spacing.sm)
                control
            }
            VStack(alignment: .leading, spacing: Spacing.sm) {
                question
                control
            }
        }
        .frame(minHeight: 44)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(Text("The photo too?"))
    }

    private var question: some View {
        Text("The photo too?")
            .pebblesFont(.subhead)
            .foregroundStyle(Color.pebbles.onSurface)
    }

    @ViewBuilder
    private var control: some View {
        if answer.isLoading {
            ProgressView()
        } else if answer.mustPick {
            HStack(spacing: Spacing.sm) {
                pill("Yes", value: true)
                pill("No", value: false)
            }
        } else {
            Toggle("The photo too?", isOn: Binding(get: { answer.value ?? false }, set: { answer.pick($0) }))
                .labelsHidden()
                .tint(Color.pebbles.primary)
        }
    }

    private func pill(_ label: LocalizedStringKey, value: Bool) -> some View {
        let isPicked = answer.value == value
        return Button {
            TapHaptics.play(.selection)
            answer.pick(value)
        } label: {
            Text(label)
                .pebblesFont(.subheadEmphasized)
                .foregroundStyle(isPicked ? Color.pebbles.onPrimary : Color.pebbles.onSurface)
                .padding(.horizontal, Spacing.lg)
                .frame(minWidth: 62, minHeight: 44)
                .background(Capsule().fill(isPicked ? Color.pebbles.primary : Color.pebbles.surfaceContainerLowest))
                .overlay(Capsule().strokeBorder(isPicked ? Color.pebbles.primary : Color.pebbles.outlineVariant))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isPicked ? .isSelected : [])
    }
}
