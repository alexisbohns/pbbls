package app.pbbls.android.core.data.cloth

import android.content.Context
import android.os.Process
import app.pbbls.android.core.common.cloth.ClothMaterial
import app.pbbls.android.core.data.stones.BuildMarks
import app.pbbls.android.core.data.stones.ProcessEnds
import app.pbbls.android.core.data.stones.SystemProcessEnds
import app.pbbls.android.core.data.stones.driverFolderName
import java.io.File

private const val TAG = "cloth"

/** Of the marks' folder, apart from the stones': each removes what it does not know in its own. */
private const val DIRECTORY = "cloth-builds"

/** The stones' guard against a driver that crashes while it builds, for the cloth's shaders, which are as heavy. */
internal class ClothBuildMarks(
    root: File,
    driver: String,
    processEnds: ProcessEnds,
    pid: Int = Process.myPid(),
    now: () -> Long = System::currentTimeMillis,
) : BuildMarks<ClothMaterial>(root, driver, processEnds, ClothMaterial.entries, ClothMaterial::slug, TAG, "cloth", pid, now) {
    /** The cloth's own version is in the name, as the driver's folder only knows the stones'. */
    constructor(context: Context, renderer: String, version: String) :
        this(
            File(context.noBackupFilesDir, DIRECTORY),
            "$CLOTH_PICTURE_VERSION-${driverFolderName(renderer, version)}",
            SystemProcessEnds(context, TAG, "a cloth's"),
        )
}
