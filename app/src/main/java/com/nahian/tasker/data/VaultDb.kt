package com.nahian.tasker.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

// The vault has its own database file. Fields ending in "Enc" hold AES-GCM ciphertext.

@Entity(tableName = "secret")
data class Secret(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val usernameEnc: String = "",
    val passwordEnc: String = "",
    val url: String = "",
    val notesEnc: String = "",
    val category: String = "",
    val updatedAt: Long = 0,
)

@Entity(tableName = "doc")
data class Doc(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val mime: String,
    val fileName: String,      // encrypted file inside the app's private "vault" folder
    val category: String = "",
    val size: Long = 0,
    val addedAt: Long = 0,
    val sectionId: Long? = null, // the "My info" section it is attached to; null = loose file
)

/** A folder in "My info". Sections can hold subsections to any depth (parentId = null is the top level). */
@Entity(tableName = "info_section")
data class InfoSection(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val parentId: Long? = null,
    val name: String,
    val sort: Int = 0,
    val createdAt: Long = 0,
)

/** One line of information inside a section, e.g. "Account number" = (encrypted value). */
@Entity(tableName = "info_field")
data class InfoField(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sectionId: Long,
    val label: String,
    val valueEnc: String = "",
    val hidden: Boolean = false,    // shown as dots until "Show" is pressed
    val multiline: Boolean = false, // long text such as a full address
    val sort: Int = 0,
)

@Dao
interface VaultDao {
    @Insert suspend fun insertSecret(s: Secret): Long
    @Update suspend fun updateSecret(s: Secret)
    @Delete suspend fun deleteSecret(s: Secret)
    @Query("SELECT * FROM secret WHERE id = :id") suspend fun getSecret(id: Long): Secret?
    @Query("SELECT * FROM secret ORDER BY title COLLATE NOCASE") fun flowSecrets(): Flow<List<Secret>>

    @Insert suspend fun insertDoc(d: Doc): Long
    @Update suspend fun updateDoc(d: Doc)
    @Delete suspend fun deleteDoc(d: Doc)
    @Query("SELECT * FROM doc ORDER BY addedAt DESC") fun flowDocs(): Flow<List<Doc>>
    @Query("SELECT * FROM doc WHERE sectionId = :sectionId ORDER BY addedAt") fun flowDocsIn(sectionId: Long): Flow<List<Doc>>
    @Query("UPDATE doc SET sectionId = NULL WHERE sectionId IN (:sectionIds)") suspend fun detachDocs(sectionIds: List<Long>)

    // ---- My info ----
    @Insert suspend fun insertSection(s: InfoSection): Long
    @Update suspend fun updateSection(s: InfoSection)
    @Query("SELECT * FROM info_section WHERE id = :id") suspend fun getSection(id: Long): InfoSection?
    @Query("SELECT * FROM info_section ORDER BY sort, name COLLATE NOCASE") fun flowSections(): Flow<List<InfoSection>>
    @Query("SELECT * FROM info_section") suspend fun allSections(): List<InfoSection>
    @Query("DELETE FROM info_section WHERE id IN (:ids)") suspend fun deleteSections(ids: List<Long>)
    @Query("SELECT COALESCE(MAX(sort), 0) + 1 FROM info_section WHERE parentId IS :parentId") suspend fun nextSectionSort(parentId: Long?): Int

    @Insert suspend fun insertField(f: InfoField): Long
    @Update suspend fun updateField(f: InfoField)
    @Update suspend fun updateFields(f: List<InfoField>)
    @Delete suspend fun deleteField(f: InfoField)
    @Query("SELECT * FROM info_field WHERE sectionId = :sectionId ORDER BY sort, id") fun flowFields(sectionId: Long): Flow<List<InfoField>>
    @Query("SELECT * FROM info_field ORDER BY sort, id") fun flowAllFields(): Flow<List<InfoField>>
    @Query("DELETE FROM info_field WHERE sectionId IN (:sectionIds)") suspend fun deleteFieldsIn(sectionIds: List<Long>)
    @Query("SELECT COALESCE(MAX(sort), 0) + 1 FROM info_field WHERE sectionId = :sectionId") suspend fun nextFieldSort(sectionId: Long): Int
}

@Database(entities = [Secret::class, Doc::class, InfoSection::class, InfoField::class], version = 2, exportSchema = false)
abstract class VaultDb : RoomDatabase() {
    abstract fun vaultDao(): VaultDao

    companion object {
        /** Adds "My info": sections, their fields, and a link from files to a section. Nothing is lost. */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE doc ADD COLUMN sectionId INTEGER")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS info_section (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "parentId INTEGER, name TEXT NOT NULL, sort INTEGER NOT NULL, createdAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS info_field (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "sectionId INTEGER NOT NULL, label TEXT NOT NULL, valueEnc TEXT NOT NULL, " +
                        "hidden INTEGER NOT NULL, multiline INTEGER NOT NULL, sort INTEGER NOT NULL)"
                )
            }
        }
    }
}
