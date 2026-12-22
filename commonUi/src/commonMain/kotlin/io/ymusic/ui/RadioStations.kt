package io.ymusic.ui

import io.ymusic.player.PlayableItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** A live station: [url] is its stream, [logo] its square picture. */
data class RadioStation(val id: String, val name: String, val url: String, val logo: String?, val country: String)

/** The stations of one country, in the order the sync server keeps them. */
data class RadioCountry(val code: String, val name: String, val flag: String, val stations: List<RadioStation>)

/**
 * The stations in [json], the sync server's `/v1/radio` answer. The server at [server] manages the list (what is in
 * it, hidden or reordered); the app only shows it. Logo paths are relative to that address.
 */
internal fun parseRadio(json: String, server: String): List<RadioCountry> {
    if (json.isEmpty()) return emptyList()
    val base = server.trim().trimEnd('/')
    return Json.parseToJsonElement(json).jsonObject.objects("countries").map { country ->
        val name = country.text("name").orEmpty()
        RadioCountry(
            code = country.text("code").orEmpty(),
            name = name,
            flag = country.text("flag").orEmpty(),
            stations = country.objects("stations").mapNotNull { station ->
                val url = station.text("url") ?: return@mapNotNull null
                RadioStation(
                    id = station.text("id") ?: url,
                    name = station.text("name").orEmpty(),
                    url = url,
                    logo = station.text("logo")?.let { if (it.startsWith('/')) base + it else it },
                    country = name,
                )
            },
        )
    }.filter { it.stations.isNotEmpty() }
}

fun RadioStation.toPlayable() = PlayableItem.LocalMedia(
    uri = url,
    title = name,
    artist = country,
    thumbnailUrl = logo,
    stationId = id,
)

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.ifEmpty { null }

private fun JsonObject.objects(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
