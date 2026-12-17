package app.pbbls.android.core.data.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Whether a voice can be recorded here, behind an interface so a test decides. Asking for it is the screen's. */
interface VoiceMicrophone {
    /** Some tablets and Chromebooks have none; nothing offers to record there. */
    val exists: Boolean

    /** Read at each use: the answer changes in the system's settings, behind the app. */
    val isAllowed: Boolean
}

@Singleton
class SystemVoiceMicrophone
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : VoiceMicrophone {
        override val exists: Boolean get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

        override val isAllowed: Boolean
            get() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
