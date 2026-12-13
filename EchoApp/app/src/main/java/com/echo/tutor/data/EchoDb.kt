package com.echo.tutor.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TeacherEntity::class,
        TeacherProfileEntity::class,
        SessionEntity::class,
        MessageEntity::class,
        UsageLogEntity::class,
        LearnerProfileEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class EchoDb : RoomDatabase() {

    abstract fun teachers(): TeacherDao
    abstract fun teacherProfiles(): TeacherProfileDao
    abstract fun sessions(): SessionDao
    abstract fun messages(): MessageDao
    abstract fun usages(): UsageDao
    abstract fun profiles(): ProfileDao

    companion object {
        /**
         * v1 没存场景的话题设定，续聊时角色扮演会退化。
         * 加列而不是建新表：旧会话补一个空串就够了，语义上等于"这不是场景话题"。
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sessions ADD COLUMN sceneTaskZh TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * v3：App 从"单会话"变成"多老师 × 多会话"。
         *
         * 这里只建表加列，**不塞老师数据**——预设老师的名字和风格都是中文长文本，
         * 写在 SQL 里又要转义又不好改，改成首次运行时用 Kotlin 插（见 EchoRepo.seedPresets）。
         * 老会话的 teacherId 先留 0，插完预设老师再统一指派给 Mike，数据一条不丢。
         *
         * 注意新加的列都带 DEFAULT：SQLite 加 NOT NULL 列必须给默认值。
         * Room 只在实体显式声明 @ColumnInfo(defaultValue) 时才校验默认值，
         * 我们没声明，所以这里带默认值不会导致 schema 校验失败。
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `teachers` (
                      `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                      `name` TEXT NOT NULL,
                      `accentZh` TEXT NOT NULL,
                      `voiceId` TEXT NOT NULL,
                      `avatarKey` TEXT NOT NULL,
                      `styleZh` TEXT NOT NULL,
                      `strictness` INTEGER NOT NULL,
                      `speed` REAL NOT NULL,
                      `isTutorial` INTEGER NOT NULL,
                      `builtin` INTEGER NOT NULL,
                      `sortOrder` INTEGER NOT NULL,
                      `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `teacher_profile` (
                      `teacherId` INTEGER NOT NULL,
                      `errorsJson` TEXT NOT NULL,
                      `masteredJson` TEXT NOT NULL,
                      `topicsJson` TEXT NOT NULL,
                      `estLevel` TEXT NOT NULL,
                      `totalRounds` INTEGER NOT NULL,
                      `totalSessions` INTEGER NOT NULL,
                      `updatedAt` INTEGER NOT NULL,
                      PRIMARY KEY(`teacherId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE sessions ADD COLUMN teacherId INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sessions ADD COLUMN lastPreviewState TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * v4：给会话加"话题背景"。
         *
         * 热点话题光有一句开场白是不够的：老师不知道自己聊的是哪条新闻，
         * 两轮之后就退化成泛泛的开放问题。所以选定新闻后要联网抓一段正文要点存下来，
         * 每轮都注入 system。自定义话题存的是"模型理解的你想聊什么"，防止跑偏。
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sessions ADD COLUMN topicContextZh TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile
        private var inst: EchoDb? = null

        fun get(ctx: Context): EchoDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(
                ctx.applicationContext,
                EchoDb::class.java,
                "echo.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
                .also { inst = it }
        }
    }
}
