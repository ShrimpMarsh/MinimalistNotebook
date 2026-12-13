package com.example.minimalistnotebook.data

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * SM-2 间隔重复核心算法（纯逻辑，无 Android 依赖）
 *
 * 使用方式：调用 [sm2UpdateCorrect]（答对）/ [sm2UpdateWrong]（答错）
 * 得到一个 [Sm2UpdateResult]，然后由调用方持久化到数据库。
 */
object SpacedRepetition {

    private const val MAX_EF = 3.0
    private const val MIN_EF = 1.3

    /** 答对时的 SM-2 更新结果 */
    data class Sm2UpdateResult(
        val newRep: Int,
        val newLevel: Int,
        val newEf: Double,
        val intervalDays: Double
    )

    /** 答错的降级结果 */
    data class Sm2DemoteResult(
        val newRep: Int,
        val newLevel: Int,
        val newEf: Double,
        val intervalDays: Double
    )

    /**
     * 答对：SM-2 升级
     * @param retryCount 0=首次回答, >0=重试回答（重试不改变 rep/EF）
     * @return null 表示 retry 不改变状态
     */
    fun sm2UpdateCorrect(
        rep: Int,
        ef: Double,
        retryCount: Int = 0
    ): Sm2UpdateResult? {
        if (retryCount > 0) return null  // retry 永不改变 rep/EF

        val newRep = rep + 1
        val baseDays = baseIntervalFor(newRep)
        val newEf = min(MAX_EF, ef + 0.1)
        val intervalDays = applyFuzz(scaledInterval(baseDays, newRep, newEf))

        return Sm2UpdateResult(
            newRep = newRep,
            newLevel = min(newRep, 9),
            newEf = newEf,
            intervalDays = intervalDays
        )
    }

    /**
     * 答错：分档降级
     */
    fun sm2UpdateWrong(
        rep: Int,
        ef: Double
    ): Sm2DemoteResult {
        val newRep = when {
            rep <= 1 -> 0
            rep in 2..3 -> max(0, rep - 1)
            else -> max(1, rep - 2)
        }
        val newEf = max(MIN_EF, ef - 0.2)

        return Sm2DemoteResult(
            newRep = newRep,
            newLevel = min(newRep, 9),
            newEf = newEf,
            intervalDays = 1.0  // 明天
        )
    }

    /** 基础间隔表（天） */
    fun baseIntervalFor(rep: Int): Double = when (rep) {
        1 -> 1.0
        2 -> 3.0
        3 -> 7.0
        4 -> 14.0
        5 -> 30.0
        6 -> 60.0
        7 -> 90.0
        8 -> 120.0
        9 -> 180.0
        10 -> 270.0
        else -> 365.0
    }

    /** 应用 EF 缩放 */
    fun scaledInterval(baseDays: Double, rep: Int, ef: Double): Double {
        val scaled = if (rep >= 3) baseDays * ef / 2.5 else baseDays
        return min(scaled, 365.0)
    }

    /** 抖动：短间隔只向下，长间隔双向 */
    fun applyFuzz(days: Double): Double {
        return if (days <= 7.0) {
            days * (0.85 + Random.nextFloat() * 0.15)
        } else {
            days * (0.85 + Random.nextFloat() * 0.30)
        }
    }

    /**
     * 测试用的无随机版本
     */
    fun applyFuzzDeterministic(days: Double, factor: Double = 0.9): Double {
        return days * factor
    }
}