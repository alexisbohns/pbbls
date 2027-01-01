package app.pbbls.android.core.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "fr")
class SentenceFormTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `an emotion and a domain have their form, and one unknown to this build its database name`() {
        compose.setContent {
            Column {
                Text(SentenceStrings.form(ReferenceType.EMOTION, "joyful", "Joy"))
                Text(SentenceStrings.form(ReferenceType.DOMAIN, "work", "Work"))
                Text(SentenceStrings.form(ReferenceType.EMOTION, "vertigo", "Vertigo"))
                Text(SentenceStrings.form(ReferenceType.DOMAIN, "pets", "Pets"))
            }
        }
        for (words in listOf("de la joie", "mon travail", "Vertigo", "Pets")) compose.onNodeWithText(words).assertExists()
    }
}
