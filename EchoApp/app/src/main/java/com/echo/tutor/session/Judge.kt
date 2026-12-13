package com.echo.tutor.session

import kotlin.math.max
import kotlin.math.min

/**
 * 复述判定：纯文本比对，不需要任何发音评测。
 *
 * 关键取舍：只判「内容说对没有」，不判「发音标准没有」。
 * 用户是在模仿标准句，识别率会比自由说话高，判定反而更稳。
 */
object Judge {

    enum class Result { PASS, CLOSE, RETRY }

    data class Outcome(
        val result: Result,
        val score: Float,
        /** 还差哪些词（CLOSE 时给用户看） */
        val missing: List<String>,
    )

    fun compare(said: String, target: String): Outcome {
        val a = tokens(said)
        val b = tokens(target)
        if (b.isEmpty()) return Outcome(Result.PASS, 1f, emptyList())
        if (a.isEmpty()) return Outcome(Result.RETRY, 0f, b)

        val dist = levenshtein(a, b)
        val score = 1f - dist.toFloat() / max(a.size, b.size)

        val result = when {
            score >= 0.85f -> Result.PASS
            score >= 0.60f -> Result.CLOSE
            else -> Result.RETRY
        }

        val missing = if (result == Result.PASS) emptyList() else subtract(b, a)
        return Outcome(result, score, missing)
    }

    /** 小写、去标点、按空格切词 */
    fun tokens(s: String): List<String> =
        s.lowercase()
            .replace(Regex("[^a-z0-9'\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .split(' ')
            .filter { it.isNotEmpty() }

    /** 目标里有、用户没说的词 */
    private fun subtract(target: List<String>, said: List<String>): List<String> {
        val pool = said.toMutableList()
        val out = ArrayList<String>()
        for (w in target) {
            val i = pool.indexOf(w)
            if (i >= 0) pool.removeAt(i) else out.add(w)
        }
        return out.distinct().take(6)
    }

    private fun levenshtein(a: List<String>, b: List<String>): Int {
        val n = a.size
        val m = b.size
        if (n == 0) return m
        if (m == 0) return n

        var prev = IntArray(m + 1) { it }
        var cur = IntArray(m + 1)

        for (i in 1..n) {
            cur[0] = i
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = min(
                    min(cur[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = cur
            cur = tmp
        }
        return prev[m]
    }
}
