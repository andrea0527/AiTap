package com.aitap.data.room

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aitap.data.room.daos.CollectionDao
import com.aitap.data.room.daos.MindItemDao
import com.aitap.data.room.daos.QrDebugPhotoDao
import com.aitap.data.room.daos.TagDao
import com.aitap.data.room.entities.Collection
import com.aitap.data.room.entities.MindItem
import com.aitap.data.room.entities.MindItemCollection
import com.aitap.data.room.entities.MindItemTag
import com.aitap.data.room.entities.QrDebugPhoto
import com.aitap.data.room.entities.Tag
import com.aitap.data.room.typeconverters.AppTypeConverters

/**
 * Database Room dell'app Aitap.
 *
 * Entità gestite:
 * - MindItem: elemento centrale del Mind Space
 * - Tag / Collection: catalogazione
 * - MindItemTag / MindItemCollection: relazioni molti-a-molti
 * - QrDebugPhoto: foto QR conservate per debug (toggle impostazioni)
 *
 * version = 4: aggiunti i campi promemoria proattivo su MindItem.
 * version = 5: raccolte dinamiche (iconKey/description/isDynamic/isPinned/sortOrder)
 * e attributi strutturati/immagine su disco su MindItem, con migrazione non
 * distruttiva 4 → 5.
 */
@Database(
    entities = [
        MindItem::class,
        Tag::class,
        Collection::class,
        MindItemTag::class,
        MindItemCollection::class,
        QrDebugPhoto::class
    ],
    version = 5,
    exportSchema = true
)
@TypeConverters(AppTypeConverters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun mindItemDao(): MindItemDao
    abstract fun tagDao(): TagDao
    abstract fun collectionDao(): CollectionDao
    abstract fun qrDebugPhotoDao(): QrDebugPhotoDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        /** 2 → 3: nuova colonna MindItem.highlights (JSON List<String>). */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE mind_items ADD COLUMN highlights TEXT")
            }
        }

        /** 3 → 4: nuove colonne per i promemoria proattivi su MindItem. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE mind_items ADD COLUMN reminderTitle TEXT")
                db.execSQL("ALTER TABLE mind_items ADD COLUMN reminderAt INTEGER")
                db.execSQL("ALTER TABLE mind_items ADD COLUMN reminderDueAt INTEGER")
                db.execSQL("ALTER TABLE mind_items ADD COLUMN reminderLeadMinutes INTEGER")
                db.execSQL("ALTER TABLE mind_items ADD COLUMN reminderDone INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE mind_items ADD COLUMN reminderNotifiedAt INTEGER")
            }
        }

        /** 4 → 5: raccolte dinamiche e attributi/immagine su MindItem (non distruttiva). */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE collections ADD COLUMN iconKey TEXT")
                db.execSQL("ALTER TABLE collections ADD COLUMN description TEXT")
                db.execSQL("ALTER TABLE collections ADD COLUMN isDynamic INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE collections ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE collections ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE mind_items ADD COLUMN attributesJson TEXT")
                db.execSQL("ALTER TABLE mind_items ADD COLUMN hasImageOnDisk INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "UPDATE mind_items SET hasImageOnDisk = 1 " +
                        "WHERE imagePath IS NOT NULL AND imagePath != ''"
                )
            }
        }

        /**
         * Restituisce l'istanza singleton del database.
         *
         * Costruisce il database con Room.databaseBuilder sul context
         * dell'applicazione. Il nome del file è "aitap_database".
         *
         * Le migrazioni note sono applicate esplicitamente per preservare i dati;
         * fallbackToDestructiveMigration() resta solo come rete di sicurezza per
         * versioni di schema non gestite (app personale in sviluppo).
         */
        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "aitap_database"
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
