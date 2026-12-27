package com.ncxiaofeng.queming

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 纯 Kotlin 国风分步教学数据结构，零 android.* 依赖，可直接用于 JVM 单测。
 * [goal] 本局目标；[steps] 分步操作；[combos] 牌型/核心规则；[tips] 进阶技巧。
 */
data class TutorialGuide(
    val modeId: String,
    val title: String,
    val badge: String,
    val goal: String,
    val steps: List<String>,
    val combos: List<String>,
    val tips: List<String>
)

/** 全 10 款玩法的国风分步教学数据表，覆盖 GAME_CATALOG 全部 modeId。 */
object GameTutorials {
    private val GUIDES: List<TutorialGuide> = listOf(
        TutorialGuide(
            modeId = "ddz-classic",
            title = "经典三人斗地主",
            badge = "👑 经典必玩",
            goal = "3 人一桌，54 张牌（含大小王）；抢地主后 1 打 2，先出完手牌的一方获胜，地主赢双份、农民各赢一份。",
            steps = listOf(
                "发牌后轮流叫分（1 / 2 / 3 分或不叫），叫分最高者成为地主并拿走 3 张底牌；也可点「明牌」开局翻倍。",
                "地主先出，顺时针轮流管牌：必须出同牌型且更大的牌，或出炸弹 / 王炸压过；管不上就点「不出」。",
                "支持点选或滑动连选多张牌；留意底牌与已出牌，可开「📊 记牌」统计剩余大牌。",
                "手牌剩 1~2 张会报单 / 报双，率先清空手牌即结算；春天、炸弹与加倍都会翻倍数。"
            ),
            combos = listOf(
                "单张 / 对子 / 三张 / 三带一 / 三带二 / 顺子（≥5 连） / 连对（≥3 对） / 飞机 / 飞机带翅膀",
                "四带二 / 炸弹（4 张同点） / 王炸（大小王，最大牌型）"
            ),
            tips = listOf(
                "炸弹与王炸可压任何牌型，每出一次炸弹倍数翻倍，别为小牌轻易拆炸。",
                "先出小牌探路，保留 2、A 与大小王控场；队友只剩一手牌时别用大牌硬压。",
                "牌桌顶栏「❓」可随时回看本教学，叫分与残局都不用凭记忆。"
            )
        ),
        TutorialGuide(
            modeId = "ddz-laizi",
            title = "天地癞子斗地主",
            badge = "✨ 万能百搭",
            goal = "3 人 54 张，每局亮出一张金底癞子，其对应点数的 4 张牌均为万能牌（大小王不可当癞子），可替代任意非王牌，先出完获胜。",
            steps = listOf(
                "开局看顶栏「🃏 癞:X」，该点数的 4 张金底癞子既能单出，也能补顺子、连对与炸弹。",
                "出牌时把癞子当作需要的点数凑牌型；全部由癞子组成的「纯癞炸」威力高于普通炸弹。",
                "叫分、加倍与经典斗地主一致；癞子越多越容易凑长顺与连环炸，倍数上涨更快。",
                "同一手含癞子的牌可能有多种解释，系统自动按更高牌力识别，出牌前先看预览提示。"
            ),
            combos = listOf(
                "软炸（真牌 + 癞子） / 纯癞炸（全癞子） / 癞子顺子 / 癞子连对 / 癞子飞机",
                "癞子不可充当大小王；其余常规牌型与经典斗地主相同"
            ),
            tips = listOf(
                "牌力阶梯：纯癞炸 > 软炸 > 普通 4 炸；别把癞子浪费在单张小牌上。",
                "优先用癞子补长顺或凑高倍炸弹，起手多癞子可大胆叫分、明牌翻倍。",
                "记牌时把亮出的 4 张癞子都算作潜在大牌，顶栏「❓」随时查癞子规则。"
            )
        ),
        TutorialGuide(
            modeId = "ddz-noshuffle",
            title = "不洗牌·炸弹场",
            badge = "💣 高倍爽局",
            goal = "3 人 54 张，发牌按点数聚合而非完全打散，起手更容易拿到长顺子与多记炸弹，先出完手牌获胜，倍数极易暴涨。",
            steps = listOf(
                "叫分先看连张与炸弹密度，牌顺可大胆叫 3 分并点「明牌」开局翻倍。",
                "聚合发牌常带来 5 张以上长顺与连对，理牌时先规划哪些小牌一次性甩出去。",
                "每出一记炸弹或王炸倍数翻倍，春天、反春天再翻倍，结算倍数远高于经典场。",
                "留意对手是否憋着大炸，残局果断用炸弹抢回出牌权，先清空手牌者胜。"
            ),
            combos = listOf(
                "长顺子 / 连对 / 飞机 / 三带系列（与经典斗地主一致）",
                "4 张炸弹 / 王炸：本场高频出现，是抢牌权与翻倍的核心"
            ),
            tips = listOf(
                "不要为了凑顺子轻易拆掉 4 炸，炸弹本身既能管牌又能翻倍。",
                "倍数已经很高时稳扎稳打，别为抢一手把所有炸弹一次交光。",
                "起手双王加多炸最适合叫满 3 分；顶栏「❓」随时回看高倍规则。"
            )
        ),
        TutorialGuide(
            modeId = "mj-sichuan",
            title = "四川血战到底",
            badge = "🌶️ 川麻精髓",
            goal = "4 人 108 张（万 / 条 / 筒各 36 张，无风箭牌），开局定缺一门，只碰杠不吃；一家胡牌不结束，血战到三家胡牌或流局才结算。",
            steps = listOf(
                "开局「定缺」选手牌最少的一门花色，摸到缺牌尽快打出，缺一门才可胡牌。",
                "可碰、杠任意家打出的同点牌；川麻不吃牌，顺子只能靠自己摸上来。",
                "凑齐 4 组面子（顺子 / 刻子 / 杠）+ 1 对将即可点「胡」，自摸与点炮分别结算。",
                "一家胡后其余继续血战，结束时查花猪、查大叫额外赔付，再按各家番种逐一算分。"
            ),
            combos = listOf(
                "平胡 / 对对胡 / 七对 / 龙七对 / 清一色 / 清对 / 金钩钓",
                "自摸加底；定缺一门是胡牌前提，花猪与大叫会额外赔分"
            ),
            tips = listOf(
                "定缺优先数清三门张数，缺门越早打干净越容易早听牌。",
                "早碰早杠抢节奏，但别为了碰牌破坏清一色或七对牌型。",
                "盯紧自己是否已定缺清，避免结尾被查花猪；顶栏「❓」随时查番型。"
            )
        ),
        TutorialGuide(
            modeId = "mj-guangdong",
            title = "广东推倒胡",
            badge = "🐎 买马翻倍",
            goal = "4 人 136 张（万 / 条 / 筒 + 东南西北中发白），可吃碰杠、节奏明快，胡牌后翻开 4 张「买马」牌决定加倍，推倒即算。",
            steps = listOf(
                "可吃上家、碰杠任意家的牌，优先凑顺子与刻子，以最快速度听牌为目标。",
                "凑齐 4 组面子 + 1 对将即可点「胡」，鸡胡也能推倒胡，讲究快攻而非硬做大番。",
                "胡牌后翻开 4 张马牌：命中对应座位即「买马」加倍，马数越多赢得越多。",
                "结算按底分 × 番数 × 买马倍数计算，单局短平快，适合连打几圈。"
            ),
            combos = listOf(
                "鸡胡 / 平胡 / 碰碰胡 / 混一色 / 清一色 / 七对 / 杠上开花",
                "买马加倍：胡牌后翻 4 张马牌，按座位命中情况叠加倍数"
            ),
            tips = listOf(
                "广东麻将重速度，早听牌往往比憋大番更稳；字牌对子可顺手碰出做混一色。",
                "买马在胡牌后自动翻牌结算，不需要额外操作，留意底分与番数即可。",
                "手牌杂乱时尽早打掉孤张字牌；顶栏「❓」随时查番种与买马规则。"
            )
        ),
        TutorialGuide(
            modeId = "mj-hongzhong",
            title = "红中癞子麻将",
            badge = "🀄 百搭大胡",
            goal = "4 人 112 张（万 / 条 / 筒 + 4 张红中），4 张红中全是万能百搭牌，可补任意牌张，七对、清一色等大胡更容易成型。",
            steps = listOf(
                "先看手里红中数量：红中能当任意花色、任意点数，也可单吊作将牌。",
                "吃、碰、杠规则与常规麻将一致，用红中补缺张把不成形的牌凑成面子。",
                "凑齐 4 组面子 + 1 对将即可胡，红中参与成牌时按红中癞子番种加番。",
                "摸到红中尽量留作听牌万能张，一张红中可同时听多门牌，大幅提高胡牌率。"
            ),
            combos = listOf(
                "红中百搭 / 七对 / 豪华七对 / 清一色 / 混一色 / 对对胡 / 杠上开花",
                "红中可替代任意非花牌，一张顶多门，胡牌时自动按最优番型结算"
            ),
            tips = listOf(
                "红中优先补刻子或凑将，别浪费在已经成形的顺子上。",
                "手里握 2 张以上红中时，冲七对或清一色胜率很高。",
                "听牌时算清剩余有效张数，顶栏「❓」随时查看番型表。"
            )
        ),
        TutorialGuide(
            modeId = "pdk-classic",
            title = "经典跑得快",
            badge = "⚡ 极速竞技",
            goal = "3 人各 16 张牌，黑桃 3 持有者先出；有牌必管、不能随便过牌，报单顶大，最快出完手牌者获胜。",
            steps = listOf(
                "持 ♠3 者先手，必须打出含 ♠3 的最小合法牌型；之后按「有牌必管」规则，能压必须压。",
                "按同牌型管牌：单张压单张、对子压对子、顺子压同长度顺子，炸弹可跨牌型压制。",
                "只剩最后一手牌时允许「少带」（如三带一可少带），手牌剩 1 张会报单，尽量顶大牌拦下家。",
                "谁先出完 16 张谁获胜，其余按剩余牌张数罚分，炸弹可翻倍。"
            ),
            combos = listOf(
                "单张 / 对子 / 三张 / 顺子 / 连对 / 三带一 / 三带二 / 炸弹（4 张同点）",
                "最后一手牌允许少带；有牌必管，仅在确实管不上时才可过牌"
            ),
            tips = listOf(
                "保留大单张与炸弹控报单，别把压轴大牌早早交出去。",
                "起手 ♠3 可用顺子或连对一次甩掉多张小牌，抢占先手节奏。",
                "留意谁报单、谁剩两手，顶住下家比自己抢跑更关键；顶栏「❓」随时回看。"
            )
        ),
        TutorialGuide(
            modeId = "zjh-classic",
            title = "欢乐炸金花",
            badge = "💎 心理博弈",
            goal = "3 人各发 3 张暗牌，通过闷跟、看牌、加注、开牌比胆识与牌力，共 10 轮一局，按牌型大小与筹码定胜负。",
            steps = listOf(
                "每人发 3 张暗牌：未看牌时可选「闷跟」按半注跟注，也可点「看牌」查看自己的三张牌。",
                "看牌后选择「跟注」「加注」「开牌」或「弃牌」；加注抬高奖池，逼对手亮牌或认输。",
                "点「开牌」与对手比三张牌型：豹子 > 顺金 > 金花 > 顺子 > 对子 > 单张，同型比点数。",
                "牌差也可以适度加注诈唬，但别上头；每轮结算后进入下一轮，10 轮比总成绩。"
            ),
            combos = listOf(
                "豹子（三张同点，AAA 最大） > 顺金（同花顺） > 金花（同花） > 顺子 > 对子 > 单张",
                "同牌型从 A 往 2 比点数；特殊顺子 A23 小于 234"
            ),
            tips = listOf(
                "闷跟只需半注，牌一般时闷跟更省筹码；看牌后再决定是否加注。",
                "拿到豹子或顺金可适度加注引对手跟注，牌小则控制投入、及时弃牌。",
                "连输时稳住注额别一把押光，心理战也要算账；顶栏「❓」随时查牌型表。"
            )
        ),
        TutorialGuide(
            modeId = "gd-classic",
            title = "经典掼蛋",
            badge = "🂡 2v2组队",
            goal = "4 人 2v2 组队（你与顶上对家为队友），两副牌 108 张每人 27 张，从打 2 起先出完争「头游」升级；双下 +3 / 单下 +2 / 保级 +1，败方合计双大王可抗贡。",
            steps = listOf(
                "开局按点数竖列理牌，同点数集中方便找炸弹与同花顺；红桃级牌为「✨ 逢人配」万能百搭（不可配王）。",
                "可出单张、对子、三带二、顺子、木板、钢板、同花顺与炸弹；善用「⚡ 同花顺 / 💣 炸弹」一键选牌快速组火力。",
                "与顶上对家配合：队友出完可触发「接风」直接拿回出牌权；自己牌顺就抢头游，牌差就帮队友顺牌、顶住对手。",
                "按头游 / 二游结算升级并进贡还贡，败方合计双大王可「抗贡」免进贡，先升过 A 获胜。"
            ),
            combos = listOf(
                "火力阶梯：四大天王 > 6+ 炸 > 同花顺 > 5 炸 > 4 炸 > 常规牌型",
                "常规牌：单张 / 对子 / 三张 / 三带二 / 顺子 / 木板 / 钢板；红桃级牌「逢人配」可配任意非王牌"
            ),
            tips = listOf(
                "逢人配优先补同花顺或 6 炸以上，别随便当单张打；按点数竖列理牌找火力更快。",
                "多用「⚡ 同花顺 / 💣 炸弹」一键选牌，残局留一手炸弹抢头游或替队友接风。",
                "进贡交最大非逢人配牌，败方双大王记得抗贡；顶栏「❓」随时查炸弹阶梯与升级规则。"
            )
        ),
        TutorialGuide(
            modeId = "rogue-woodcut",
            title = "木刻牌局肉鸽",
            badge = "🎴 无肝构筑",
            goal = "共 6 关（目标分 300 → 650 → 1200 → 2200 → 3800 → 6500），每关用最多 4 次出牌打够「目标分」即过关；零氪金零体力，单局约 10 分钟。",
            steps = listOf(
                "从底部 8 张手牌里点选 1~5 张凑扑克牌型（对子、两对、三条、顺子、同花、葫芦、四条、同花顺；单张也可出）。",
                "看中间实时预览「基础分 × 倍率 = 预估得分」，确认后点「出牌」结算；4 次出牌用完仍不够目标分即本局结束。",
                "牌不顺就点「弃牌换牌」（每关 3 次）换掉选中牌补新牌，不消耗出牌次数；点「清空」可重新选牌。",
                "过关后「三选一」挑 1 枚国风木刻印章（最多挂 5 枚），叠加 +基础分 / +倍率 / ×倍率，越打分越炸！"
            ),
            combos = listOf(
                "9 种牌型：单张 / 对子 / 两对 / 三条 / 顺子 / 同花 / 葫芦 / 四条 / 同花顺",
                "结算公式：（牌面基础分 + 印章基础分加成）× 总倍率，先加后乘；牌面点数 2~10 按点、J/Q/K=10、A=11"
            ),
            tips = listOf(
                "印章结算「先加后乘」：先拿 +基础分 再叠 ×倍率，后期分数滚雪球最爽。",
                "顺子 / 同花流配「🔗 连珠玉佩」「🌿 碧玉花枝」，对子 / 葫芦流配「🪙 双喜铜钱」「⚖️ 铁面判官」。",
                "刻意留 1 次弃牌触发「🍶 青铜酒爵」（每剩余 1 次弃牌总倍率 ×1.25）；点「📅 每日种子」与朋友用同一副牌堆比拼。"
            )
        )
    )

