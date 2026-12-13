package com.echo.tutor.data

/**
 * 学习档案用的两个只读投影。都不落表——直接查 `messages` join `sessions`，
 * 所以老数据（包括从 v0.6 迁移上来的）一进来就有图可看，不需要任何补数据。
 */

/**
 * 某一天说了几句英文。热力图的一个格子。
 *
 * 为什么按"我说了几句"而不是"聊了几轮"计数：老师发言多少取决于他话痨程度，
 * 而这一格应该如实反映**我练了多少**。
 */
data class DayCount(
    /** yyyy-MM-dd，**本地时区**（SQLite 里用 'localtime' 转换，不然中国用户前一天的记录会跑到今天） */
    val day: String,
    val n: Int,
)

/** 学习档案里的一条批改记录：一句话 + 当时是哪位老师、哪个话题 */
data class PracticeRow(
    val day: String,
    val ts: Long,
    val teacherId: Long,
    val teacherName: String,
    val teacherAvatarKey: String,
    /** 会话的话题标题，用来区分"同一天在不同话题里练的" */
    val sessionTitle: String,
    val original: String,
    val corrected: String,
    val correctedZh: String,
    val reason: String,
)

/** 每位老师陪我说了多少句英文。档案页的"老师分布"用它 */
data class TeacherRounds(
    val teacherId: Long,
    val teacherName: String,
    val teacherAvatarKey: String,
    val rounds: Int,
)
