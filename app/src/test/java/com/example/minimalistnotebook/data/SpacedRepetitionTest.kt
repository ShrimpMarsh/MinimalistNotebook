package com.example.minimalistnotebook.data

import org.junit.Assert.*
import org.junit.Test

/**
 * SM-2 间隔重复算法测试
 */
class SpacedRepetitionTest {

    // ============ 答对升级 ============

    @Test
    fun `sm2UpdateCorrect - rep 0 to 1 with default EF`() {
        val result = SpacedRepetition.sm2UpdateCorrect(rep = 0, ef = 2.5, retryCount = 0)
        assertNotNull(result)
        assertEquals(1, result!!.newRep)
        assertEquals(2.6, result.newEf, 0.001)
        assertTrue(result.intervalDays > 0)
    }

    @Test
    fun `sm2UpdateCorrect - retry returns null`() {
        val result = SpacedRepetition.sm2UpdateCorrect(rep = 2, ef = 2.5, retryCount = 1)
        assertNull(result)
    }

    @Test
    fun `sm2UpdateCorrect - EF capped at MAX_EF`() {
        val result = SpacedRepetition.sm2UpdateCorrect(rep = 5, ef = 2.9, retryCount = 0)
        assertNotNull(result)
        assertEquals(3.0, result!!.newEf, 0.001)
    }

    @Test
    fun `sm2UpdateCorrect - level capped at 9`() {
        val result = SpacedRepetition.sm2UpdateCorrect(rep = 9, ef = 2.5, retryCount = 0)
        assertNotNull(result)
        assertEquals(10, result!!.newRep)
        assertEquals(9, result.newLevel)
    }

    // ============ 答错降级 ============

    @Test
    fun `sm2UpdateWrong - rep 0 resets to 0`() {
        val result = SpacedRepetition.sm2UpdateWrong(rep = 0, ef = 2.5)
        assertEquals(0, result.newRep)
        assertEquals(2.3, result.newEf, 0.001)
        assertEquals(1.0, result.intervalDays, 0.001)
    }

    @Test
    fun `sm2UpdateWrong - rep 1 resets to 0`() {
        val result = SpacedRepetition.sm2UpdateWrong(rep = 1, ef = 2.5)
        assertEquals(0, result.newRep)
    }

    @Test
    fun `sm2UpdateWrong - rep 2 goes to 1`() {
        val result = SpacedRepetition.sm2UpdateWrong(rep = 2, ef = 2.5)
        assertEquals(1, result.newRep)
    }

    @Test
    fun `sm2UpdateWrong - rep 3 goes to 2`() {
        val result = SpacedRepetition.sm2UpdateWrong(rep = 3, ef = 2.5)
        assertEquals(2, result.newRep)
    }

    @Test
    fun `sm2UpdateWrong - rep 5 goes to 3`() {
        val result = SpacedRepetition.sm2UpdateWrong(rep = 5, ef = 2.5)
        assertEquals(3, result.newRep)
    }

    @Test
    fun `sm2UpdateWrong - EF decreased by 02`() {
        val result = SpacedRepetition.sm2UpdateWrong(rep = 4, ef = 2.5)
        assertEquals(2.3, result.newEf, 0.001)
    }

    @Test
    fun `sm2UpdateWrong - EF has minimum 13`() {
        val result = SpacedRepetition.sm2UpdateWrong(rep = 4, ef = 1.3)
        assertEquals(1.3, result.newEf, 0.001)
    }

    // ============ 间隔表 ============

    @Test
    fun `baseIntervalFor - correct values`() {
        assertEquals(1.0, SpacedRepetition.baseIntervalFor(1), 0.001)
        assertEquals(3.0, SpacedRepetition.baseIntervalFor(2), 0.001)
        assertEquals(7.0, SpacedRepetition.baseIntervalFor(3), 0.001)
        assertEquals(14.0, SpacedRepetition.baseIntervalFor(4), 0.001)
        assertEquals(30.0, SpacedRepetition.baseIntervalFor(5), 0.001)
        assertEquals(60.0, SpacedRepetition.baseIntervalFor(6), 0.001)
        assertEquals(90.0, SpacedRepetition.baseIntervalFor(7), 0.001)
        assertEquals(120.0, SpacedRepetition.baseIntervalFor(8), 0.001)
        assertEquals(180.0, SpacedRepetition.baseIntervalFor(9), 0.001)
        assertEquals(270.0, SpacedRepetition.baseIntervalFor(10), 0.001)
        assertEquals(365.0, SpacedRepetition.baseIntervalFor(15), 0.001)
    }

    // ============ 缩放 ============

    @Test
    fun `scaledInterval - rep below 3 returns base`() {
        val result = SpacedRepetition.scaledInterval(3.0, rep = 2, ef = 2.5)
        assertEquals(3.0, result, 0.001)
    }

    @Test
    fun `scaledInterval - rep 3plus applies EF scaling`() {
        val result = SpacedRepetition.scaledInterval(7.0, rep = 3, ef = 3.0)
        assertEquals(7.0 * 3.0 / 2.5, result, 0.001)
    }

    @Test
    fun `scaledInterval - capped at 365`() {
        val result = SpacedRepetition.scaledInterval(400.0, rep = 5, ef = 3.0)
        assertEquals(365.0, result, 0.001)
    }

    // ============ 确定性模糊 ============

    @Test
    fun `applyFuzzDeterministic - uses given factor`() {
        val result = SpacedRepetition.applyFuzzDeterministic(10.0, 0.9)
        assertEquals(9.0, result, 0.001)
    }

    // ============ 完整场景 ============

    @Test
    fun `full scenario - correct then wrong`() {
        // 第一次答对，EF=2.5, rep 0→1
        val correct1 = SpacedRepetition.sm2UpdateCorrect(rep = 0, ef = 2.5, retryCount = 0)!!
        assertEquals(1, correct1.newRep)
        assertEquals(2.6, correct1.newEf, 0.001)

        // 第二次答对，rep 1→2
        val correct2 = SpacedRepetition.sm2UpdateCorrect(rep = 1, ef = 2.6, retryCount = 0)!!
        assertEquals(2, correct2.newRep)
        assertEquals(2.7, correct2.newEf, 0.001)

        // 然后答错降级：rep 2→1, EF 2.7→2.5
        val wrong = SpacedRepetition.sm2UpdateWrong(rep = 2, ef = 2.7)
        assertEquals(1, wrong.newRep)
        assertEquals(2.5, wrong.newEf, 0.001)
    }
}