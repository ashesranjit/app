package com.my.app1

import androidx.room.TypeConverter
import java.util.UUID

class Converters {
    companion object {
        @TypeConverter
        @JvmStatic
        fun fromUUID(uuid: UUID): String { // For non-nullable Medicine.id
            return uuid.toString()
        }

        @TypeConverter
        @JvmStatic
        fun toUUID(uuidString: String): UUID { // For non-nullable Medicine.id
            return UUID.fromString(uuidString)
        }

        @TypeConverter
        @JvmStatic
        fun fromListString(list: List<String>): String { // For non-nullable Medicine.alarmTimes
            return list.joinToString(",")
        }

        @TypeConverter
        @JvmStatic
        fun toListString(value: String): List<String> { // For non-nullable Medicine.alarmTimes
            return if (value.isEmpty()) emptyList() else value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }

        // --- New Converters for Set<Int>? (alarmDays) ---
        @TypeConverter
        @JvmStatic
        fun fromIntSetToString(days: Set<Int>?): String? {
            return days?.joinToString(",")
        }

        @TypeConverter
        @JvmStatic
        fun fromStringToIntSet(daysString: String?): Set<Int>? {
            // Ensure to handle empty or null strings gracefully.
            // Split, convert to Int, filter out nulls (if any part is not a valid Int), then convert to Set.
            return daysString?.takeIf { it.isNotBlank() }?.split(',')?.mapNotNull { it.toIntOrNull() }?.toSet()
        }
        // --- End of New Converters ---
    }
}
