package com.deang.photoguesser.party

import com.deang.photoguesser.model.FlavorConfig
import kotlinx.serialization.json.Json
import java.io.File

/** Saves the host's roasts & quotes (and whether they're on). */
class FlavorStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): FlavorConfig = runCatching { json.decodeFromString(FlavorConfig.serializer(), file.readText()) }.getOrDefault(FlavorConfig())

    fun save(config: FlavorConfig) { runCatching { file.writeText(json.encodeToString(FlavorConfig.serializer(), config)) } }
}
