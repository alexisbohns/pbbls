import SwiftUI

/// Why an answer to a question about someone noted did not go through.
struct PeopleQuestionError: View {
    let text: String

    var body: some View {
        Text(verbatim: text)
            .pebblesFont(.subhead)
            .foregroundStyle(Color.pebbles.error)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}
