package com.ncxiaofeng.queming

import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * 《雀鸣》木刻国风牌局肉鸽 · 纯 Kotlin 规则与构筑引擎。
 * 零 android.* / org.json / 第三方依赖，可直接用于 JVM 单测与牌桌实时得分预览。
 *
 * 数值契约：
 * - 6 关目标分 [300, 650, 1200, 2200, 3800, 6500]；每关 4 次出牌 + 3 次弃牌换牌；
 * - 每次选 1~5 张牌，弃牌后补抽至 8 张手牌；
 * - 结算遵循「先加后乘」：牌型基础分+牌点分+印章加分得到 chips，
 *   牌型基础倍率+印章加法倍率得到累加倍率，再依次乘上所有印章乘法倍率。
 */

/** 标准 52 张扑克（点数 2..14，14=A；不含大小王）。rankChip 为牌面计入基础分的点数。 */
data class RogueCard(val id: Int, val rank: Int, val suit: String, val isRed: Boolean) {
    val chipValue: Int
        get() = when (rank) {
            in 2..10 -> rank
            in 11..13 -> 10
            14 -> 11
            else -> 0
        }

    val rankLabel: String
        get() = when (rank) {
            11 -> "J"
            12 -> "Q"
            13 -> "K"
            14 -> "A"
            else -> rank.toString()
        }
}

/** 9 种 1~5 张扑克牌型及基础分 / 基础倍率。 */
enum class RogueHandType(val code: String, val label: String, val baseChips: Int, val baseMult: Int) {
    HIGH_CARD("HIGH_CARD", "高牌", 10, 1),
    ONE_PAIR("ONE_PAIR", "对子", 20, 2),
    TWO_PAIR("TWO_PAIR", "两对", 35, 3),
    THREE_KIND("THREE_KIND", "三条", 45, 3),
    STRAIGHT("STRAIGHT", "顺子", 60, 4),
    FLUSH("FLUSH", "同花", 65, 4),
    FULL_HOUSE("FULL_HOUSE", "葫芦", 80, 5),
    FOUR_KIND("FOUR_KIND", "四条", 110, 7),
    STRAIGHT_FLUSH("STRAIGHT_FLUSH", "同花顺", 150, 10)
}

/** 原创国风木刻印章词条。school 用于牌桌胶囊配色：基础分 / 加倍 / 乘倍 / 复合。 */
data class RogueSeal(
    val id: String,
    val icon: String,
    val name: String,
    val school: String,
    val desc: String
)

/** 单枚印章在本次出牌中的触发明细，供实时预览卡与结算飘字展示。 */
data class RogueSealTrigger(
    val sealId: String,
    val sealName: String,
    val detail: String,
    val chipsDelta: Int = 0,
    val multAdd: Double = 0.0,
    val multFactor: Double = 1.0
)

/** scorePlay 的完整结算结果。 */
data class RoguelikeScoreResult(
    val handType: RogueHandType,
    val handName: String,
    val rankChips: Int,
    val chips: Int,
    val mult: Double,
    val totalScore: Int,
    val triggeredSeals: List<RogueSealTrigger> = emptyList()
)

enum class RogueRunStatus { PLAYING, CHOOSING_SEAL, WON, LOST }

data class RoguePlayOutcome(
    val score: RoguelikeScoreResult,
    val stageCleared: Boolean,
    val runWon: Boolean = false,
    val runLost: Boolean = false,
    val sealOffer: List<RogueSeal> = emptyList()
)

const val ROGUE_MAX_PLAYS: Int = 4
const val ROGUE_MAX_DISCARDS: Int = 3
const val ROGUE_HAND_SIZE: Int = 8
const val ROGUE_MAX_SELECT: Int = 5
const val ROGUE_MAX_SEALS: Int = 5

/** 6 关递进目标分曲线。 */
val STAGE_TARGETS: IntArray = intArrayOf(300, 650, 1200, 2200, 3800, 6500)

