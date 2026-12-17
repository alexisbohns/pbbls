import Testing

/// Root of every reference-render suite, so a run can take them alone
/// (`-only-testing:PebblesTests/References`). Skipped unless the process sees
/// `PBBLS_RECORD_REFERENCES=1`: the renders are an on-demand tool, not a gate
/// (see `ReferenceImage`). Serialised: `ImageRenderer` work runs on the main
/// actor anyway, and one render at a time keeps Metal quiet.
@Suite(.serialized, .enabled(if: ReferenceImage.isRecording, "renders run on demand: PBBLS_RECORD_REFERENCES=1"))
struct References {}
