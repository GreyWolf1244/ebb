package com.greywolf.ebb.data

import android.content.Context
import androidx.room.*
import com.greywolf.ebb.core.LockRule
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "day_app_usage", primaryKeys = ["day", "pkg"])
data class DayAppUsage(
    val day: Int,
    val pkg: String,
    val fgMs: Long,
    val sessions: Int,
    val longestMs: Long,
    val lateMs: Long,
    val quickChecks: Int,
    val quickAfterNotif: Int,
    val notifications: Int,
)

@Entity(tableName = "day_summary")
data class DaySummary(
    @PrimaryKey val day: Int,
    val totalMs: Long,
    val pickups: Int,
    val firstPickupMin: Int,
    val notifications: Int,
    /** 24 comma-separated minutes, one per hour. */
    val hourly: String,
    val complete: Boolean,
)

@Entity(tableName = "notif_log", indices = [Index("ts")])
data class NotifLog(@PrimaryKey(autoGenerate = true) val id: Long = 0, val pkg: String, val ts: Long)

/** Per-app preferences: category override, ignore flag, session nudge, notification bundling. */
@Entity(tableName = "app_prefs")
data class AppPrefs(
    @PrimaryKey val pkg: String,
    val category: String? = null,
    val ignored: Boolean = false,
    val nudgeMin: Int = 20,
    val nudgeEnabled: Boolean = false,
    val bundled: Boolean = false,
)

/** A time-window block across several apps, like Wind down. */
@Entity(tableName = "schedules")
data class Schedule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val days: Int,
    val fromMin: Int,
    val untilMin: Int,
    val enabled: Boolean = true,
    /** Comma-separated Category names that get paused. */
    val categories: String = "",
    /** Comma-separated extra packages. */
    val pkgs: String = "",
    val icon: String = "moon",
)

@Entity(tableName = "focus_presets")
data class FocusPreset(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val minutes: Int,
    /** SELECTED = pause the listed apps; ALL_BUT = pause everything except allowed. */
    val mode: String = "SELECTED",
    val pausedPkgs: String = "",
    val allowedPkgs: String = "",
    /** HARD = can't end early; SOFT = End early allowed. */
    val style: String = "SOFT",
)

@Entity(tableName = "dismissed")
data class Dismissed(@PrimaryKey val key: String, val until: Long)

@Dao
interface UsageDao {
    @Upsert suspend fun upsertApps(rows: List<DayAppUsage>)
    @Upsert suspend fun upsertSummary(row: DaySummary)
    @Query("DELETE FROM day_app_usage WHERE day = :day") suspend fun clearDay(day: Int)
    @Query("SELECT * FROM day_app_usage WHERE day BETWEEN :from AND :to") suspend fun apps(from: Int, to: Int): List<DayAppUsage>
    @Query("SELECT * FROM day_summary WHERE day BETWEEN :from AND :to ORDER BY day") suspend fun summaries(from: Int, to: Int): List<DaySummary>
    @Query("SELECT * FROM day_summary WHERE day = :day") suspend fun summary(day: Int): DaySummary?
    @Query("UPDATE day_summary SET complete = 0 WHERE day >= :from") suspend fun invalidateFrom(from: Int)

    @Insert suspend fun logNotif(n: NotifLog)
    @Query("SELECT * FROM notif_log WHERE ts BETWEEN :from AND :to") suspend fun notifs(from: Long, to: Long): List<NotifLog>
    @Query("DELETE FROM notif_log WHERE ts < :before") suspend fun pruneNotifs(before: Long)
}

@Dao
interface ControlDao {
    @Query("SELECT * FROM lock_rules ORDER BY id") fun rulesFlow(): Flow<List<LockRule>>
    @Query("SELECT * FROM lock_rules") suspend fun rules(): List<LockRule>
    @Query("SELECT * FROM lock_rules WHERE id = :id") suspend fun rule(id: Long): LockRule?
    @Upsert suspend fun upsertRule(r: LockRule): Long
    @Delete suspend fun deleteRule(r: LockRule)

    @Query("SELECT * FROM app_prefs") fun prefsFlow(): Flow<List<AppPrefs>>
    @Query("SELECT * FROM app_prefs") suspend fun prefs(): List<AppPrefs>
    @Query("SELECT * FROM app_prefs WHERE pkg = :pkg") suspend fun pref(pkg: String): AppPrefs?
    @Upsert suspend fun upsertPref(p: AppPrefs)

    @Query("SELECT * FROM schedules ORDER BY id") fun schedulesFlow(): Flow<List<Schedule>>
    @Query("SELECT * FROM schedules") suspend fun schedules(): List<Schedule>
    @Upsert suspend fun upsertSchedule(s: Schedule): Long
    @Delete suspend fun deleteSchedule(s: Schedule)

    @Query("SELECT * FROM focus_presets ORDER BY id") fun presetsFlow(): Flow<List<FocusPreset>>
    @Query("SELECT * FROM focus_presets WHERE id = :id") suspend fun preset(id: Long): FocusPreset?
    @Upsert suspend fun upsertPreset(p: FocusPreset): Long
    @Delete suspend fun deletePreset(p: FocusPreset)

    @Query("SELECT * FROM dismissed") fun dismissedFlow(): Flow<List<Dismissed>>
    @Upsert suspend fun dismiss(d: Dismissed)
}

class Converters

@Database(
    entities = [DayAppUsage::class, DaySummary::class, NotifLog::class, LockRule::class, AppPrefs::class, Schedule::class, FocusPreset::class, Dismissed::class],
    version = 1, exportSchema = false,
)
abstract class EbbDb : RoomDatabase() {
    abstract fun usage(): UsageDao
    abstract fun control(): ControlDao

    companion object {
        @Volatile private var inst: EbbDb? = null
        fun get(ctx: Context): EbbDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, EbbDb::class.java, "ebb.db")
                .fallbackToDestructiveMigration().build().also { inst = it }
        }
    }
}
