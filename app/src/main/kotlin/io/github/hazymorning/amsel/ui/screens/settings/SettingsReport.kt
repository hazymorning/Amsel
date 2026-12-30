package io.github.hazymorning.amsel.ui.screens.settings

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.ReportController
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.LocalAppActions
import io.github.hazymorning.amsel.ui.components.SheetQuestion

@Composable
internal fun ReportSheetContent(onShare: () -> Unit, onSave: () -> Unit) = SheetQuestion(
    title = stringResource(R.string.report),
    question = stringResource(R.string.report_question),
    primary = stringResource(R.string.report_share),
    onPrimary = onShare,
    secondary = stringResource(R.string.report_save),
    onSecondary = onSave,
)

/** The person picks the place, and is then led to GitHub, where the log belongs to a report. */
@Composable
internal fun rememberSaveLog(): () -> Unit {
    val graph = LocalContext.current.graph
    val actions = LocalAppActions.current
    val place = rememberLauncherForActivityResult(CreateDocument(ReportController.TYPE)) { to ->
        if (to != null) graph.report.save(to) { actions.openLink(REPORT_URL) }
    }
    return {
        try {
            place.launch(graph.report.fileName)
        } catch (e: ActivityNotFoundException) {
            graph.messages.show(R.string.report_not_saved)
        }
    }
}

private const val REPORT_URL = "https://github.com/hazymorning/Amsel/issues/new?template=problem.yml"
