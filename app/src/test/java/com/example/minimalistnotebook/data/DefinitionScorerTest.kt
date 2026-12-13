package com.example.minimalistnotebook.data

import org.junit.Assert.*
import org.junit.Test

/**
 * 释义排序算法测试
 */
class DefinitionScorerTest {

    @Test
    fun `posPriority - noun is highest priority`() {
        assertTrue(DefinitionScorer.posPriority("noun") < DefinitionScorer.posPriority("verb"))
        assertTrue(DefinitionScorer.posPriority("n.") < DefinitionScorer.posPriority("adj."))
    }

    @Test
    fun `posPriority - adverb is lower than adjective`() {
        assertTrue(DefinitionScorer.posPriority("adj.") < DefinitionScorer.posPriority("adv."))
    }

    @Test
    fun `posPriority - unknown pos has lowest priority`() {
        val unknown = DefinitionScorer.posPriority("unknown")
        assertTrue(unknown > DefinitionScorer.posPriority("n."))
        assertTrue(unknown > DefinitionScorer.posPriority("v."))
        assertTrue(unknown > DefinitionScorer.posPriority("adj."))
    }

    @Test
    fun `scoreDefinition - longer definition scores better`() {
        val short = DefinitionScorer.scoreDefinition("(v.) Run", "v.")
        val long = DefinitionScorer.scoreDefinition("(v.) A comprehensive description", "v.")
        assertTrue("Longer def should have lower score (better)", long < short)
    }

    @Test
    fun `scoreDefinition - noun has lower score than verb`() {
        val nounScore = DefinitionScorer.scoreDefinition("(n.) A book", "n.")
        val verbScore = DefinitionScorer.scoreDefinition("(v.) To read", "v.")
        assertTrue("Noun should score better (lower) than verb", nounScore < verbScore)
    }

    @Test
    fun `scoreDefinition - example-containing def scores better`() {
        val plain = DefinitionScorer.scoreDefinition("(v.) To teach someone", "v.")
        val withExample = DefinitionScorer.scoreDefinition("(v.) To teach someone, e.g. in a classroom setting", "v.")
        assertTrue("Example def should score better", withExample < plain)
    }

    @Test
    fun `extractPos - parses standard pos prefix`() {
        assertEquals("n.", DefinitionScorer.extractPos("(n.) A book"))
        assertEquals("v.", DefinitionScorer.extractPos("(v.) To read"))
        assertEquals("adj.", DefinitionScorer.extractPos("(adj.) Happy"))
    }

    @Test
    fun `extractPos - returns other for no prefix`() {
        assertEquals("other", DefinitionScorer.extractPos("A book without prefix"))
    }

    @Test
    fun `extractCleanDef - removes pos prefix`() {
        assertEquals("A book", DefinitionScorer.extractCleanDef("(n.) A book"))
        assertEquals("To run fast", DefinitionScorer.extractCleanDef("(v.) To run fast"))
    }

    @Test
    fun `extractCleanDef - returns text unchanged if no prefix`() {
        assertEquals("Plain text", DefinitionScorer.extractCleanDef("Plain text"))
    }

    @Test
    fun `scoreDefinition - chinese hint with 指 scores better`() {
        val plain = DefinitionScorer.scoreDefinition("n. 猫", "n.", posWeight = 30)
        val withZh = DefinitionScorer.scoreDefinition("n. 指一种小型哺乳动物", "n.", posWeight = 30)
        assertTrue("Chinese def with 指 should score better", withZh < plain)
    }
}