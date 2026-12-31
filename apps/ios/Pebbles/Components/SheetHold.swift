import SwiftUI
import UIKit

extension View {
    /// While `isHeld`, a sheet pulled down stays up and calls `onPull`: SwiftUI holds it, but does not
    /// say that it was pulled.
    func holdsSheet(_ isHeld: Bool, onPull: @escaping () -> Void) -> some View {
        interactiveDismissDisabled(isHeld)
            .background(SheetPullReader(onPull: onPull))
    }
}

private struct SheetPullReader: UIViewControllerRepresentable {
    let onPull: () -> Void

    func makeUIViewController(context: Context) -> Reader { Reader() }

    func updateUIViewController(_ reader: Reader, context: Context) {
        reader.listener.onPull = onPull
        reader.listen()
    }

    final class Reader: UIViewController {
        let listener = SheetPullListener()

        override func viewIsAppearing(_ animated: Bool) {
            super.viewIsAppearing(animated)
            listen()
        }

        /// SwiftUI may put its own delegate back: asked again at each update.
        func listen() {
            var root: UIViewController = self
            while let parent = root.parent { root = parent }
            guard root.presentingViewController != nil, let sheet = root.presentationController,
                  sheet.delegate !== listener else { return }
            listener.next = sheet.delegate
            sheet.delegate = listener
        }
    }
}

/// Stands before SwiftUI's own delegate, which still gets everything.
final class SheetPullListener: NSObject, UIAdaptivePresentationControllerDelegate {
    var onPull: () -> Void = {}
    weak var next: UIAdaptivePresentationControllerDelegate?

    /// Called only for a sheet that is held.
    func presentationControllerDidAttemptToDismiss(_ controller: UIPresentationController) {
        next?.presentationControllerDidAttemptToDismiss?(controller)
        onPull()
    }

    override func responds(to selector: Selector!) -> Bool {
        super.responds(to: selector) || next?.responds(to: selector) == true
    }

    override func forwardingTarget(for selector: Selector!) -> Any? {
        next?.responds(to: selector) == true ? next : super.forwardingTarget(for: selector)
    }
}
