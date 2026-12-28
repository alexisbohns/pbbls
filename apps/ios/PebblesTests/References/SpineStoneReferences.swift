import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1130 D2a: the nine Spine stones and the blank one, in their rings and
    /// halo, at rest and half a second into a press; and one stone under six
    /// seeds. Paper and Night, English (no text). Android: LitStoneGallery*,
    /// LitStoneSeeds* (`apps/android/app/src/screenshotTest/.../LitStoneScreenshots.kt`).
    @Suite("Spine stone references")
    @MainActor
    struct SpineStoneReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func gallery(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(SpineStoneGallery(), named: "gallery",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        /// Half a second in: the rings swollen, the sweep band crossing, the spark
        /// past its peak and two waves out; the dip is over (pinned in StoneMotionTests).
        @Test(arguments: ReferenceScheme.allCases)
        func midPress(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(SpineStoneGallery(frozenAt: 0.5), named: "midPress",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func seeds(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(SpineStoneGallery(seeds: true), named: "seeds",
                                                     config: ReferenceConfig(scheme: scheme))
        }
    }
}
