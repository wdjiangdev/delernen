package com.wdjiangdev.delernen.data.srs

/**
 * 背单词打分规则（App 端，Anki 四档）。与网站 memorize/index.html 的三档
 * （忘了/模糊/记得）不再一致：同步只合并 box/dueAt，lastGrade 不参与排期，
 * 两边互不干扰。
 *
 * 各 box 的复习间隔（毫秒），下标即 box；封顶 60 天：
 * - 重来：box=0，1 分钟后到期，本轮内稍后重现（Anki 学习步）
 * - 困难：box 不变，10 分钟后到期，本轮队尾重现
 * - 良好：box+1，间隔取 max(NEXT[box], 1天)（新词正好 1 天）
 * - 简单：box+2，间隔取 max(NEXT[box], 5天)（新词正好 5 天）
 */
object SrsRules {
    /** 各 box 的复习间隔（毫秒），下标即 box。 */
    val NEXT: List<Long> = listOf(
        0L,
        20 * 60 * 1000L,
        86400 * 1000L,
        3 * 86400 * 1000L,
        7 * 86400 * 1000L,
        15 * 86400 * 1000L,
        30 * 86400 * 1000L,
        60 * 86400 * 1000L
    )

    const val MASTER_BOX = 7

    const val AGAIN_DELAY_MS = 1 * 60 * 1000L
    const val HARD_DELAY_MS = 10 * 60 * 1000L
    const val GOOD_MIN_MS = 86400 * 1000L
    const val EASY_MIN_MS = 5 * 86400 * 1000L

    const val GRADE_AGAIN = 0
    const val GRADE_HARD = 1
    const val GRADE_GOOD = 2
    const val GRADE_EASY = 3

    data class GradeResult(val box: Int, val dueAt: Long)

    /** 打分按钮上的间隔文案（新词时与 Anki 一致：<1分 / <10分 / 1天 / 5天）。 */
    data class GradeOption(val grade: Int, val interval: String, val label: String)

    fun gradeOptions(prevBox: Int): List<GradeOption> {
        val goodBox = minOf(MASTER_BOX, prevBox + 1)
        val easyBox = minOf(MASTER_BOX, prevBox + 2)
        return listOf(
            GradeOption(GRADE_AGAIN, "<1分", "重来"),
            GradeOption(GRADE_HARD, "<10分", "困难"),
            GradeOption(GRADE_GOOD, formatInterval(maxOf(NEXT[goodBox], GOOD_MIN_MS)), "良好"),
            GradeOption(GRADE_EASY, formatInterval(maxOf(NEXT[easyBox], EASY_MIN_MS)), "简单")
        )
    }

    fun grade(prevBox: Int, now: Long, grade: Int): GradeResult = when (grade) {
        GRADE_AGAIN -> GradeResult(0, now + AGAIN_DELAY_MS)
        GRADE_HARD -> GradeResult(prevBox, now + HARD_DELAY_MS)
        GRADE_GOOD -> {
            val box = minOf(MASTER_BOX, prevBox + 1)
            GradeResult(box, now + maxOf(NEXT[box], GOOD_MIN_MS))
        }
        else -> {
            val box = minOf(MASTER_BOX, prevBox + 2)
            GradeResult(box, now + maxOf(NEXT[box], EASY_MIN_MS))
        }
    }

    fun formatInterval(ms: Long): String = when {
        ms >= 86400 * 1000L -> "${ms / (86400 * 1000L)}天"
        ms >= 3600 * 1000L -> "${ms / (3600 * 1000L)}小时"
        else -> "${ms / (60 * 1000L)}分"
    }

    fun boxName(box: Int): String = if (box >= MASTER_BOX) "已掌握" else "Box $box"
}