/** 12 枚原创国风木刻印章，覆盖基础分 / 加法倍率 / 乘法倍率三大构筑流派。 */
val SEAL_CATALOG: List<RogueSeal> = listOf(
    RogueSeal("zhusha", "🖌️", "朱砂红印", "复合", "红桃/方块牌每张 +15 基础分，总倍率 ×1.25"),
    RogueSeal("xuanmo", "🖤", "玄墨黑印", "复合", "黑桃/梅花牌每张 +15 基础分，总倍率 ×1.25"),
    RogueSeal("lianzhu", "🔗", "连珠玉佩", "加倍", "顺子 / 同花顺 +6 倍率"),
    RogueSeal("shuangxi", "🪙", "双喜铜钱", "复合", "对子 / 两对 +60 基础分与 +3 倍率"),
    RogueSeal("qingtong", "🍶", "青铜酒爵", "乘倍", "每剩余 1 次弃牌，总倍率额外 ×1.25"),
    RogueSeal("tiemian", "⚖️", "铁面判官", "乘倍", "三条 / 葫芦 / 四条总倍率 ×2.0"),
    RogueSeal("mozhu", "🎋", "墨竹折扇", "基础分", "打出的牌含 A 时 +100 基础分"),
    RogueSeal("biyu", "🌿", "碧玉花枝", "乘倍", "同花 / 同花顺总倍率 ×2.0"),
    RogueSeal("jinsuan", "🧮", "金算盘", "复合", "每次出牌满 5 张 +50 基础分与 +2 倍率"),
    RogueSeal("pofu", "⚔️", "破釜沉舟", "乘倍", "最后 1 次出牌时总倍率 ×2.5"),
    RogueSeal("xiaopai", "🌱", "小牌逆袭", "基础分", "牌点 ≤ 6 的牌每张 +25 基础分"),
    RogueSeal("tianguan", "🏮", "天官赐福", "加倍", "全牌型固定 +4 倍率")
)

private val ROGUE_SUITS: List<String> = listOf("♠", "♥", "♣", "♦")

/** 倍率展示格式化：保留至少 1 位小数，最多 2 位小数，避免浮点尾数噪声。 */
fun formatRogueMult(mult: Double): String {
    val s = String.format(java.util.Locale.US, "%.2f", mult).trimEnd('0').trimEnd('.')
    return if ('.' in s) s else "$s.0"
}

/** 由标准 52 张牌按给定随机源洗出牌堆；stage 决定全局唯一牌 id 段，避免跨关选牌串号。 */
fun createRogueDeck(rng: Random, stage: Int = 0): MutableList<RogueCard> {
    val deck = mutableListOf<RogueCard>()
    var id = stage * 52 + 1
    for (rank in 2..14) {
        for (suit in ROGUE_SUITS) {
            deck.add(RogueCard(id++, rank, suit, suit == "♥" || suit == "♦"))
        }
    }
    for (i in deck.indices.reversed()) {
        val j = rng.nextInt(i + 1)
        val tmp = deck[i]
        deck[i] = deck[j]
        deck[j] = tmp
    }
    return deck
}

/** 识别 1~5 张牌的扑克牌型；牌型优先级从同花顺到高牌。 */
fun evaluatePokerHand(cards: List<RogueCard>): RogueHandType {
    require(cards.isNotEmpty() && cards.size <= ROGUE_MAX_SELECT) { "牌型识别需要 1~5 张牌" }
    val ranks = cards.map { it.rank }.sorted()
    val counts = ranks.groupingBy { it }.eachCount()
    val freq = counts.values.sortedDescending()
    val isFlush = cards.size == 5 && cards.all { it.suit == cards.first().suit }
    val isStraight = cards.size == 5 && counts.size == 5 && run {
        val wheel = ranks == listOf(2, 3, 4, 5, 14)
        val normal = ranks.last() - ranks.first() == 4
        wheel || normal
    }
    return when {
        isStraight && isFlush -> RogueHandType.STRAIGHT_FLUSH
        freq.firstOrNull() == 4 -> RogueHandType.FOUR_KIND
        freq.size >= 2 && freq[0] == 3 && freq[1] == 2 -> RogueHandType.FULL_HOUSE
        isFlush -> RogueHandType.FLUSH
        isStraight -> RogueHandType.STRAIGHT
        freq.firstOrNull() == 3 -> RogueHandType.THREE_KIND
        freq.count { it == 2 } == 2 -> RogueHandType.TWO_PAIR
        freq.firstOrNull() == 2 -> RogueHandType.ONE_PAIR
        else -> RogueHandType.HIGH_CARD
    }
}

/** 牌面点数基础分（2..10 按点，J/Q/K 记 10，A 记 11）。 */
fun rogueRankChips(cards: List<RogueCard>): Int = cards.sumOf { it.chipValue }

/**
 * 核心结算：基础分（牌型+牌点+印章加分）× 最终倍率（先加后乘）。
 * remainingPlays 为本次出牌前的剩余出牌次数（=1 时触发「破釜沉舟」）；
 * remainingDiscards 为本次出牌前的剩余弃牌次数（驱动「青铜酒爵」）。
 */
