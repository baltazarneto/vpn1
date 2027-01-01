package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [ServerProfileEntity::class], version = 2, exportSchema = false)
abstract class Mask53Database : RoomDatabase() {
    abstract fun serverProfileDao(): ServerProfileDao

    companion object {
        @Volatile
        private var instance: Mask53Database? = null

        fun getInstance(context: Context): Mask53Database {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    Mask53Database::class.java,
                    "mask53.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
