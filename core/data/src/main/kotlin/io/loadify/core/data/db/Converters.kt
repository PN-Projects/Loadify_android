package io.loadify.core.data.db

import androidx.room.TypeConverter
import io.loadify.core.model.download.DestinationType
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaKind
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Room converters. Enums are stored by name (readable, stable across reordering). JSON columns
 * decode leniently; a row that cannot be decoded (only possible through external tampering)
 * degrades to a safe default instead of crashing the whole query.
 */
internal class Converters {
    @TypeConverter fun statusToText(value: JobStatus): String = value.name

    @TypeConverter fun textToStatus(value: String): JobStatus =
        JobStatus.entries.firstOrNull { it.name == value } ?: JobStatus.FAILED

    @TypeConverter fun kindToText(value: MediaKind): String = value.name

    @TypeConverter fun textToKind(value: String): MediaKind =
        MediaKind.entries.firstOrNull { it.name == value } ?: MediaKind.VIDEO

    @TypeConverter fun destToText(value: DestinationType): String = value.name

    @TypeConverter fun textToDest(value: String): DestinationType =
        DestinationType.entries.firstOrNull { it.name == value } ?: DestinationType.MEDIASTORE

    @TypeConverter fun selectionToJson(value: FormatSelection): String =
        json.encodeToString(FormatSelection.serializer(), value)

    @TypeConverter fun jsonToSelection(value: String): FormatSelection = try {
        json.decodeFromString(FormatSelection.serializer(), value)
    } catch (e: SerializationException) {
        FormatSelection(kind = MediaKind.VIDEO, qualityLabel = "Best").also { reportCorrupt(e) }
    } catch (e: IllegalArgumentException) {
        FormatSelection(kind = MediaKind.VIDEO, qualityLabel = "Best").also { reportCorrupt(e) }
    }

    @TypeConverter fun listToJson(value: List<String>): String = json.encodeToString(stringList, value)

    @TypeConverter fun jsonToList(value: String): List<String> = try {
        json.decodeFromString(stringList, value)
    } catch (e: SerializationException) {
        emptyList<String>().also { reportCorrupt(e) }
    } catch (e: IllegalArgumentException) {
        emptyList<String>().also { reportCorrupt(e) }
    }

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }
        private val stringList = ListSerializer(String.serializer())

        /** Set by the database module so corrupt rows are logged without coupling converters to DI. */
        @Volatile var corruptRowListener: ((Throwable) -> Unit)? = null

        private fun reportCorrupt(e: Throwable) {
            corruptRowListener?.invoke(e)
        }
    }
}
