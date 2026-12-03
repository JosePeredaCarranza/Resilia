package com.resilia.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.resilia.app.data.local.dao.MessageDao
import com.resilia.app.data.local.dao.IntegrationDao
import com.resilia.app.data.local.dao.CommunityAlertDao
import com.resilia.app.data.local.entity.CommunityAlertEntity
import com.resilia.app.data.local.entity.PendingPeerDelivery
import com.resilia.app.data.local.entity.SyncAttempt
import com.resilia.app.data.local.entity.SyncState
import com.resilia.app.data.local.entity.MessageEntity
import com.resilia.app.data.local.entity.ReceiptEventEntity
import com.resilia.app.data.local.entity.MessageRevision

@Database(
    entities = [
        MessageEntity::class,
        ReceiptEventEntity::class,
        PendingPeerDelivery::class, SyncAttempt::class, SyncState::class,
        CommunityAlertEntity::class, MessageRevision::class,
    ],
    version = 6,
    exportSchema = false
)
abstract class ResiliaDatabase : RoomDatabase() {

    abstract fun messageDao(): MessageDao
    abstract fun integrationDao(): IntegrationDao
    abstract fun communityAlertDao(): CommunityAlertDao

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
                ).addMigrations(DatabaseMigrations.FROM_1_TO_2, DatabaseMigrations.FROM_2_TO_3,
                    DatabaseMigrations.FROM_3_TO_4, DatabaseMigrations.FROM_4_TO_5, DatabaseMigrations.FROM_5_TO_6)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) = DatabaseMigrations.installMessageRevision(db)
                    })
                    .build().also { instance = it }
            }
        }
    }
}
