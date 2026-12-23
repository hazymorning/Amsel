package io.github.hazymorning.amsel.widget

import io.github.hazymorning.amsel.data.readJson
import io.github.hazymorning.amsel.data.replaceText
import io.github.hazymorning.amsel.data.unlessStorageFull
import io.github.hazymorning.amsel.data.writeJson
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

class WidgetStore(private val dir: File) {
    private val setupsFile = File(dir, "setups.json")
    private val contentsFile = File(dir, "looks.json")
    private val styleFile = File(dir, "style.css")

    /** Written by Amsel 2026.11.50, with cover.png and thumbs/: read once, then deleted. */
    private val earlierContentFile = File(dir, "look.json")

    private val lock = Mutex()

    suspend fun setup(id: Int): WidgetSetup? = onDisk { readSetups()[id] }

    suspend fun setSetup(id: Int, setup: WidgetSetup): Unit = onDisk { save(readSetups() + (id to setup)) }

    suspend fun forget(ids: Collection<Int>): Unit = onDisk { save(readSetups() - ids.toSet()) }

    suspend fun contents(): Map<String, WidgetContent> = onDisk {
        contentsFile.readJson(Contents)
            ?: earlierContentFile.readJson(WidgetContent.serializer())?.let { mapOf(AMSELS to it) }
            ?: emptyMap()
    }

    suspend fun setContents(contents: Map<String, WidgetContent>): Unit = onDisk {
        unlessStorageFull { contentsFile.writeJson(Contents, contents) }
        forgetEarlier()
    }

    suspend fun forgetContents(): Unit = onDisk {
        contentsFile.delete()
        forgetEarlier()
    }

    suspend fun css(): String = onDisk {
        try {
            styleFile.readText()
        } catch (e: IOException) {
            ""
        }
    }

    suspend fun setCss(text: String): Unit = onDisk {
        if (text.isEmpty()) styleFile.delete() else unlessStorageFull { styleFile.replaceText(text) }
    }

    private suspend fun <T> onDisk(work: () -> T): T = lock.withLock { withContext(Dispatchers.IO) { work() } }

    private fun forgetEarlier() {
        earlierContentFile.delete()
        File(dir, "cover.png").delete()
        File(dir, "thumbs").deleteRecursively()
    }

    private fun readSetups(): Map<Int, WidgetSetup> =
        setupsFile.readJson(Widgets).orEmpty().associate { stored -> stored.id to stored.setup() }

    private fun save(all: Map<Int, WidgetSetup>) = unlessStorageFull {
        val stored = all.map { (id, setup) ->
            StoredWidget(
                id,
                setup.slots.map { StoredSlot(it.button.id, it.item) },
                setup.style.id,
                setup.speaker,
                setup.cells.id,
                setup.words.id,
                setup.showsWords,
            )
        }
        setupsFile.writeJson(Widgets, stored)
    }

    companion object {
        const val AMSELS = ""

        private val Contents = MapSerializer(String.serializer(), WidgetContent.serializer())

        private val Widgets = ListSerializer(StoredWidget.serializer())
    }
}

@Serializable
private data class StoredWidget(
    val id: Int,
    val slots: List<StoredSlot>,
    val style: String? = null,
    val speaker: String? = null,
    val cells: String? = null,
    val words: String? = null,
    val showsWords: Boolean = true,
) {
    /**
     * The default saved before 2026.11.56 becomes [DefaultSlots]: in its order [standing] would drop previous and next
     * first.
     */
    fun setup(): WidgetSetup = WidgetSetup(
        style = WidgetStyle.of(style),
        speaker = speaker,
        cells = WidgetCells.of(cells),
        words = WidgetWordsPosition.of(words),
        showsWords = showsWords,
        slots = if (slots.map { it.button } == EarlierDefault) {
            DefaultSlots
        } else {
            slots.take(MAX_BUTTONS).mapNotNull { stored ->
                val button = WidgetButton.of(stored.button) ?: return@mapNotNull null
                if (button == WidgetButton.PlayItem && stored.item == null) null else WidgetSlot(button, stored.item)
            }
        },
    )
}

private val EarlierDefault = listOf("previous", "play", "next", "favourite", "shuffle")

@Serializable
private data class StoredSlot(val button: String, val item: WidgetItem? = null)
