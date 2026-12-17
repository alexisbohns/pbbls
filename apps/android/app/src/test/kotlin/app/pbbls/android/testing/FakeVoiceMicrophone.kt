package app.pbbls.android.testing

import app.pbbls.android.core.data.voice.VoiceMicrophone

/** A phone's microphone and its permission, allowed unless the test says otherwise. */
class FakeVoiceMicrophone(
    override var exists: Boolean = true,
    override var isAllowed: Boolean = true,
) : VoiceMicrophone