    private val BY_ID: Map<String, TutorialGuide> = GUIDES.associateBy { it.modeId }

    fun guideFor(modeId: String): TutorialGuide? = BY_ID[modeId]

    fun allGuides(): List<TutorialGuide> = GUIDES
}

/** 统一国风分步教学弹窗：4 张深绿金边分块卡片 + 统一 createQuemingDialog 呈现。 */
object GameTutorialUi {
    private const val PREFS_NAME = "queming_tutorials"
    private const val SEEN_PREFIX = "seen_"
    private val CIRCLED = arrayOf("①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧")
    private val HUB_SHORT_LABELS = mapOf(
        "ddz-classic" to "👑 斗地主",
        "ddz-laizi" to "✨ 癞子",
        "ddz-noshuffle" to "💣 不洗牌",
        "mj-sichuan" to "🌶️ 川麻",
        "mj-guangdong" to "🐎 广麻",
        "mj-hongzhong" to "🀄 红中",
        "pdk-classic" to "⚡ 跑得快",
        "zjh-classic" to "💎 炸金花",
        "gd-classic" to "🂡 掼蛋",
        "rogue-woodcut" to "🎴 肉鸽"
    )

    /** 展示单款玩法的完整分步教学；[firstTimeHint] 为真时在关闭后记为已读。 */
    fun showModeTutorial(ctx: Context, modeId: String, firstTimeHint: Boolean = false) {
        val guide = GameTutorials.guideFor(modeId) ?: return
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(12), ctx.dp(10))
            setBackgroundColor(0xFF0A2019.toInt())
        }
        appendTutorialBlocks(ctx, root, guide, firstTimeHint)
        val dialog = ctx.createQuemingDialog(
            title = "📖 ${guide.title}",
            contentView = maxHeightScrollView(ctx, 0.60f, 520, root),
            positiveText = if (firstTimeHint) "我知道了，开始！" else "明白了",
            positiveStyle = "gold"
        )
        if (firstTimeHint) {
            dialog.setOnDismissListener { markSeen(ctx, guide.modeId) }
        }
    }

    /**
     * 仅玩家首次进入「木刻牌局肉鸽」或「经典掼蛋」时自动弹出一次新手教学，
     * 点「我知道了，开始！」即记为已读，不再打扰。
     */
    fun showFirstTimeTutorialIfNeeded(ctx: Context, modeId: String) {
        if (modeId != "rogue-woodcut" && modeId != "gd-classic") return
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(SEEN_PREFIX + modeId, false)) return
        showModeTutorial(ctx, modeId, firstTimeHint = true)
    }

    /** 顶栏「📖 玩法教学馆」：10 款玩法一键切换，即时展示对应完整分步教学。 */
    fun showTutorialHub(ctx: Context) {
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(10), ctx.dp(8), ctx.dp(10), ctx.dp(8))
            setBackgroundColor(0xFF0A2019.toInt())
        }

        val selectorBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(8), ctx.dp(8), ctx.dp(8), ctx.dp(8))
            background = ctx.gradBg(0xFF123B2E.toInt(), 0xFF091D17.toInt(), 12, 0x55D4AF37, 1)
        }
        selectorBox.addView(TextView(ctx).apply {
            text = "🗂️ 选择玩法 · 10 款全收录"
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, ctx.dp(6))
        })
        val modeButtons = mutableMapOf<String, TextView>()
        val catalog = GAME_CATALOG
        var activeId = "rogue-woodcut"
        val contentHost = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val contentScroll = maxHeightScrollView(ctx, 0.46f, 380, contentHost).apply {
            setPadding(0, ctx.dp(8), 0, 0)
        }

        fun selectMode(id: String) {
            activeId = id
            val guide = GameTutorials.guideFor(id) ?: return
            modeButtons.forEach { (btnId, btn) ->
                val selected = btnId == activeId
                btn.setTextColor(if (selected) Palette.TEXT_DARK else Palette.GOLD_LIGHT)
                btn.background = if (selected) {
                    ctx.gradBg(0xFFF3D277.toInt(), 0xFFB8861B.toInt(), 9, 0xAAFFF2C6.toInt(), 1)
                } else {
                    ctx.roundBg(0x66000000, 9, 0x55D4AF37, 1)
                }
            }
            contentHost.removeAllViews()
            appendTutorialBlocks(ctx, contentHost, guide, firstTimeHint = false)
            contentScroll.post { contentScroll.scrollTo(0, 0) }
        }

        for (rowStart in catalog.indices step 5) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, ctx.dp(4), 0, 0)
            }
            catalog.drop(rowStart).take(5).forEachIndexed { idx, m ->
                val btn = ctx.makeStyledButton(
                    HUB_SHORT_LABELS[m.id] ?: m.emblem + " " + m.title,
                    "dark", 9.5f
                ) { selectMode(m.id) }.apply {
                    setPadding(ctx.dp(3), ctx.dp(7), ctx.dp(3), ctx.dp(7))
                    isSingleLine = true
                }
                modeButtons[m.id] = btn
                row.addView(btn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) leftMargin = ctx.dp(4)
                })
            }
            selectorBox.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        root.addView(selectorBox, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        root.addView(contentScroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        selectMode(activeId)

        ctx.createQuemingDialog(
            title = "📖 玩法教学馆",
            contentView = root,
            positiveText = "我知道了，开始！",
            positiveStyle = "gold"
        )
    }

    /** 自适应高度且不超过安全上限的滚动容器，保证竖屏大厅与横屏牌桌都完整可滚览。 */
    private fun maxHeightScrollView(ctx: Context, screenRatio: Float, maxDp: Int, content: View): ScrollView {
        val maxH = (ctx.resources.displayMetrics.heightPixels * screenRatio).toInt()
            .coerceAtMost(ctx.dp(maxDp)).coerceAtLeast(ctx.dp(160))
        return object : ScrollView(ctx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val mode = MeasureSpec.getMode(heightMeasureSpec)
                val size = MeasureSpec.getSize(heightMeasureSpec)
                val capped = if (mode == MeasureSpec.UNSPECIFIED || (mode == MeasureSpec.AT_MOST && size > maxH)) {
                    MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST)
                } else heightMeasureSpec
                super.onMeasure(widthMeasureSpec, capped)
            }
        }.apply {
            addView(content, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    private fun markSeen(ctx: Context, modeId: String) {
        try {
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(SEEN_PREFIX + modeId, true).apply()
        } catch (_: Throwable) {}
    }

    private fun appendTutorialBlocks(
        ctx: Context,
        host: LinearLayout,
        guide: TutorialGuide,
        firstTimeHint: Boolean
    ) {
        if (firstTimeHint) {
            host.addView(TextView(ctx).apply {
                text = "✨ 新手教学 · 首次进入自动弹出，点「我知道了，开始！」后不再打扰"
                setTextColor(0xFFFDE047.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(null, Typeface.BOLD)
                setPadding(ctx.dp(10), ctx.dp(7), ctx.dp(10), ctx.dp(7))
                background = ctx.roundBg(0x44D4AF37, 10, 0x88D4AF37.toInt(), 1)
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = ctx.dp(8) })
        }
        addBlock(ctx, host, "🎯 本局目标 · ${guide.badge}", listOf(guide.goal))
        addBlock(
            ctx, host, "🃏 怎么玩 · 分步教学",
            guide.steps.mapIndexed { idx, s ->
                val num = CIRCLED.getOrElse(idx) { "${idx + 1}." }
                "$num $s"
            }
        )
        addBlock(ctx, host, "🀄 牌型与核心规则", guide.combos.map { "• $it" })
        addBlock(ctx, host, "💡 新手技巧与进阶", guide.tips.map { "• $it" })
    }

    private fun addBlock(ctx: Context, host: LinearLayout, heading: String, lines: List<String>) {
        val block = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dp(11), ctx.dp(9), ctx.dp(11), ctx.dp(10))
            background = ctx.gradBg(0xFF123B2E.toInt(), 0xFF091D17.toInt(), 12, 0x66D4AF37, 1)
        }
        block.addView(TextView(ctx).apply {
            text = heading
            setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, ctx.dp(6))
        })
        block.addView(View(ctx).apply { setBackgroundColor(0x55D4AF37) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
                bottomMargin = ctx.dp(6)
            })
        lines.forEach { line ->
            block.addView(TextView(ctx).apply {
                text = line
                setTextColor(Palette.TEXT_MAIN)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setLineSpacing(ctx.dp(3).toFloat(), 1f)
                setPadding(0, 0, 0, ctx.dp(5))
            })
        }
        host.addView(block, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = ctx.dp(8) })
    }
}
