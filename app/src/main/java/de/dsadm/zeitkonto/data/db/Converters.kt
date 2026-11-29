package de.dsadm.zeitkonto.data.db

import androidx.room.TypeConverter
import java.time.Instant
import java.time.LocalDate

/** Instants als Epoch-Millisekunden (UTC), Datumswerte als ISO-8601-Text (sortierbar). */
class Converters {
    @TypeConverter
    fun instantToLong(value: Instant?): Long? = value?.toEpochMilli()

    @TypeConverter
    fun longToInstant(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)

    @TypeConverter
    fun dateToString(value: LocalDate?): String? = value?.toString()

    @TypeConverter
    fun stringToDate(value: String?): LocalDate? = value?.let(LocalDate::parse)
}
