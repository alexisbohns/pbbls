package app.pbbls.android.features.path.create

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.model.PebbleCollection

/** The pebble's collections, all of [names], and a menu where one pick takes their place (null is none). */
@Composable
internal fun CollectionRow(
    names: List<String>,
    collections: List<PebbleCollection>,
    enabled: Boolean,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    @Composable
    fun Choice(
        name: String,
        id: String?,
    ) = DropdownMenuItem(
        text = { Text(name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface) },
        onClick = {
            onSelect(id)
            expanded = false
        },
    )
    Box(modifier) {
        FormRow(
            leading = {
                PbblsGlyphImage(
                    glyph = PbblsGlyph.COLLECTION,
                    size = PbblsGlyphSize.TILE,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            label = stringResource(R.string.create_collection_label),
            value = names.joinToString().ifEmpty { stringResource(R.string.create_none) },
            onClick = { expanded = true },
            enabled = enabled,
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Choice(stringResource(R.string.create_none), id = null)
            collections.forEach { Choice(it.name, it.id) }
        }
    }
}
