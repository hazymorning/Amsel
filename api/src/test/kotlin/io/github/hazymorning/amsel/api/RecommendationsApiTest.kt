package io.github.hazymorning.amsel.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationsApiTest {
    private fun recorded(name: String) = fixture("2.11", name)["response"]!!.jsonObject["result"] as JsonArray

    // As the Tidal provider names a row: its instance id, and the account after the title when there are two.
    private val mixes = JsonObject(
        (recorded("music_recommendations").first() as JsonObject) + mapOf(
            "provider" to JsonPrimitive("tidal--Hx7kQ2"),
            "item_id" to JsonPrimitive("custom_mixes_1"),
            "name" to JsonPrimitive("Custom mixes (amsel-test)"),
        ),
    )

    @Test fun `the rows leave out the library's and the smart playlist plugin's`() = withFakeApi("2.11", { _, _ ->
        listOf(FakeMaServer.result(JsonArray(recorded("music_recommendations") + mixes)))
    }) { api, _ ->
        val rows = api.recommendationRows()
        assertEquals(listOf(RecommendationRow("tidal--Hx7kQ2", "custom_mixes_1", "Custom mixes (amsel-test)")), rows)
        assertEquals("tidal--Hx7kQ2/custom_mixes_1", rows.single().key)
    }

    @Test fun `a row carries the name its service goes by`() = withFakeApi("2.11", { command, _ ->
        val tidal = JsonObject(
            mapOf(
                "domain" to JsonPrimitive("tidal"),
                "instance_id" to JsonPrimitive("tidal--Hx7kQ2"),
                "name" to JsonPrimitive("Tidal"),
                "type" to JsonPrimitive("music"),
            ),
        )
        when (command) {
            "providers" -> listOf(FakeMaServer.result(JsonArray(listOf(tidal))))
            else -> listOf(FakeMaServer.result(JsonArray(listOf(mixes))))
        }
    }) { api, _ ->
        assertEquals("Tidal", api.recommendationRows().single().serviceName)
    }

    @Test fun `Audiobookshelf's Continue listening is the one row of what is in progress`() {
        // As 2.10.9 and 2.11.0b7 name it, under an instance id of the domain and eight letters, or the domain alone.
        assertTrue(RecommendationRow("audiobookshelf--GYw84cJR", "continue-listening", "In progress").inProgress)
        assertTrue(RecommendationRow("audiobookshelf", "continue-listening", "In progress").inProgress)
        assertFalse(RecommendationRow("audiobookshelf--GYw84cJR", "recently-added", "Recently added").inProgress)
        assertFalse(RecommendationRow("tidal--Hx7kQ2", "continue-listening", "Continue listening").inProgress)
        assertFalse(RecommendationRow("audiobookshelf_x--GYw84cJR", "continue-listening", "In progress").inProgress)
    }

    @Test fun `a row's items are asked of its service, without folders`() = withFakeApi("2.11", { _, _ ->
        // A row is a folder itself, and some rows list folders.
        listOf(FakeMaServer.result(JsonArray(recorded("music_recommendations_items__smart_playlists") + mixes)))
    }) { api, fake ->
        val items = api.recommendationItems("smart_playlist", "smart_playlists")
        assertEquals(listOf("Indie Mix"), items.map { it.name })
        assertEquals("playlist", items.single().mediaType)
        assertNotNull(items.single().cover?.proxyId)
        val args = fake.args("music/recommendations/items")
        assertEquals("smart_playlist", args["provider"]!!.jsonPrimitive.content)
        assertEquals("smart_playlists", args["item_id"]!!.jsonPrimitive.content)
    }
}
