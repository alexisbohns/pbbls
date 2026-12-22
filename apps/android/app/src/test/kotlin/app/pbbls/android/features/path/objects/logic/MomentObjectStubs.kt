package app.pbbls.android.features.path.objects.logic

/** Stub models for the registry's tests: iOS's `PhotoStub`, `WordsStub` and `BareStub`. */
internal object MomentObjectStubs {
    val PHOTO_STUB =
        MomentObjectSpec(
            "test-photo",
            0,
            MomentObjectNeeds(PhotoNeed.REQUIRED, words = false, voice = false),
            setOf(ObjectGrain.KRAFT),
        )
    val WORDS_STUB = MomentObjectSpec("test-words", 0, MomentObjectNeeds(PhotoNeed.EITHER, words = true, voice = false))
    val BARE_STUB = MomentObjectSpec("test-bare", 0, MomentObjectNeeds(PhotoNeed.EITHER, words = false, voice = false))

    val registry: List<MomentObjectSpec> = listOf(MomentObjects.CLASSIC, PHOTO_STUB, WORDS_STUB, BARE_STUB)
}
