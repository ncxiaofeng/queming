package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Test

class CardSlideSelectionTest {
    @Test
    fun unselectedAnchorSelectsEntireMixedRange() {
        val current = setOf(2, 4)
        val range = listOf(1, 2, 3, 4, 5)
        assertEquals(setOf(1, 2, 3, 4, 5), applySlideSelection(current, range, anchorId = 1))
        assertEquals(setOf(1, 2, 3, 4, 5), applySlideSelection(current, range, anchorId = 3))
    }

    @Test
    fun selectedAnchorDeselectsEntireMixedRange() {
        val current = setOf(1, 2, 4, 7)
        val range = listOf(1, 2, 3, 4, 5)
        assertEquals(setOf(7), applySlideSelection(current, range, anchorId = 2))
        assertEquals(setOf(7), applySlideSelection(current, range, anchorId = 4))
    }

    @Test
    fun reverseLeftSlideUsesAnchorState() {
        val current = setOf(3, 5)
        val range = listOf(5, 4, 3, 2, 1) // 从右向左滑，起点 5 已选中
        assertEquals(emptySet<Int>(), applySlideSelection(current, range, anchorId = 5))
        assertEquals(setOf(3), applySlideSelection(setOf(3, 5), listOf(5, 4), anchorId = 5))
        assertEquals(setOf(1, 2, 3, 4, 5), applySlideSelection(current, range, anchorId = 1))
    }

    @Test
    fun singleTapTogglesOnlyThatCard() {
        val empty = emptySet<Int>()
        assertEquals(setOf(3), applySlideSelection(empty, listOf(3), anchorId = 3))
        assertEquals(emptySet<Int>(), applySlideSelection(setOf(3), listOf(3), anchorId = 3))
    }

    @Test
    fun selectionOutsideRangeIsPreserved() {
        val current = setOf(9, 10)
        assertEquals(
            setOf(2, 3, 4, 9, 10),
            applySlideSelection(current, listOf(2, 3, 4), anchorId = 2)
        )
        assertEquals(
            setOf(9, 10),
            applySlideSelection(setOf(2, 3, 9, 10), listOf(2, 3, 4), anchorId = 2)
        )
    }
}
