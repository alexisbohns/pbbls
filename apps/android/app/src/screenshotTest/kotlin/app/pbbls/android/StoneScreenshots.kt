package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.ui.render.BlankStone
import com.android.tools.screenshot.PreviewTest

/** The blank stone (R4) of an uncompleted moment. */
@PreviewTest
@Preview(showBackground = true)
@Preview(name = "dark", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun Stone_Blank() {
    PebblesTheme { BlankStone(modifier = Modifier.padding(16.dp).size(96.dp)) }
}
