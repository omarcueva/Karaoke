package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.model.SongProject
import com.example.model.SyncedLyrics
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val artist: String,
    val language: String,
    val sourceUri: String,
    val originalWavPath: String,
    val karaokeWavPath: String,
    val durationMs: Long,
    val sampleRate: Int,
    val vocalSuppression: Float,
    val waveformJson: String,
    val lyricsJson: String?,
    val createdAt: Long
)

@Dao
interface SongDao {
    @Query("SELECT * FROM songs ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<SongEntity?>

    @Query("SELECT * FROM songs WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SongEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(song: SongEntity): Long

    @Query("UPDATE songs SET lyricsJson = :lyricsJson, language = :language, title = :title, artist = :artist WHERE id = :id")
    suspend fun updateLyrics(
        id: Long,
        lyricsJson: String?,
        language: String,
        title: String,
        artist: String
    )

    @Query("UPDATE songs SET vocalSuppression = :suppression WHERE id = :id")
    suspend fun updateVocalSuppression(id: Long, suppression: Float)

    @Query("DELETE FROM songs WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Database(entities = [SongEntity::class], version = 1, exportSchema = false)
abstract class SplitStageDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao

    companion object {
        @Volatile
        private var INSTANCE: SplitStageDatabase? = null

        fun getInstance(context: Context): SplitStageDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SplitStageDatabase::class.java,
                    "splitstage_studio.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class SongRepository(private val songDao: SongDao) {
    private val moshi = Moshi.Builder().build()
    private val lyricsAdapter = moshi.adapter(SyncedLyrics::class.java)
    private val floatListType = Types.newParameterizedType(List::class.java, Float::class.javaObjectType)
    private val waveformAdapter = moshi.adapter<List<Float>>(floatListType)

    val songsFlow: Flow<List<SongProject>> = songDao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    fun observeSong(id: Long): Flow<SongProject?> = songDao.observeById(id).map { it?.toDomain() }

    suspend fun getSong(id: Long): SongProject? = songDao.getById(id)?.toDomain()

    suspend fun saveSong(project: SongProject): Long {
        return songDao.upsert(project.toEntity())
    }

    suspend fun updateLyrics(
        songId: Long,
        lyrics: SyncedLyrics,
        language: String,
        title: String,
        artist: String
    ) {
        val json = lyricsAdapter.toJson(lyrics)
        songDao.updateLyrics(
            id = songId,
            lyricsJson = json,
            language = language,
            title = title,
            artist = artist
        )
    }

    suspend fun updateVocalSuppression(songId: Long, suppression: Float) {
        songDao.updateVocalSuppression(songId, suppression)
    }

    suspend fun deleteSong(project: SongProject) {
        runCatching { File(project.originalWavPath).delete() }
        runCatching { File(project.karaokeWavPath).delete() }
        songDao.deleteById(project.id)
    }

    private fun SongEntity.toDomain(): SongProject {
        val bars = runCatching { waveformAdapter.fromJson(waveformJson) }.getOrNull().orEmpty()
        val lyrics = lyricsJson?.let { runCatching { lyricsAdapter.fromJson(it) }.getOrNull() }
        return SongProject(
            id = id,
            title = title,
            artist = artist,
            language = language,
            sourceUri = sourceUri,
            originalWavPath = originalWavPath,
            karaokeWavPath = karaokeWavPath,
            durationMs = durationMs,
            sampleRate = sampleRate,
            vocalSuppression = vocalSuppression,
            waveformBars = bars,
            syncedLyrics = lyrics,
            createdAt = createdAt
        )
    }

    private fun SongProject.toEntity(): SongEntity {
        return SongEntity(
            id = id,
            title = title,
            artist = artist,
            language = language,
            sourceUri = sourceUri,
            originalWavPath = originalWavPath,
            karaokeWavPath = karaokeWavPath,
            durationMs = durationMs,
            sampleRate = sampleRate,
            vocalSuppression = vocalSuppression,
            waveformJson = waveformAdapter.toJson(waveformBars),
            lyricsJson = syncedLyrics?.let { lyricsAdapter.toJson(it) },
            createdAt = createdAt
        )
    }
}
