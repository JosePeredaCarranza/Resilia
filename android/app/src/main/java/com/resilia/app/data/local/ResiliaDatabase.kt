package com.resilia.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.resilia.app.data.local.dao.MessageDao
import com.resilia.app.data.local.dao.IntegrationDao
import com.resilia.app.data.local.entity.PendingPeerDelivery
import com.resilia.app.data.local.entity.SyncAttempt
import com.resilia.app.data.local.entity.SyncState
import com.resilia.app.data.local.entity.MessageEntity
import com.resilia.app.data.local.entity.ReceiptEventEntity

@Database(
    entities = [
        MessageEntity::class,
        ReceiptEventEntity::class,
        PendingPeerDelivery::class, SyncAttempt::class, SyncState::class,
    ],
    version = 2,
    exportSchema = false
)
abstract class ResiliaDatabase : RoomDatabase() {

    abstract fun messageDao(): MessageDao
    abstract fun integrationDao(): IntegrationDao

    companion object {
        private const val DATABASE_NAME = "resilia_messages.db"

        @Volatile
        private var instance: ResiliaDatabase? = null

        fun getInstance(context: Context): ResiliaDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ResiliaDatabase::class.java,
                    DATABASE_NAME
                ).addMigrations(DatabaseMigrations.FROM_1_TO_2).build().also { instance = it }
            }
        }
    }
}
