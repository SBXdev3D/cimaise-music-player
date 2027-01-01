package io.github.sbxdev3d.cimaise.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** One listen. Every statistic in the app is computed from these rows. */
@Entity(tableName = "plays", indices = [Index("startedAt"), Index("albumId"), Index("band")])
data class Play(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val albumId: Long,
    val band: String,
    val startedAt: Long,
    val listenedMs: Long,
)

data class AlbumTime(val albumId: Long, val totalMs: Long)
data class AlbumListens(val albumId: Long, val lastAt: Long, val totalMs: Long)
data class TrackListens(val trackId: Long, val listens: Int, val totalMs: Long)
data class AlbumFirst(val albumId: Long, val firstAt: Long)
data class BandTime(val band: String, val totalMs: Long)
data class PlayTime(val startedAt: Long, val listenedMs: Long)

@Dao
interface PlayDao {
    @Insert
    suspend fun insert(play: Play)

    /** Adds the new ones, and changes those that already have a number. */
    @Upsert
    suspend fun save(plays: List<Play>)

    @Query("SELECT * FROM plays ORDER BY startedAt")
    suspend fun all(): List<Play>

    @Query("SELECT albumId, SUM(listenedMs) AS totalMs FROM plays GROUP BY albumId ORDER BY totalMs DESC LIMIT :limit")
    fun topAlbums(limit: Int): Flow<List<AlbumTime>>

    @Query("SELECT albumId, MAX(startedAt) AS lastAt, SUM(listenedMs) AS totalMs FROM plays GROUP BY albumId")
    fun albumListens(): Flow<List<AlbumListens>>

    @Query("SELECT trackId, COUNT(*) AS listens, SUM(listenedMs) AS totalMs FROM plays GROUP BY trackId")
    fun trackListens(): Flow<List<TrackListens>>

    @Query("SELECT band, SUM(listenedMs) AS totalMs FROM plays GROUP BY band ORDER BY totalMs DESC LIMIT :limit")
    fun topBands(limit: Int): Flow<List<BandTime>>

    @Query("SELECT startedAt, listenedMs FROM plays WHERE startedAt >= :since")
    fun since(since: Long): Flow<List<PlayTime>>

    @Query("SELECT * FROM plays WHERE startedAt >= :from AND startedAt < :until")
    fun between(from: Long, until: Long): Flow<List<Play>>

    @Query("SELECT albumId, MIN(startedAt) AS firstAt FROM plays GROUP BY albumId")
    fun firstListens(): Flow<List<AlbumFirst>>

    @Query("SELECT MIN(startedAt) FROM plays")
    fun first(): Flow<Long?>
}

@Database(
    entities = [Play::class, NamedPlaylist::class, PlaylistTrack::class, KeptPosition::class],
    version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class CimaiseDatabase : RoomDatabase() {
    abstract fun plays(): PlayDao
    abstract fun playlists(): PlaylistDao
    abstract fun positions(): PositionDao

    companion object {
        fun create(context: Context): CimaiseDatabase =
            Room.databaseBuilder(context, CimaiseDatabase::class.java, "cimaise.db").build()
    }
}

/** When each album was last listened to. */
fun PlayDao.albumsLastPlayed(): Flow<Map<Long, Long>> =
    albumListens().map { listens -> listens.associate { it.albumId to it.lastAt } }
