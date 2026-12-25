package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ConversionRecord::class],
    version = 1,
    exportSchema = false,
)
abstract class PrismDatabase : RoomDatabase() {
    abstract fun conversionDao(): ConversionDao

    companion object {
        @Volatile
        private var instance: PrismDatabase? = null

        fun getInstance(context: Context): PrismDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PrismDatabase::class.java,
                    "prism_hdr.db",
                ).build().also { instance = it }
            }
    }
}
