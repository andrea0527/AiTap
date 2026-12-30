package com.aitap.data.room.typeconverters

import androidx.room.TypeConverter
import com.aitap.data.room.entities.ItemType
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Date
import java.util.UUID
import android.net.Uri

/**
 * TypeConverter per Room.
 *
 * Consente di salvare tipi non nativamente supportati da Room (Date, enum,
 * liste di stringhe, Uri) convertendoli in colonne SQLite compatibili.
 *
 * Righe critiche:
 * - listToJson / jsonToList: serializzano/desserializzano tags e detectedLinks
 *   come JSON per evitare tabelle aggiuntive su campi a cardinalità variabile.
 * - uriToString / stringToUri: gestiscono i path file degli screenshot e foto debug.
 */
class AppTypeConverters {

    @TypeConverter
    fun dateToLong(date: Date?): Long? = date?.time

    @TypeConverter
    fun longToDate(millis: Long?): Date? = millis?.let { Date(it) }

    @TypeConverter
    fun itemTypeToString(type: ItemType?): String? = type?.name

    @TypeConverter
    fun stringToItemType(value: String?): ItemType? =
        value?.let { ItemType.valueOf(it) }

    @TypeConverter
    fun listToJson(list: List<String>?): String? = list?.let { Gson().toJson(it) }

    @TypeConverter
    fun jsonToList(json: String?): List<String>? =
        if (json.isNullOrBlank()) emptyList()
        else Gson().fromJson(json, object : TypeToken<List<String>>() {}.type) as? List<String> ?: emptyList()

    @TypeConverter
    fun uriToString(uri: Uri?): String? = uri?.toString()

    @TypeConverter
    fun stringToUri(str: String?): Uri? = str?.let { Uri.parse(it) }

    @TypeConverter
    fun uuidToString(uuid: UUID?): String? = uuid?.toString()

    @TypeConverter
    fun stringToUuid(value: String?): UUID? = value?.let { UUID.fromString(it) }
}