fun scorePlay(
    cards: List<RogueCard>,
    equippedSeals: List<RogueSeal>,
    remainingPlays: Int,
    remainingDiscards: Int
): RoguelikeScoreResult {
    require(cards.isNotEmpty() && cards.size <= ROGUE_MAX_SELECT) { "出牌数量须为 1~5 张" }
    val handType = evaluatePokerHand(cards)
    val rankChips = rogueRankChips(cards)
    var chips = handType.baseChips + rankChips
    var mult = handType.baseMult.toDouble()
    val triggers = mutableListOf<RogueSealTrigger>()
    val factors = mutableListOf<RogueSealTrigger>()
    val seen = HashSet<String>()

    fun apply(trigger: RogueSealTrigger) {
        chips += trigger.chipsDelta
        mult += trigger.multAdd
        triggers.add(trigger)
        if (trigger.multFactor != 1.0) factors.add(trigger)
    }

    fun once(seal: RogueSeal, compute: () -> RogueSealTrigger?) {
        if (!seen.add(seal.id)) return
        compute()?.let(::apply)
    }

    for (seal in equippedSeals) {
        when (seal.id) {
            "zhusha" -> once(seal) {
                val n = cards.count { it.isRed }
                if (n == 0) null else RogueSealTrigger(
                    seal.id, seal.name, "红牌 $n 张 +${n * 15} 基础分 · ×1.25", n * 15, 0.0, 1.25
                )
            }
            "xuanmo" -> once(seal) {
                val n = cards.count { !it.isRed }
                if (n == 0) null else RogueSealTrigger(
                    seal.id, seal.name, "黑牌 $n 张 +${n * 15} 基础分 · ×1.25", n * 15, 0.0, 1.25
                )
            }
            "lianzhu" -> once(seal) {
                if (handType != RogueHandType.STRAIGHT && handType != RogueHandType.STRAIGHT_FLUSH) null
                else RogueSealTrigger(seal.id, seal.name, "顺子系 +6 倍率", 0, 6.0)
            }
            "shuangxi" -> once(seal) {
                if (handType != RogueHandType.ONE_PAIR && handType != RogueHandType.TWO_PAIR) null
                else RogueSealTrigger(seal.id, seal.name, "对子系 +60 基础分 · +3 倍率", 60, 3.0)
            }
            "qingtong" -> once(seal) {
                val n = remainingDiscards.coerceAtLeast(0)
                if (n == 0) null else {
                    val f = 1.25.pow(n)
                    RogueSealTrigger(seal.id, seal.name, "余 $n 次弃牌 · ×${formatRogueMult(f)}", 0, 0.0, f)
                }
            }
            "tiemian" -> once(seal) {
                if (handType !in setOf(RogueHandType.THREE_KIND, RogueHandType.FULL_HOUSE, RogueHandType.FOUR_KIND)) null
                else RogueSealTrigger(seal.id, seal.name, "三条系 ×2.0 倍率", 0, 0.0, 2.0)
            }
            "mozhu" -> once(seal) {
                if (cards.none { it.rank == 14 }) null
                else RogueSealTrigger(seal.id, seal.name, "含 A +100 基础分", 100, 0.0)
            }
            "biyu" -> once(seal) {
                if (handType != RogueHandType.FLUSH && handType != RogueHandType.STRAIGHT_FLUSH) null
                else RogueSealTrigger(seal.id, seal.name, "同花系 ×2.0 倍率", 0, 0.0, 2.0)
            }
            "jinsuan" -> once(seal) {
                if (cards.size != ROGUE_MAX_SELECT) null
                else RogueSealTrigger(seal.id, seal.name, "满 5 张 +50 基础分 · +2 倍率", 50, 2.0)
            }
            "pofu" -> once(seal) {
                if (remainingPlays != 1) null
                else RogueSealTrigger(seal.id, seal.name, "最后 1 次出牌 ×2.5 倍率", 0, 0.0, 2.5)
            }
            "xiaopai" -> once(seal) {
                val n = cards.count { it.rank <= 6 }
                if (n == 0) null else RogueSealTrigger(
                    seal.id, seal.name, "小牌 $n 张 +${n * 25} 基础分", n * 25, 0.0
                )
            }
            "tianguan" -> once(seal) {
                RogueSealTrigger(seal.id, seal.name, "全牌型 +4 倍率", 0, 4.0)
            }
        }
    }
    // 先加后乘：所有 +Mult 已累加进 mult，再统一乘上 ×Mult 因子
    for (f in factors) mult *= f.multFactor
    return RoguelikeScoreResult(
        handType = handType,
        handName = handType.label,
        rankChips = rankChips,
        chips = chips,
        mult = mult,
        totalScore = (chips * mult).roundToInt(),
        triggeredSeals = triggers
    )
}

