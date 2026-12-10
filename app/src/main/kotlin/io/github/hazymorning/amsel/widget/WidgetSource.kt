package io.github.hazymorning.amsel.widget

import kotlinx.coroutines.flow.Flow

interface WidgetSource {
    /** For the speaker Amsel plays on; null while not known, before the speakers are first listed. */
    val content: Flow<WidgetContent?>

    fun contentOf(id: String): Flow<WidgetContent?>

    /** Failed commands from anywhere in Amsel, as (speaker id, message). */
    val failures: Flow<Pair<String, String>>
}
