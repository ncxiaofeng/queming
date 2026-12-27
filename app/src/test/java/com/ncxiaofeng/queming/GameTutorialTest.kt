package com.ncxiaofeng.queming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 全 10 款玩法国风分步教学覆盖与重点玩法内容契约单测（纯 Kotlin 数据表，零 android.* 依赖）。 */
class GameTutorialTest {

    private fun assertComplete(guide: TutorialGuide) {
        assertTrue("${guide.modeId} title 非空", guide.title.isNotBlank())
        assertTrue("${guide.modeId} badge 非空", guide.badge.isNotBlank())
        assertTrue("${guide.modeId} goal 非空", guide.goal.isNotBlank())
        assertTrue("${guide.modeId} steps 非空", guide.steps.isNotEmpty())
        assertTrue("${guide.modeId} combos 非空", guide.combos.isNotEmpty())
        assertTrue("${guide.modeId} tips 非空", guide.tips.isNotEmpty())
        guide.steps.forEach { assertTrue("${guide.modeId} step 非空", it.isNotBlank()) }
        guide.combos.forEach { assertTrue("${guide.modeId} combo 非空", it.isNotBlank()) }
        guide.tips.forEach { assertTrue("${guide.modeId} tip 非空", it.isNotBlank()) }
    }

    @Test
    fun allTenCatalogModesHaveCompleteTutorialGuides() {
        assertEquals(10, GAME_CATALOG.size)
        assertEquals(10, GAME_CATALOG.map { it.id }.toSet().size)
        assertEquals(10, GameTutorials.allGuides().map { it.modeId }.toSet().size)
        GAME_CATALOG.forEach { mode ->
            val guide = GameTutorials.guideFor(mode.id)
            assertNotNull("${mode.id} 缺少教学内容", guide)
            assertComplete(guide!!)
            assertTrue("${mode.id} 标题应与目录一致", guide.title == mode.title)
            assertTrue("${mode.id} 至少有 4 步教学", guide.steps.size >= 4)
            assertTrue("${mode.id} 至少有 2 条技巧", guide.tips.size >= 2)
        }
    }

    @Test
    fun unknownModeReturnsNull() {
        assertNull(GameTutorials.guideFor("not-a-mode"))
        assertNull(GameTutorials.guideFor(""))
    }

    @Test
    fun woodcutRoguelikeTutorialCoversCoreLoopAndAdvancedTips() {
        val guide = GameTutorials.guideFor("rogue-woodcut")
        assertNotNull(guide)
        assertComplete(guide!!)
        val all = (listOf(guide.goal) + guide.steps + guide.combos + guide.tips).joinToString("\n")
        assertTrue(all, all.contains("6 关"))
        assertTrue(all, all.contains("4 次出牌"))
        assertTrue(all, all.contains("目标分"))
        assertTrue(all, all.contains("8 张手牌"))
        assertTrue(all, all.contains("1~5 张"))
        assertTrue(all, all.contains("基础分 × 倍率"))
        assertTrue(all, all.contains("弃牌换牌"))
        assertTrue(all, all.contains("3 次"))
        assertTrue(all, all.contains("三选一"))
        assertTrue(all, all.contains("印章"))
        assertTrue(all, all.contains("5 枚"))
        assertTrue(all, all.contains("同花顺"))
        assertTrue(all, all.contains("青铜酒爵"))
        assertTrue(all, all.contains("每日种子"))
        assertTrue(all, all.contains("先加后乘"))
    }

    @Test
    fun guandanTutorialCoversTeamworkWildCardAndBombLadder() {
        val guide = GameTutorials.guideFor("gd-classic")
        assertNotNull(guide)
        assertComplete(guide!!)
        val all = (listOf(guide.goal) + guide.steps + guide.combos + guide.tips).joinToString("\n")
        assertTrue(all, all.contains("2v2"))
        assertTrue(all, all.contains("108 张"))
        assertTrue(all, all.contains("27 张"))
        assertTrue(all, all.contains("逢人配"))
        assertTrue(all, all.contains("不可配王"))
        assertTrue(all, all.contains("四大天王"))
        assertTrue(all, all.contains("6+ 炸"))
        assertTrue(all, all.contains("同花顺"))
        assertTrue(all, all.contains("接风"))
        assertTrue(all, all.contains("双下 +3"))
        assertTrue(all, all.contains("单下 +2"))
        assertTrue(all, all.contains("保级 +1"))
        assertTrue(all, all.contains("抗贡"))
        assertTrue(all, all.contains("竖列理牌"))
        assertTrue(all, all.contains("一键选牌"))
    }
}