/** 每日固定种子：同日全局一致，不同日期均匀分散的纯函数（与设备、时区无关，按年月日计算）。 */
fun dailySeed(year: Int, month: Int, day: Int): Long {
    var x = year.toLong() * 10000L + month.toLong() * 100L + day.toLong()
    x = x xor (x ushr 33)
    x *= 0xff51afd7ed558ccdUL.toLong()
    x = x xor (x ushr 33)
    x *= 0xc4ceb9fe1a85ec53UL.toLong()
    x = x xor (x ushr 33)
    return x
}

fun rogueSealById(id: String): RogueSeal? = SEAL_CATALOG.find { it.id == id }

/** 由固定种子创建一局全新 6 关肉鸽牌局。 */
fun createRun(seed: Long): RogueRun = RogueRun(seed)

/**
 * 单局 6 关闯关状态机：固定 seed 决定洗牌与每关三选一印章池；
 * 过前 5 关进入 CHOOSING_SEAL，选印后自动进入下一关；过第 6 关 WON，出牌用尽未达标 LOST。
 */
class RogueRun(val seed: Long) {
    private val rng = Random(seed)
    private val shuffledSeals: List<RogueSeal> = SEAL_CATALOG.shuffled(rng)

    /** 由种子确定性生成的 6 关印章池（每关 2 枚专属 + 1 枚全局补位）。 */
    val stageOffers: List<List<RogueSeal>> = (0 until STAGE_TARGETS.size).map { st ->
        val lo = st * 2
        val pair = shuffledSeals.subList(lo, lo + 2)
        val reserve = shuffledSeals.filterIndexed { i, _ -> i !in lo..(lo + 1) }
        pair + listOf(reserve[rng.nextInt(reserve.size)])
    }

    var stageIndex: Int = 0
        private set
    val stage: Int get() = stageIndex + 1
    val target: Int get() = STAGE_TARGETS[stageIndex.coerceIn(0, STAGE_TARGETS.lastIndex)]
    var stageScore: Int = 0
        private set
    var totalScore: Int = 0
        private set
    var playsLeft: Int = ROGUE_MAX_PLAYS
        private set
    var discardsLeft: Int = ROGUE_MAX_DISCARDS
        private set
    var status: RogueRunStatus = RogueRunStatus.PLAYING
        private set
    val equippedSeals: MutableList<RogueSeal> = mutableListOf()
    val hand: MutableList<RogueCard> = mutableListOf()
    val offer: List<RogueSeal> get() = offerFor(stageIndex)

    private val drawPile: MutableList<RogueCard> = mutableListOf()
    private val usedPile: MutableList<RogueCard> = mutableListOf()

    init {
        beginStage(0)
    }

    private fun beginStage(index: Int) {
        stageIndex = index
        stageScore = 0
        playsLeft = ROGUE_MAX_PLAYS
        discardsLeft = ROGUE_MAX_DISCARDS
        status = RogueRunStatus.PLAYING
        drawPile.clear()
        usedPile.clear()
        hand.clear()
        drawPile.addAll(createRogueDeck(rng, index))
        repeat(ROGUE_HAND_SIZE) { drawOne() }
    }

    private fun drawOne() {
        if (drawPile.isEmpty() && usedPile.isNotEmpty()) {
            drawPile.addAll(usedPile)
            usedPile.clear()
            for (i in drawPile.indices.reversed()) {
                val j = rng.nextInt(i + 1)
                val tmp = drawPile[i]
                drawPile[i] = drawPile[j]
                drawPile[j] = tmp
            }
        }
        if (drawPile.isNotEmpty()) hand.add(drawPile.removeAt(0))
    }

    private fun refillHand() {
        while (hand.size < ROGUE_HAND_SIZE && (drawPile.isNotEmpty() || usedPile.isNotEmpty())) {
            drawOne()
        }
    }

    /** 当前关的三选一赏印：剔除已装备印章，始终按固定顺序补足 3 枚。 */
    fun offerFor(index: Int): List<RogueSeal> {
        val available = shuffledSeals.filter { it !in equippedSeals }
        val result = stageOffers[index].filter { it in available }.toMutableList()
        for (s in available) {
            if (result.size >= 3) break
            if (s !in result) result.add(s)
        }
        return result.take(3)
    }

