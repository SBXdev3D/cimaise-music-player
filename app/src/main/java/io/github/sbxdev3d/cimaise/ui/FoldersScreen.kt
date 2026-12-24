package io.github.sbxdev3d.cimaise.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Folder

/** Every folder is included until it is turned off, so new ones are not missed. */
@Composable
fun FoldersScreen(
    folders: List<Folder>,
    excluded: Set<String>,
    onInclude: (folder: String, included: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ScreenHeader(stringResource(R.string.folders), onBack) }
        items(folders, key = { it.name }) { folder ->
            val included = folder.name !in excluded
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(included, role = Role.Checkbox) { onInclude(folder.name, it) }
                    .padding(horizontal = ScreenMargin)
                    .heightIn(min = 60.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    OneLine(folderName(folder.name))
                    SmallLine(pluralStringResource(R.plurals.track_count, folder.trackCount, folder.trackCount))
                }
                if (included) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(22.dp))
                } else {
                    Spacer(Modifier.size(22.dp))
                }
            }
            HorizontalDivider(
                Modifier.padding(horizontal = ScreenMargin),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

@Composable
fun folderName(name: String): String = name.ifEmpty { stringResource(R.string.outside_folders) }
