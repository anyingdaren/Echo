package com.echo.tutor.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TeacherDao {

    @Insert
    suspend fun insert(t: TeacherEntity): Long

    @Update
    suspend fun update(t: TeacherEntity)

    @Query("SELECT * FROM teachers ORDER BY sortOrder ASC, createdAt ASC")
    fun observeAll(): Flow<List<TeacherEntity>>

    @Query("SELECT * FROM teachers ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun all(): List<TeacherEntity>

    @Query("SELECT * FROM teachers WHERE id = :id")
    suspend fun byId(id: Long): TeacherEntity?

    @Query("SELECT COUNT(*) FROM teachers")
    suspend fun count(): Int

    @Query("DELETE FROM teachers WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM teachers")
    suspend fun clear()
}

@Dao
interface TeacherProfileDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(p: TeacherProfileEntity)

    @Query("SELECT * FROM teacher_profile WHERE teacherId = :tid")
    suspend fun get(tid: Long): TeacherProfileEntity?

    @Query("DELETE FROM teacher_profile WHERE teacherId = :tid")
    suspend fun clear(tid: Long)

    @Query("DELETE FROM teacher_profile")
    suspend fun clearAll()
}

@Dao
interface SessionDao {

    @Insert
    suspend fun insert(s: SessionEntity): Long

    @Update
    suspend fun update(s: SessionEntity)

    @Query("SELECT * FROM sessions ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions ORDER BY updatedAt DESC")
    suspend fun all(): List<SessionEntity>

    @Query("SELECT * FROM sessions WHERE teacherId = :tid ORDER BY updatedAt DESC")
    suspend fun byTeacher(tid: Long): List<SessionEntity>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun byId(id: Long): SessionEntity?

    @Query("SELECT COUNT(*) FROM sessions")
    suspend fun count(): Int

    /** 迁移后把没有归属的老会话指派给默认老师 */
    @Query("UPDATE sessions SET teacherId = :tid WHERE teacherId = 0")
    suspend fun assignOrphans(tid: Long)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM sessions")
    suspend fun clear()
}

@Dao
interface MessageDao {

    @Insert
    suspend fun insert(m: MessageEntity): Long

    @Insert
    suspend fun insertAll(ms: List<MessageEntity>)

    @Query("SELECT * FROM messages WHERE sessionId = :sid ORDER BY seq ASC")
    suspend fun list(sid: Long): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE sessionId = :sid ORDER BY seq ASC")
    fun observe(sid: Long): Flow<List<MessageEntity>>

    @Query("SELECT MAX(seq) FROM messages WHERE sessionId = :sid")
    suspend fun maxSeq(sid: Long): Long?

    @Query("SELECT COUNT(*) FROM messages WHERE sessionId = :sid")
    suspend fun count(sid: Long): Int

    @Query("DELETE FROM messages WHERE sessionId = :sid")
    suspend fun deleteForSession(sid: Long)

    /** 回撤：删掉这一条及它之后的所有消息 */
    @Query("DELETE FROM messages WHERE sessionId = :sid AND seq >= :seq")
    suspend fun deleteFrom(sid: Long, seq: Long)

    @Query("DELETE FROM messages")
    suspend fun clear()

    // ---------------- 学习档案 ----------------

    /**
     * 每天说了几句英文（热力图）。跨老师合计 —— 档案页看的是"我这段时间练了多少"，
     * 不是"某位老师问了我多少"。
     *
     * `'localtime'` 不能省：createdAt 是 UTC 毫秒，不转本地时区的话，
     * 晚上 8 点以后练的会被算到第二天去。
     */
    @Query(
        """
        SELECT date(m.createdAt / 1000, 'unixepoch', 'localtime') AS day,
               COUNT(*) AS n
        FROM messages m
        WHERE m.type = 'USER' AND m.createdAt > 0
        GROUP BY day
        ORDER BY day ASC
        """
    )
    suspend fun dayCounts(): List<DayCount>

    /**
     * 批改记录，新的在前。只要 CORRECTION，因为只有它带"原句 -> 改后句 + 理由"；
     * 说对了的那几轮没有可复习的内容，靠热力图体现就够了。
     */
    @Query(
        """
        SELECT date(m.createdAt / 1000, 'unixepoch', 'localtime') AS day,
               m.createdAt AS ts,
               s.teacherId AS teacherId,
               t.name AS teacherName,
               t.avatarKey AS teacherAvatarKey,
               s.titleZh AS sessionTitle,
               m.original AS original,
               m.corrected AS corrected,
               m.correctedZh AS correctedZh,
               m.reason AS reason
        FROM messages m
        INNER JOIN sessions s ON m.sessionId = s.id
        INNER JOIN teachers t ON s.teacherId = t.id
        WHERE m.type = 'CORRECTION' AND m.createdAt > 0
        ORDER BY m.createdAt DESC
        LIMIT :limit
        """
    )
    suspend fun practiceLog(limit: Int): List<PracticeRow>

    /** 每位老师陪我说了多少句英文 */
    @Query(
        """
        SELECT s.teacherId AS teacherId,
               t.name AS teacherName,
               t.avatarKey AS teacherAvatarKey,
               COUNT(*) AS rounds
        FROM messages m
        INNER JOIN sessions s ON m.sessionId = s.id
        INNER JOIN teachers t ON s.teacherId = t.id
        WHERE m.type = 'USER'
        GROUP BY s.teacherId
        ORDER BY rounds DESC
        """
    )
    suspend fun roundsByTeacher(): List<TeacherRounds>
}

@Dao
interface UsageDao {

    @Insert
    suspend fun insert(u: UsageLogEntity)

    @Query("SELECT * FROM usage_log WHERE sessionId = :sid ORDER BY ts ASC")
    suspend fun listForSession(sid: Long): List<UsageLogEntity>

    @Query("SELECT * FROM usage_log ORDER BY ts ASC")
    suspend fun all(): List<UsageLogEntity>

    @Query("DELETE FROM usage_log WHERE sessionId = :sid")
    suspend fun deleteForSession(sid: Long)

    @Query("DELETE FROM usage_log")
    suspend fun clear()
}

@Dao
interface ProfileDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(p: LearnerProfileEntity)

    @Query("SELECT * FROM learner_profile WHERE id = 1")
    suspend fun get(): LearnerProfileEntity?

    @Query("DELETE FROM learner_profile")
    suspend fun clear()
}