    /** 选中手牌的实时得分预览（未选牌返回 null）。 */
    fun previewScore(selectedIds: Collection<Int>): RoguelikeScoreResult? {
        if (status != RogueRunStatus.PLAYING || selectedIds.isEmpty()) return null
        val picked = hand.filter { it.id in selectedIds.toHashSet() }
        if (picked.isEmpty() || picked.size > ROGUE_MAX_SELECT) return null
        return scorePlay(picked, equippedSeals, playsLeft, discardsLeft)
    }

    /** 弃 1~5 张换牌并补抽至 8 张；消耗 1 次弃牌机会。 */
    fun discardCards(selectedIds: Collection<Int>): Boolean {
        if (status != RogueRunStatus.PLAYING || discardsLeft <= 0) return false
        val idSet = selectedIds.toHashSet()
        val picked = hand.filter { it.id in idSet }
        if (picked.isEmpty() || picked.size > ROGUE_MAX_SELECT) return false
        hand.removeAll(picked.toSet())
        usedPile.addAll(picked)
        discardsLeft--
        refillHand()
        return true
    }

    /** 出 1~5 张牌结算并补手牌；达标过关、过第 6 关获胜、出牌用尽未达标失败。 */
    fun playCards(selectedIds: Collection<Int>): RoguePlayOutcome? {
        if (status != RogueRunStatus.PLAYING || playsLeft <= 0) return null
        val idSet = selectedIds.toHashSet()
        val picked = hand.filter { it.id in idSet }
        if (picked.isEmpty() || picked.size > ROGUE_MAX_SELECT) return null
        val score = scorePlay(picked, equippedSeals, playsLeft, discardsLeft)
        playsLeft--
        stageScore += score.totalScore
        totalScore += score.totalScore
        hand.removeAll(picked.toSet())
        usedPile.addAll(picked)
        refillHand()

        val cleared = stageScore >= target
        val outcome = when {
            cleared && stageIndex == STAGE_TARGETS.lastIndex -> {
                status = RogueRunStatus.WON
                RoguePlayOutcome(score, true, runWon = true)
            }
            cleared -> {
                status = RogueRunStatus.CHOOSING_SEAL
                RoguePlayOutcome(score, true, sealOffer = offerFor(stageIndex))
            }
            playsLeft == 0 -> {
                status = RogueRunStatus.LOST
                RoguePlayOutcome(score, false, runLost = true)
            }
            else -> RoguePlayOutcome(score, false)
        }
        return outcome
    }

    /** 通关赏印三选一；选印后立即进入下一关（重置目标分、出牌与弃牌次数并重洗牌堆）。 */
    fun chooseSeal(sealId: String): Boolean {
        if (status != RogueRunStatus.CHOOSING_SEAL || equippedSeals.size >= ROGUE_MAX_SEALS) return false
        val seal = offerFor(stageIndex).find { it.id == sealId } ?: return false
        equippedSeals.add(seal)
        beginStage(stageIndex + 1)
        return true
    }
}

/** 纯 Kotlin 引擎门面，便于按命名空间调用核心常量与函数。 */
object WoodcutRoguelike {
    const val MAX_PLAYS = ROGUE_MAX_PLAYS
    const val MAX_DISCARDS = ROGUE_MAX_DISCARDS
    const val HAND_SIZE = ROGUE_HAND_SIZE
    const val MAX_SELECT = ROGUE_MAX_SELECT
    const val MAX_SEALS = ROGUE_MAX_SEALS
    val STAGE_TARGETS get() = com.ncxiaofeng.queming.STAGE_TARGETS
    val SEAL_CATALOG get() = com.ncxiaofeng.queming.SEAL_CATALOG
    fun evaluatePokerHand(cards: List<RogueCard>) = com.ncxiaofeng.queming.evaluatePokerHand(cards)
    fun scorePlay(
        cards: List<RogueCard>,
        equippedSeals: List<RogueSeal>,
        remainingPlays: Int,
        remainingDiscards: Int
    ) = com.ncxiaofeng.queming.scorePlay(cards, equippedSeals, remainingPlays, remainingDiscards)
    fun dailySeed(year: Int, month: Int, day: Int) = com.ncxiaofeng.queming.dailySeed(year, month, day)
    fun createRun(seed: Long) = com.ncxiaofeng.queming.createRun(seed)
}
