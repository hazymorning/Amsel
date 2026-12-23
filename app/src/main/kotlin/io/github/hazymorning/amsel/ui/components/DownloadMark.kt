package io.github.hazymorning.amsel.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.model.DownloadMark

val LocalDownloadMarks = staticCompositionLocalOf<State<Map<String, DownloadMark>>> { mutableStateOf(emptyMap()) }

@Composable
fun downloadMark(key: String): DownloadMark? {
    val marks = LocalDownloadMarks.current
    val mark by remember(marks, key) { derivedStateOf { marks.value[key] } }
    return mark
}

@Composable
fun downloadMarkGlyph(key: String): (@Composable () -> Unit)? =
    downloadMark(key)?.let { mark -> { DownloadMarkGlyph(mark) } }

@Composable
fun DownloadMarkGlyph(mark: DownloadMark) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    when (mark) {
        DownloadMark.Done -> AlignedGlyph(
            R.drawable.ic_downloaded,
            tint = MaterialTheme.colorScheme.onSurface,
            size = MarkSize,
            contentDescription = stringResource(R.string.downloaded),
        )

        DownloadMark.Coming -> {
            val coming = stringResource(R.string.download_waiting)
            Spinner(Modifier.semantics { contentDescription = coming }, size = MarkSize, color = tint)
        }
    }
}

private val MarkSize = 14.dp
