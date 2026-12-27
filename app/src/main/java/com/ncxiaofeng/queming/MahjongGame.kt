package com.ncxiaofeng.queming

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

data class MjTile(val id: Int, val suit: String, val v: Int, val code: String)
data class MjMeld(val type: String, val tiles: List<MjTile>)
data class MjTingInfo(val code: String, val label: String, val remain: Int, val fanName: String, val fan: Int)

object MjRules {
    val CN_NUM = arrayOf("", "一", "二", "三", "四", "五", "六", "七", "八", "九")
    val HONORS = mapOf(1 to "东", 2 to "南", 3 to "西", 4 to "北", 5 to "中", 6 to "发", 7 to "白")
    private val SUIT_ORDER = mapOf("wan" to 1, "tiao" to 2, "tong" to 3, "zi" to 4)

    fun createWall(mode: String): MutableList<MjTile> {
        val list = mutableListOf<MjTile>()
        var id = 1
        for (s in listOf("wan", "tiao", "tong")) {
            for (v in 1..9) repeat(4) { list.add(MjTile(id++, s, v, "${s}_$v")) }
        }
        if (mode == "mj-guangdong") {
            for (v in 1..7) repeat(4) { list.add(MjTile(id++, "zi", v, "zi_$v")) }
        } else if (mode == "mj-hongzhong") {
            repeat(4) { list.add(MjTile(id++, "zi", 5, "zi_5")) }
        }
        list.shuffle()
        return list
    }

    fun sortHand(hand: MutableList<MjTile>, laiziCode: String?, queSuit: String? = null): MutableList<MjTile> {
        // 癞子最左 < 非定缺常规花色（万→条→筒→字，点数升序） < 定缺花色最右（点数升序）
        fun group(t: MjTile): Int = when {
            laiziCode != null && t.code == laiziCode -> 0
            queSuit != null && t.suit == queSuit -> 2
            else -> 1
        }
        hand.sortWith(compareBy<MjTile> { group(it) }
            .thenBy { SUIT_ORDER[it.suit] ?: 9 }
            .thenBy { it.v })
        return hand
    }

    fun tileLabel(t: MjTile): String = when (t.suit) {
        "wan" -> "${CN_NUM[t.v]}万"
        "tiao" -> "${t.v}条"
        "tong" -> "${t.v}筒"
        else -> HONORS[t.v] ?: "字"
    }

    fun canHu(tiles: List<MjTile>, queSuit: String?, laiziCode: String?): Boolean {
        if (tiles.size % 3 != 2) return false
        if (queSuit != null && tiles.any { it.suit == queSuit }) return false
        var wild = 0
        val counts = mutableMapOf<String, Int>()
        for (t in tiles) {
            if (laiziCode != null && t.code == laiziCode) wild++
            else counts[t.code] = (counts[t.code] ?: 0) + 1
        }
        if (tiles.size == 14) {
            val odd = counts.values.count { it % 2 == 1 }
            if (odd <= wild && (wild - odd) % 2 == 0) return true
        }
        val keys = counts.keys.toList()
        for (k in keys) {
            val c = counts[k] ?: 0
            if (c >= 2) {
                counts[k] = c - 2
                if (canFormMelds(counts, wild)) return true
                counts[k] = c
            } else if (c == 1 && wild >= 1) {
                counts[k] = 0
                if (canFormMelds(counts, wild - 1)) return true
                counts[k] = 1
            }
        }
        if (wild >= 2 && canFormMelds(counts, wild - 2)) return true
        return false
    }

    private fun canFormMelds(counts: MutableMap<String, Int>, wild: Int): Boolean {
        val keys = counts.filterValues { it > 0 }.keys.sorted()
        if (keys.isEmpty()) return wild % 3 == 0
        val first = keys[0]
        val parts = first.split("_")
        val suit = parts[0]
        val v = parts[1].toInt()
        val cnt = counts[first] ?: 0

        if (cnt >= 3) {
            counts[first] = cnt - 3
            if (canFormMelds(counts, wild)) return true
            counts[first] = cnt
        }
        if (cnt == 2 && wild >= 1) {
            counts[first] = 0
            if (canFormMelds(counts, wild - 1)) return true
            counts[first] = 2
        }
        if (cnt == 1 && wild >= 2) {
            counts[first] = 0
            if (canFormMelds(counts, wild - 2)) return true
            counts[first] = 1
        }
        if (suit != "zi" && v <= 7) {
            val k2 = "${suit}_${v + 1}"
            val k3 = "${suit}_${v + 2}"
            val c2 = counts[k2] ?: 0
            val c3 = counts[k3] ?: 0
            val need = (if (c2 > 0) 0 else 1) + (if (c3 > 0) 0 else 1)
            if (need <= wild) {
                counts[first] = cnt - 1
                if (c2 > 0) counts[k2] = c2 - 1
                if (c3 > 0) counts[k3] = c3 - 1
                val ok = canFormMelds(counts, wild - need)
                counts[first] = cnt
                if (c2 > 0) counts[k2] = c2
                if (c3 > 0) counts[k3] = c3
                if (ok) return true
            }
        }
        return false
    }

    fun evaluateFan(tiles: List<MjTile>, melds: List<MjMeld>, laiziCode: String?): Pair<String, Int> {
        val all = tiles + melds.flatMap { it.tiles }
        val nonWild = all.filter { laiziCode == null || it.code != laiziCode }
        val suits = nonWild.map { it.suit }.toSet()
        val isQingYiSe = suits.size == 1 && suits.first() != "zi"

        // Check 7 pairs / 龙七对
        var isSevenPairs = false
        var hasQuad = false
        if (tiles.size == 14) {
            var wild = 0
            val counts = mutableMapOf<String, Int>()
            for (t in tiles) {
                if (laiziCode != null && t.code == laiziCode) wild++
                else counts[t.code] = (counts[t.code] ?: 0) + 1
            }
            val odd = counts.values.count { it % 2 == 1 }
            if (odd <= wild && (wild - odd) % 2 == 0) {
                isSevenPairs = true
                hasQuad = counts.values.any { it >= 4 }
            }
        }
        // Check 碰碰胡 (all triplets + pair, no chi melds)
        val noChi = melds.none { it.type == "chi" }
        val nonWildHand = tiles.filter { laiziCode == null || it.code != laiziCode }
        val handFreq = nonWildHand.groupingBy { it.code }.eachCount()
        val isPengPeng = noChi && !isSevenPairs && handFreq.values.count { it == 2 } <= 1 && handFreq.values.none { it == 1 }

        return when {
            isQingYiSe && isSevenPairs -> "清七对" to 8
            isQingYiSe && isPengPeng -> "清对" to 6
            isQingYiSe -> "清一色" to 4
            isSevenPairs && hasQuad -> "龙七对" to 4
            isSevenPairs -> "七对" to 2
            isPengPeng -> "碰碰胡" to 2
            else -> "平胡" to 1
        }
    }

    fun getTingSuggestions(
        hand: List<MjTile>,
        melds: List<MjMeld>,
        queSuit: String?,
        laiziCode: String?,
        mode: String,
        visibleCounts: Map<String, Int>
    ): List<MjTingInfo> {
        if (hand.size % 3 != 1) return emptyList()
        if (queSuit != null && hand.any { it.suit == queSuit }) return emptyList()
        val pool = mutableListOf<MjTile>()
        var tid = -1
        for (s in listOf("wan", "tiao", "tong")) {
            if (s == queSuit) continue
            for (v in 1..9) pool.add(MjTile(tid--, s, v, "${s}_$v"))
        }
        if (mode == "mj-guangdong") {
            for (v in 1..7) pool.add(MjTile(tid--, "zi", v, "zi_$v"))
        } else if (mode == "mj-hongzhong") {
            pool.add(MjTile(tid--, "zi", 5, "zi_5"))
        }
        val res = mutableListOf<MjTingInfo>()
        for (cand in pool) {
            val test = hand + cand
            if (canHu(test, queSuit, laiziCode)) {
                val rem = (4 - (visibleCounts[cand.code] ?: 0)).coerceAtLeast(0)
                val (fn, fv) = evaluateFan(test, melds, laiziCode)
                res.add(MjTingInfo(cand.code, tileLabel(cand), rem, fn, fv))
            }
        }
        return res
    }

    fun isTing(hand: List<MjTile>, queSuit: String?, laiziCode: String?, mode: String): Boolean =
        getTingSuggestions(hand, emptyList(), queSuit, laiziCode, mode, emptyMap()).isNotEmpty()

    fun findChiOptions(hand: List<MjTile>, tile: MjTile): List<Pair<MjTile, MjTile>> {
        if (tile.suit == "zi") return emptyList()
        val s = tile.suit; val v = tile.v
        val out = mutableListOf<Pair<MjTile, MjTile>>()
        fun findV(x: Int) = hand.firstOrNull { it.suit == s && it.v == x }
        if (v >= 3) {
            val a = findV(v - 2); val b = findV(v - 1)
            if (a != null && b != null) out.add(a to b)
        }
        if (v in 2..8) {
            val a = findV(v - 1); val b = findV(v + 1)
            if (a != null && b != null) out.add(a to b)
        }
        if (v <= 7) {
            val a = findV(v + 1); val b = findV(v + 2)
            if (a != null && b != null) out.add(a to b)
        }
        return out
    }
}

class MahjongTableView(
    context: Context,
    private val getNickname: () -> String,
    private val getCoins: () -> Int = { 10000 },
    private val isMultiplayer: () -> Boolean = { false },
    private val isHost: () -> Boolean = { false },
    private val onSendGameAction: (JSONObject) -> Unit = {},
    private val onBackLobby: () -> Unit = {},
    private val onToast: (String) -> Unit,
    private val onSendTableChat: (String) -> Unit,
    private val onGameOver: (won: Boolean, desc: String, delta: Int) -> Unit
) : FrameLayout(context) {

    private val handler = Handler(Looper.getMainLooper())
    private var mode = "mj-sichuan"
    private var wall = mutableListOf<MjTile>()
    private val hands = Array(4) { mutableListOf<MjTile>() }
    private val melds = Array(4) { mutableListOf<MjMeld>() }
    private val seatDiscards = Array(4) { mutableListOf<MjTile>() }
    private var lastDiscardSeat = -1
    private val que = arrayOfNulls<String>(4)
    private val winners = mutableSetOf<Int>()
    private var turn = 0
    private var phase = "idle"
    private var selectedId: Int? = null
    // 四枚交互减负快捷开关（仅影响本局操作，不进入断点协议）
    private var autoHu = false
    private var autoMoQie = false
    private var noClaim = false
    private var autoPass = false
    private var lastDrawnTileId = -1
    private var autoMoQieRunnable: Runnable? = null
    private val toggleBtns = mutableMapOf<String, TextView>()
    private var pendingTile: MjTile? = null
    private var pendingSeat = -1
    private var pendingCanHu = false
    private var pendingCanPong = false
    private var pendingCanKong = false
    private var pendingChiOptions: List<Pair<MjTile, MjTile>> = emptyList()
    private var pendingHuSeats: List<Int> = emptyList()
    private var pendingIsRobKong = false
    private var pendingKongSeat = -1
    private var pendingKongCode: String? = null
    private var laiziCode: String? = null
    private val swapSelectedIds = mutableSetOf<Int>()
    private val swapBar = LinearLayout(context)
    private val tvTingBar = TextView(context)
    private val burstFx = BurstFxView(context)
    /** 本局轻量牌谱步进流（仅终局写入 .qmr，不参与任何玩法/联机/存档协议） */
    private val replaySteps = mutableListOf<ReplayStep>()

    private val tvMode = TextView(context)
    private val tvLaizi = TextView(context)
    private val btnMute = TextView(context)
    private val playerAvatar = AvatarView(context)
    private val tvMyName = TextView(context)
    private val tvMyCoins = TextView(context)
    private val tvMyQue = TextView(context)

    // Opponent seat UI (1=Right/South, 2=Top/North, 3=Left/West)
    private val topTileWall = LinearLayout(context)
    private val leftTileWall = LinearLayout(context)
    private val rightTileWall = LinearLayout(context)
    private val tvTopMeta = TextView(context)
    private val tvTopQue = TextView(context)
    private val tvLeftMeta = TextView(context)
    private val tvLeftQue = TextView(context)
    private val tvRightMeta = TextView(context)
    private val tvRightQue = TextView(context)

    // Center Compass + 4-Zone Discard Rivers
    private val tvCompassWall = TextView(context)
    private val tvArrowTop = TextView(context)
    private val tvArrowBot = TextView(context)
    private val tvArrowLeft = TextView(context)
    private val tvArrowRight = TextView(context)
    private val riverTop = LinearLayout(context)
    private val riverBot = LinearLayout(context)
    private val riverLeft = LinearLayout(context)
    private val riverRight = LinearLayout(context)

    // Spotlight latest discarded tile & floating chat bubble & bars
    private val spotlightBox = FrameLayout(context)
    private var spotlightHideRunnable: Runnable? = null
    private val tvTurnStatus = TextView(context)
    private val tvChatBubble = TextView(context)
    private val dingqueBar = LinearLayout(context)
    private val actionBar = LinearLayout(context)
    private val bottomHandContainer = LinearLayout(context)
    private val meldBox = LinearLayout(context)
    private val handRow = LinearLayout(context)

    private var lastBuiltWidth = -1
    private var pendingDealAnim = false
    private var bubbleHideRunnable: Runnable? = null
    private var lastSyncId = 0L
    private var syncSeq = 0

    /** 内层内容容器：根节点绿绒背景全出血，仅此容器避让横屏挖孔安全区。 */
    private val innerContainer = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
    }

    fun setSafeAreaInsets(left: Int, right: Int) {
        setPadding(0, 0, 0, 0)
        innerContainer.setPadding(left.coerceAtLeast(0), 0, right.coerceAtLeast(0), 0)
    }

    /** 统一国风金/翡翠高亮态：开启为翡翠底+金边，关闭为暗金底+淡金边。 */
    private fun refreshToggleBars() {
        val states = mapOf(
            "autoHu" to autoHu,
            "autoMoQie" to autoMoQie,
            "noClaim" to noClaim,
            "autoPass" to autoPass
        )
        states.forEach { (key, on) ->
            toggleBtns[key]?.apply {
                if (on) {
                    setTextColor(Palette.GOLD_LIGHT)
                    background = context.gradBg(0xFF1F8E66.toInt(), 0xFF115B40.toInt(), 8, Palette.GOLD_MAIN, 1)
                } else {
                    setTextColor(0x99F8E3A3.toInt())
                    background = context.roundBg(0x77071814.toInt(), 8, 0x55D4AF37, 1)
                }
            }
        }
    }

    private fun cancelAutoMoQie() {
        autoMoQieRunnable?.let { handler.removeCallbacks(it) }
        autoMoQieRunnable = null
    }

    /** 玩家当前存在可胡或可暗杠/补杠时，摸切不自动打牌。 */
    private fun playerCanHuOrKong(): Boolean {
        if (MjRules.canHu(hands[0], que[0], laiziCode)) return true
        val hasAnKong = hands[0].groupingBy { it.code }.eachCount().entries.any { (c, cnt) ->
            cnt == 4 && hands[0].firstOrNull { it.code == c }?.suit != que[0]
        }
        val hasBuKong = melds[0].any { ml ->
            ml.type == "pong" && hands[0].any { it.code == ml.tiles.firstOrNull()?.code }
        }
        return hasAnKong || hasBuKong
    }

    private fun scheduleAutoMoQieIfNeeded() {
        cancelAutoMoQie()
        if (!autoMoQie || phase != "player_discard" || turn != 0) return
        val drawnId = lastDrawnTileId
        if (drawnId < 0 || hands[0].none { it.id == drawnId }) return
        if (selectedId != null || playerCanHuOrKong()) return
        val r = Runnable {
            autoMoQieRunnable = null
            if (!autoMoQie || phase != "player_discard" || turn != 0 || selectedId != null) return@Runnable
            if (playerCanHuOrKong()) return@Runnable
            // 定缺未打完时优先打缺门牌，避免被 discardPlayerTile 拒绝
            val target = if (que[0] != null && hands[0].any { it.suit == que[0] }) {
                hands[0].first { it.suit == que[0] }
            } else {
                hands[0].firstOrNull { it.id == drawnId }
            }
            if (target != null) discardPlayerTile(target.id)
        }
        autoMoQieRunnable = r
        handler.postDelayed(r, 320L)
    }

    private fun onAutoHuChanged() {
        cancelAutoMoQie()
        if (autoHu && phase == "player_discard" && turn == 0 && MjRules.canHu(hands[0], que[0], laiziCode)) {
            declareHu(0, true)
        }
    }

    private fun selectedCode(): String? = selectedId?.let { id -> hands[0].firstOrNull { it.id == id }?.code }

    private fun compactBtn(label: String, style: String, spSize: Float, onClick: () -> Unit): TextView =
        context.makeStyledButton(label, style, spSize, onClick).apply {
            setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
            includeFontPadding = false
            minHeight = 0
            minimumHeight = 0
        }

    private fun makeQueBadge(): TextView = TextView(context).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER
        includeFontPadding = false
        setPadding(context.dp(4), context.dp(1), context.dp(4), context.dp(1))
        background = context.roundBg(0xFFDC2626.toInt(), 99, 0xFFFDE047.toInt(), 1)
        visibility = View.GONE
    }

    private fun makeOppCard(presetIdx: Int, metaTv: TextView, queTv: TextView): FrameLayout {
        val wrap = FrameLayout(context).apply { clipChildren = false; clipToPadding = false }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(context.dp(5), context.dp(4), context.dp(5), context.dp(4))
            background = context.roundBg(0xAA071D16.toInt(), 8, 0x66D4AF37, 1)
        }
        card.addView(AvatarView(context, fixedPresetIdx = presetIdx), LinearLayout.LayoutParams(context.dp(30), context.dp(30)))
        metaTv.apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); gravity = Gravity.CENTER
            includeFontPadding = false; setPadding(0, context.dp(2), 0, 0)
        }
        card.addView(metaTv)
        wrap.addView(card, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(4); rightMargin = context.dp(4)
        })
        queTv.apply {
            setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; includeFontPadding = false
            setPadding(context.dp(4), context.dp(1), context.dp(4), context.dp(1))
            background = context.roundBg(0xFFDC2626.toInt(), 99, 0xFFFDE047.toInt(), 1)
            visibility = View.GONE
        }
        wrap.addView(queTv, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
        return wrap
    }

    init {
        setPadding(0, 0, 0, 0)
        background = context.gradBg(0xFF155D47.toInt(), 0xFF0A382A.toInt(), 0, 0x44D4AF37, 0)
        clipChildren = false
        clipToPadding = false
        addView(innerContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // 1. Top-Left Controls: Home | Mute | ❓ | Mode | Laizi
        val topLeftBar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val btnHome = compactBtn("🏠", "dark", 11f) { onBackLobby() }
        btnMute.apply {
            text = if (SoundFx.muted) "🔇" else "🔊"
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(context.dp(7), context.dp(4), context.dp(7), context.dp(4)); includeFontPadding = false
            background = context.roundBg(0x66000000, 10, 0x55D4AF37, 1)
            setOnClickListener {
                SoundFx.muted = !SoundFx.muted
                text = if (SoundFx.muted) "🔇" else "🔊"
            }
        }
        tvMode.apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); setTypeface(null, Typeface.BOLD)
            setPadding(context.dp(7), context.dp(3), context.dp(7), context.dp(3)); includeFontPadding = false
            background = context.roundBg(0x77000000, 99, 0x66D4AF37, 1)
        }
        tvLaizi.apply {
            text = "🀄 赖:红中"; setTextColor(0xFFFEF08A.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f); setTypeface(null, Typeface.BOLD)
            setPadding(context.dp(6), context.dp(2), context.dp(6), context.dp(2)); includeFontPadding = false
            background = context.roundBg(0x55FACC15, 99, 0xAAFEF08A.toInt(), 1); visibility = View.GONE
        }
        topLeftBar.addView(btnHome)
        topLeftBar.addView(btnMute, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
        topLeftBar.addView(compactBtn("❓", "dark", 11f) {
            GameTutorialUi.showModeTutorial(context, mode)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
        topLeftBar.addView(tvMode, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(5) })
        topLeftBar.addView(tvLaizi, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
        innerContainer.addView(topLeftBar, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            leftMargin = context.dp(8); topMargin = context.dp(6)
        })

        // 2. Top-Right Controls: Chat | Restart
        val topRightBar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val btnChat = compactBtn("💬", "jade", 11f) { openMjChat() }
        val btnRestart = compactBtn("重开", "dark", 10.5f) { startGame(mode) }
        topRightBar.addView(btnChat)
        topRightBar.addView(btnRestart, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(4) })
        innerContainer.addView(topRightBar, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            rightMargin = context.dp(8); topMargin = context.dp(6)
        })

        // 2b. 四枚紧凑快捷开关（右上悬浮竖列，不占牌河与手牌高度）
        val quickToggleBar = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        fun addQuickToggle(key: String, label: String, onClick: () -> Unit) {
            val tv = TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                includeFontPadding = false
                isSingleLine = true
                setPadding(context.dp(5), context.dp(1), context.dp(5), context.dp(1))
                setOnClickListener { onClick() }
            }
            quickToggleBar.addView(tv, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { if (toggleBtns.isNotEmpty()) topMargin = context.dp(2) })
            toggleBtns[key] = tv
        }
        addQuickToggle("autoHu", "🏆自胡") {
            autoHu = !autoHu; refreshToggleBars(); onAutoHuChanged()
        }
        addQuickToggle("autoMoQie", "🀄摸切") {
            autoMoQie = !autoMoQie; refreshToggleBars(); scheduleAutoMoQieIfNeeded()
        }
        addQuickToggle("noClaim", "🚫免碰") {
            noClaim = !noClaim; refreshToggleBars()
        }
        addQuickToggle("autoPass", "⏭自动过") {
            autoPass = !autoPass; refreshToggleBars()
        }
        innerContainer.addView(quickToggleBar, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            rightMargin = context.dp(8); topMargin = context.dp(30)
        })
        refreshToggleBars()

        // 3. Top Seat (North, seat 2): Green-backed tiles centered + Avatar card on right of tiles
        val topSeatRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        topTileWall.apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        topSeatRow.addView(topTileWall)
        topSeatRow.addView(makeOppCard(2, tvTopMeta, tvTopQue), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(10) })
        innerContainer.addView(topSeatRow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = context.dp(5)
        })

        // 4. Left Seat (West, seat 3): Avatar on far left + vertical slim tile rail
        val leftSeatRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        leftTileWall.apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        leftSeatRow.addView(makeOppCard(5, tvLeftMeta, tvLeftQue))
        leftSeatRow.addView(leftTileWall, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(6) })
        innerContainer.addView(leftSeatRow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = context.dp(8); bottomMargin = context.dp(18)
        })

        // 5. Right Seat (South, seat 1): vertical slim tile rail + Avatar on far right
        val rightSeatRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        rightTileWall.apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        rightSeatRow.addView(rightTileWall, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = context.dp(6) })
        rightSeatRow.addView(makeOppCard(1, tvRightMeta, tvRightQue))
        innerContainer.addView(rightSeatRow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL).apply {
            rightMargin = context.dp(8); bottomMargin = context.dp(18)
        })

        // 6. Center Arena: Compass Hub + 4-Zone Discard Rivers
        val centerArea = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        // Top seat discards (above compass)
        riverTop.apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; minimumHeight = context.dp(34) }
        centerArea.addView(riverTop)

        // Middle row: Left discards | Center Compass | Right discards
        val midRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        riverLeft.apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END; minimumWidth = context.dp(108) }
        riverRight.apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.START; minimumWidth = context.dp(108) }

        val compass = FrameLayout(context).apply {
            background = context.roundBg(0xDD0B3345.toInt(), 10, 0xAA38BDF8.toInt(), 2)
            elevation = context.dp(4).toFloat()
        }
        tvCompassWall.apply {
            setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; includeFontPadding = false
            setPadding(context.dp(4), context.dp(2), context.dp(4), context.dp(2))
            background = context.roundBg(0xFF061A24.toInt(), 5, 0x6638BDF8, 1)
        }
        fun arrowView(sym: String) = TextView(context).apply {
            text = sym; setTextColor(0x5594A3B8); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); includeFontPadding = false
        }
        tvArrowTop.text = "▲"; tvArrowTop.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); tvArrowTop.includeFontPadding = false
        tvArrowBot.text = "▼"; tvArrowBot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); tvArrowBot.includeFontPadding = false
        tvArrowLeft.text = "◄"; tvArrowLeft.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); tvArrowLeft.includeFontPadding = false
        tvArrowRight.text = "►"; tvArrowRight.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); tvArrowRight.includeFontPadding = false

        compass.addView(tvCompassWall, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        compass.addView(tvArrowTop, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = context.dp(1) })
        compass.addView(tvArrowBot, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = context.dp(1) })
        compass.addView(tvArrowLeft, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = context.dp(2) })
        compass.addView(tvArrowRight, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = context.dp(2) })

        midRow.addView(riverLeft, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = context.dp(8) })
        midRow.addView(compass, LinearLayout.LayoutParams(context.dp(56), context.dp(56)))
        midRow.addView(riverRight, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(8) })
        centerArea.addView(midRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(4); bottomMargin = context.dp(4)
        })

        // Bottom seat discards (below compass)
        riverBot.apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; minimumHeight = context.dp(34) }
        centerArea.addView(riverBot)

        innerContainer.addView(centerArea, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            bottomMargin = context.dp(26)
        })

        // 7. Bottom-Left Self Profile Card (Avatar + 庄 + 缺 + Coins + Name)
        val selfWrap = FrameLayout(context).apply { clipChildren = false; clipToPadding = false }
        val selfCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(context.dp(6), context.dp(4), context.dp(6), context.dp(4))
            background = context.roundBg(0xBB071D16.toInt(), 9, Palette.GOLD_MAIN, 1)
        }
        selfCard.addView(playerAvatar, LinearLayout.LayoutParams(context.dp(36), context.dp(36)))
        tvMyCoins.apply {
            setTextColor(0xFFFCD34D.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f); setTypeface(null, Typeface.BOLD)
            includeFontPadding = false; setPadding(0, context.dp(2), 0, 0)
        }
        tvMyName.apply {
            setTextColor(Palette.TEXT_MAIN); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); includeFontPadding = false
        }
        selfCard.addView(tvMyCoins)
        selfCard.addView(tvMyName)
        selfWrap.addView(selfCard, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(4); rightMargin = context.dp(4)
        })
        tvMyQue.apply {
            setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f); setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; includeFontPadding = false
            setPadding(context.dp(4), context.dp(1), context.dp(4), context.dp(1))
            background = context.roundBg(0xFFDC2626.toInt(), 99, 0xFFFDE047.toInt(), 1)
            visibility = View.GONE
        }
        selfWrap.addView(tvMyQue, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
        innerContainer.addView(selfWrap, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = context.dp(8); bottomMargin = context.dp(6)
        })

        // 8. Bottom Hand + Melds (Single-Row auto-scaled right beside self profile card!)
        bottomHandContainer.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
            setPadding(context.dp(74), context.dp(12), context.dp(8), context.dp(6))
            clipChildren = false
            clipToPadding = false
        }
        meldBox.apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
        handRow.apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM; clipChildren = false }
        bottomHandContainer.addView(meldBox)
        bottomHandContainer.addView(handRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(6) })
        innerContainer.addView(bottomHandContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        // 9. Floating Status Pill + Dingque Bar + Action Bar (float cleanly above hand!)
        val floatCenterStack = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        }
        tvTurnStatus.apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); includeFontPadding = false
            setPadding(context.dp(10), context.dp(2), context.dp(10), context.dp(2))
            background = context.roundBg(0x88000000.toInt(), 99, 0x55D4AF37, 1)
        }
        dingqueBar.apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(context.dp(10), context.dp(5), context.dp(10), context.dp(5))
            background = context.roundBg(0xDD061C15.toInt(), 12, Palette.GOLD_MAIN, 1)
            visibility = View.GONE
            addView(TextView(context).apply {
                text = "请定缺："; setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f); setTypeface(null, Typeface.BOLD)
            })
            addView(compactBtn("缺万", "crimson", 11.5f) { chooseQue("wan") }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(6) })
            addView(compactBtn("缺条", "jade", 11.5f) { chooseQue("tiao") }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(6) })
            addView(compactBtn("缺筒", "gold", 11.5f) { chooseQue("tong") }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(6) })
        }
        swapBar.apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(context.dp(10), context.dp(5), context.dp(10), context.dp(5))
            background = context.roundBg(0xDD061C15.toInt(), 12, Palette.GOLD_MAIN, 1)
            visibility = View.GONE
            addView(TextView(context).apply {
                text = "🔄 换三张：选3张同花色 "; setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f); setTypeface(null, Typeface.BOLD)
            })
            addView(compactBtn("确认换三张", "gold", 11.5f) { confirmSwap3() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(6) })
        }
        tvTingBar.apply {
            setTextColor(0xFFFEF08A.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); setTypeface(null, Typeface.BOLD)
            setPadding(context.dp(10), context.dp(3), context.dp(10), context.dp(3))
            background = context.roundBg(0xDD07281F.toInt(), 10, 0xFFFACC15.toInt(), 1)
            visibility = View.GONE
        }
        actionBar.apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, context.dp(3), 0, 0) }
        floatCenterStack.addView(tvTurnStatus)
        floatCenterStack.addView(tvTingBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(3) })
        floatCenterStack.addView(swapBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(4) })
        floatCenterStack.addView(dingqueBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(4) })
        floatCenterStack.addView(actionBar)
        innerContainer.addView(floatCenterStack, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = context.dp(74)
        })

        // 10. Floating Discard Spotlight (shows enlarged newly discarded tile briefly!)
        spotlightBox.apply {
            setPadding(context.dp(5), context.dp(5), context.dp(5), context.dp(5))
            background = context.roundBg(0xDDFFFBEB.toInt(), 9, Palette.GOLD_MAIN, 2)
            elevation = context.dp(12).toFloat()
            visibility = View.GONE
        }
        innerContainer.addView(spotlightBox, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            bottomMargin = context.dp(26)
        })

        // 11. Floating Chat Bubble
        tvChatBubble.apply {
            setTextColor(Palette.TEXT_DARK); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); setTypeface(null, Typeface.BOLD)
            setPadding(context.dp(10), context.dp(4), context.dp(10), context.dp(4))
            background = context.roundBg(0xFFF8E3A3.toInt(), 11, Palette.GOLD_MAIN, 1)
            elevation = context.dp(13).toFloat()
            visibility = View.GONE
        }
        innerContainer.addView(tvChatBubble, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = context.dp(44)
        })
        innerContainer.addView(burstFx, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && w != lastBuiltWidth && hands[0].isNotEmpty()) {
            post { renderAll() }
        }
    }

    private fun openMjChat() {
        context.showQuickChatDialog(
            onSendPhrase = { phrase ->
                VoiceEngine.playQuickPhrase(phrase, 0)
                showChatBubble(getNickname(), phrase.text)
                onSendTableChat(phrase.text)
                if (!isMultiplayer()) {
                    handler.postDelayed({
                        showChatBubble("南·明月", phrase.aiReply)
                        VoiceEngine.speakTts(phrase.aiReply, 1)
                    }, 950L)
                }
            },
            onSendCustom = { msg ->
                VoiceEngine.speakTts(msg, 0)
                showChatBubble(getNickname(), msg)
                onSendTableChat(msg)
            }
        )
    }

    fun showChatBubble(sender: String, text: String) {
        bubbleHideRunnable?.let { handler.removeCallbacks(it) }
        tvChatBubble.animate().cancel()
        tvChatBubble.text = "💬 $sender：$text"
        tvChatBubble.visibility = View.VISIBLE
        tvChatBubble.alpha = 0f
        tvChatBubble.animate().alpha(1f).setDuration(150L).start()
        val hide = Runnable {
            tvChatBubble.animate().alpha(0f).setDuration(250L).withEndAction { tvChatBubble.visibility = View.GONE }.start()
        }
        bubbleHideRunnable = hide
        handler.postDelayed(hide, 3200L)
    }

    private fun showDiscardSpotlight(seat: Int, tile: MjTile) {
        spotlightHideRunnable?.let { handler.removeCallbacks(it) }
        spotlightBox.removeAllViews()
        spotlightBox.addView(buildTileView(tile, context.dp(38), context.dp(52), false, true))
        val lp = spotlightBox.layoutParams as LayoutParams
        lp.gravity = when (seat) {
            2 -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
            3 -> Gravity.START or Gravity.CENTER_VERTICAL
            1 -> Gravity.END or Gravity.CENTER_VERTICAL
            else -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
        lp.topMargin = if (seat == 2) context.dp(62) else 0
        lp.bottomMargin = if (seat == 0) context.dp(106) else context.dp(20)
        lp.leftMargin = if (seat == 3) context.dp(116) else 0
        lp.rightMargin = if (seat == 1) context.dp(116) else 0
        spotlightBox.layoutParams = lp
        spotlightBox.visibility = View.VISIBLE
        spotlightBox.alpha = 0f
        spotlightBox.scaleX = 0.8f; spotlightBox.scaleY = 0.8f
        spotlightBox.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140L).start()
        val hide = Runnable {
            spotlightBox.animate().alpha(0f).setDuration(200L).withEndAction { spotlightBox.visibility = View.GONE }.start()
        }
        spotlightHideRunnable = hide
        handler.postDelayed(hide, 900L)
    }

    fun stopTimers() {
        handler.removeCallbacksAndMessages(null)
        cancelAutoMoQie()
        bubbleHideRunnable = null
        spotlightHideRunnable = null
        burstFx.clearAll()
        tvChatBubble.animate().cancel(); tvChatBubble.visibility = View.GONE
        spotlightBox.animate().cancel(); spotlightBox.visibility = View.GONE
    }

    fun refreshProfile() {
        playerAvatar.refresh()
        if (hands[0].isNotEmpty()) renderAll()
    }

    fun startGame(modeId: String) {
        stopTimers()
        replaySteps.clear()
        mode = modeId
        btnMute.text = if (SoundFx.muted) "🔇" else "🔊"
        tvMode.text = GAME_CATALOG.find { it.id == modeId }?.title ?: "麻将"
        tvLaizi.visibility = if (modeId == "mj-hongzhong") View.VISIBLE else View.GONE
        if (isMultiplayer() && !isHost()) {
            // 客户端绝不本地随机洗牌，避免覆盖房主权威发牌；清空旧牌桌并请求房主补发快照
            wall.clear()
            for (i in 0..3) { hands[i].clear(); melds[i].clear(); seatDiscards[i].clear(); que[i] = null }
            lastDiscardSeat = -1
            winners.clear(); selectedId = null; pendingTile = null; pendingSeat = -1
            lastDrawnTileId = -1
            swapSelectedIds.clear(); pendingChiOptions = emptyList()
            pendingHuSeats = emptyList(); pendingIsRobKong = false
            pendingKongSeat = -1; pendingKongCode = null
            pendingCanHu = false; pendingCanPong = false; pendingCanKong = false
            pendingChiOptions = emptyList()
            laiziCode = if (modeId == "mj-hongzhong") "zi_5" else null
            phase = "waiting_sync"
            turn = 0
            pendingDealAnim = false
            lastSyncId = 0
            swapBar.visibility = View.GONE
            dingqueBar.visibility = View.GONE
            tvTingBar.visibility = View.GONE
            tvTurnStatus.text = "📡 等待房主发牌同步..."
            renderAll()
            onSendGameAction(JSONObject().apply { put("action", "mj_sync_req") })
            return
        }
        syncSeq = 0
        wall = MjRules.createWall(modeId)
        for (i in 0..3) { hands[i].clear(); melds[i].clear(); seatDiscards[i].clear(); que[i] = null }
        lastDiscardSeat = -1
        winners.clear(); selectedId = null; pendingTile = null
        lastDrawnTileId = -1
        pendingHuSeats = emptyList(); pendingIsRobKong = false
        pendingKongSeat = -1; pendingKongCode = null
        pendingCanHu = false; pendingCanPong = false; pendingCanKong = false
        pendingChiOptions = emptyList()
        laiziCode = if (modeId == "mj-hongzhong") "zi_5" else null
        pendingDealAnim = true

        for (s in 0..3) {
            repeat(13) { hands[s].add(wall.removeAt(wall.lastIndex)) }
            MjRules.sortHand(hands[s], laiziCode, que[s])
        }
        hands[0].add(wall.removeAt(wall.lastIndex))
        turn = 0
        tvMode.text = GAME_CATALOG.find { it.id == modeId }?.title ?: "麻将"
        tvLaizi.visibility = if (laiziCode != null) View.VISIBLE else View.GONE

        swapSelectedIds.clear()
        pendingChiOptions = emptyList()
        tvTingBar.visibility = View.GONE
        if (modeId == "mj-sichuan") {
            phase = "swap3"
            // Pre-select 3 tiles from player's shortest suit that has >= 3 tiles
            val suitGroups = listOf("wan", "tiao", "tong")
                .map { s -> s to hands[0].filter { it.suit == s } }
                .filter { it.second.size >= 3 }
                .sortedBy { it.second.size }
            suitGroups.firstOrNull()?.second?.take(3)?.forEach { swapSelectedIds.add(it.id) }
            swapBar.visibility = View.VISIBLE
            dingqueBar.visibility = View.GONE
            tvTurnStatus.text = "四川血战 · 换三张（可点手牌调整3张同花色）"
        } else {
            swapBar.visibility = View.GONE
            dingqueBar.visibility = View.GONE
            phase = "player_discard"
            tvTurnStatus.text = "轮到你出牌 · 单击选牌看听牌提示，再点或上滑打出"
        }
        if (isMultiplayer() && isHost()) broadcastDealSnapshot()
        SoundFx.tile()
        renderAll()
        if (autoHu && phase == "player_discard" && MjRules.canHu(hands[0], que[0], laiziCode)) {
            declareHu(0, true)
        }
    }

    private fun confirmSwap3() {
        if (phase != "swap3") return
        val picked0 = hands[0].filter { it.id in swapSelectedIds }
        if (picked0.size != 3 || picked0.map { it.suit }.toSet().size != 1) {
            onToast("请选择 3 张同花色的牌进行交换！")
            return
        }
        val bundles = Array(4) { listOf<MjTile>() }
        bundles[0] = picked0
        for (s in 1..3) {
            val best = listOf("wan", "tiao", "tong")
                .map { st -> hands[s].filter { it.suit == st } }
                .filter { it.size >= 3 }
                .minByOrNull { it.size } ?: hands[s].take(3)
            bundles[s] = best.take(3)
        }
        for (s in 0..3) {
            val ids = bundles[s].map { it.id }.toSet()
            hands[s].removeAll { it.id in ids }
        }
        // Clockwise exchange: 0 receives from 3, 1 from 0, 2 from 1, 3 from 2
        for (s in 0..3) {
            hands[s].addAll(bundles[(s + 3) % 4])
            if (s > 0) {
                val counts = mapOf(
                    "wan" to hands[s].count { it.suit == "wan" },
                    "tiao" to hands[s].count { it.suit == "tiao" },
                    "tong" to hands[s].count { it.suit == "tong" }
                )
                que[s] = counts.minByOrNull { it.value }!!.key
            }
            MjRules.sortHand(hands[s], laiziCode, que[s])
        }
        swapSelectedIds.clear()
        swapBar.visibility = View.GONE
        phase = "dingque"
        dingqueBar.visibility = View.VISIBLE
        SoundFx.tile()
        TableFx.vibrate(context, false)
        onToast("🔄 换三张完成！请选择本局定缺花色")
        tvTurnStatus.text = "换三张完成 · 请选择本局定缺花色"
        renderAll()
    }

    private fun chooseQue(suit: String) {
        if (phase != "dingque") return
        que[0] = suit; dingqueBar.visibility = View.GONE; phase = "player_discard"
        MjRules.sortHand(hands[0], laiziCode, que[0])
        SoundFx.tile()
        val name = mapOf("wan" to "万", "tiao" to "条", "tong" to "筒")[suit]
        tvTurnStatus.text = "已定缺「$name」· 请优先打出缺门牌"
        renderAll()
    }

    private fun clickTile(tileId: Int) {
        if (phase == "player_discard") cancelAutoMoQie()
        if (phase == "swap3") {
            val t = hands[0].find { it.id == tileId } ?: return
            if (tileId in swapSelectedIds) {
                swapSelectedIds.remove(tileId)
            } else {
                val curSuit = hands[0].firstOrNull { it.id in swapSelectedIds }?.suit
                if (curSuit != null && curSuit != t.suit) swapSelectedIds.clear()
                if (swapSelectedIds.size < 3) swapSelectedIds.add(tileId)
                else onToast("最多选择 3 张同花色牌")
            }
            SoundFx.tile()
            renderAll()
            return
        }
        if (phase != "player_discard" || turn != 0) return
        if (selectedId == tileId) discardPlayerTile(tileId)
        else { selectedId = tileId; SoundFx.tile(); renderAll() }
    }

    private fun discardPlayerTile(tileId: Int) {
        cancelAutoMoQie()
        val idx = hands[0].indexOfFirst { it.id == tileId }
        if (idx < 0) return
        val t = hands[0][idx]
        if (que[0] != null && hands[0].any { it.suit == que[0] } && t.suit != que[0]) {
            val nm = mapOf("wan" to "万", "tiao" to "条", "tong" to "筒")[que[0]]
            onToast("请先打完定缺花色（$nm）！")
            return
        }
        hands[0].removeAt(idx)
        MjRules.sortHand(hands[0], laiziCode, que[0])
        selectedId = null
        tvTingBar.visibility = View.GONE
        if (isMultiplayer()) {
            onSendGameAction(JSONObject().apply { put("action", "mj_discard"); put("tileId", t.id) })
        }
        onDiscard(0, t)
    }

    /** 四家牌河、副露与手牌的可见张数统计，供 AI 计算有效进张与熟张。 */
    private fun visibleCounts(): Map<String, Int> {
        val vis = mutableMapOf<String, Int>()
        for (s in 0..3) {
            seatDiscards[s].forEach { vis[it.code] = (vis[it.code] ?: 0) + 1 }
            melds[s].forEach { m -> m.tiles.forEach { vis[it.code] = (vis[it.code] ?: 0) + 1 } }
            hands[s].forEach { vis[it.code] = (vis[it.code] ?: 0) + 1 }
        }
        return vis
    }

    private fun removeClaimedDiscard(fromSeat: Int, tile: MjTile) {
        if (fromSeat in 0..3 && seatDiscards[fromSeat].isNotEmpty() &&
            seatDiscards[fromSeat].last().code == tile.code) {
            seatDiscards[fromSeat].removeAt(seatDiscards[fromSeat].lastIndex)
        }
    }

    private fun onDiscard(seat: Int, tile: MjTile) {
        replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_DISCARD, ReplayCodec.encodeMjTile(tile.code)))
        seatDiscards[seat].add(tile)
        lastDiscardSeat = seat
        SoundFx.tile()
        showDiscardSpotlight(seat, tile)
        val names = arrayOf(getNickname(), "南·明月", "北·墨竹", "西·清风")
        tvTurnStatus.text = "${names[seat]} 打出【${MjRules.tileLabel(tile)}】"

        pendingIsRobKong = false
        pendingKongSeat = -1
        pendingKongCode = null
        val huSeats = MahjongAi.findMultiHuSeats(seat, tile, hands.toList(), winners, que.toList(), laiziCode)
        pendingHuSeats = huSeats
        if (huSeats.isNotEmpty()) {
            // 一炮多响：玩家可胡时交由动作栏选择「胡 / 过」，玩家胡同步带出其余可胡 AI
            if (0 in huSeats) {
                if (autoHu) {
                    settleHu(huSeats, selfDrawSeat = null, discarderSeat = seat, robKong = false, winningTile = tile)
                    return
                }
                if (autoPass) {
                    val aiHuSeats = huSeats.filter { it != 0 }
                    if (aiHuSeats.isNotEmpty()) {
                        settleHu(aiHuSeats, selfDrawSeat = null, discarderSeat = seat, robKong = false, winningTile = tile)
                        return
                    }
                } else {
                    val same = hands[0].count { it.code == tile.code }
                    val canPong = same >= 2 && tile.suit != que[0] && tile.code != laiziCode
                    val canKong = same >= 3 && tile.suit != que[0] && tile.code != laiziCode
                    val chiOpts = if (mode == "mj-guangdong" && seat == 3) MjRules.findChiOptions(hands[0], tile) else emptyList()
                    phase = "player_claim"; pendingTile = tile; pendingSeat = seat
                    pendingCanHu = true; pendingCanPong = canPong; pendingCanKong = canKong
                    pendingChiOptions = chiOpts
                    renderAll(); return
                }
            } else {
                settleHu(huSeats, selfDrawSeat = null, discarderSeat = seat, robKong = false, winningTile = tile)
                return
            }
        }

        // 无人胡牌：玩家可选择吃 / 碰 / 明杠；noClaim / autoPass 直接跳过拦截栏
        if (seat != 0 && 0 !in winners && !noClaim && !autoPass) {
            val same = hands[0].count { it.code == tile.code }
            val canPong = same >= 2 && tile.suit != que[0] && tile.code != laiziCode
            val canKong = same >= 3 && tile.suit != que[0] && tile.code != laiziCode
            val chiOpts = if (mode == "mj-guangdong" && seat == 3) MjRules.findChiOptions(hands[0], tile) else emptyList()
            if (canPong || canKong || chiOpts.isNotEmpty()) {
                phase = "player_claim"; pendingTile = tile; pendingSeat = seat
                pendingHuSeats = emptyList()
                pendingCanHu = false; pendingCanPong = canPong; pendingCanKong = canKong
                pendingChiOptions = chiOpts
                renderAll(); return
            }
        }
        if (tryAiClaim(seat, tile)) return
        advanceTurn(seat)
    }

    /** 无人胡牌时，按顺时针顺序让 AI 依据牌效决策明杠 / 碰 / 吃。 */
    private fun tryAiClaim(seat: Int, tile: MjTile): Boolean {
        for (step in 1..3) {
            val s = (seat + step) % 4
            if (s == 0 || s in winners) continue
            val que = que[s]
            val notQue = (que == null || tile.suit != que) && tile.code != laiziCode
            val same = hands[s].count { it.code == tile.code }
            if (notQue && same >= 3 && MahjongAi.shouldKong(hands[s], melds[s].size, tile, que, laiziCode)) {
                removeClaimedDiscard(seat, tile)
                val grp = mutableListOf(tile); var rem = 0
                val it = hands[s].iterator()
                while (it.hasNext() && rem < 3) {
                    val x = it.next()
                    if (x.code == tile.code) { grp.add(x); it.remove(); rem++ }
                }
                melds[s].add(MjMeld("kong", grp))
                replaySteps.add(ReplayStep(s, ReplayCodec.ACTION_KONG, ReplayCodec.encodeMjTile(tile.code)))
                MjRules.sortHand(hands[s], laiziCode, que)
                SoundFx.tile(); VoiceEngine.speakTts("杠！", 0)
                if (wall.isNotEmpty()) hands[s].add(wall.removeAt(wall.lastIndex))
                turn = s; phase = "ai_turn"
                renderAll(); handler.postDelayed({ aiTurn(s) }, 460)
                return true
            }
            if (notQue && same >= 2 && MahjongAi.shouldPong(hands[s], melds[s].size, tile, que, laiziCode)) {
                removeClaimedDiscard(seat, tile)
                val grp = mutableListOf(tile); var rem = 0
                val it = hands[s].iterator()
                while (it.hasNext() && rem < 2) {
                    val x = it.next()
                    if (x.code == tile.code) { grp.add(x); it.remove(); rem++ }
                }
                melds[s].add(MjMeld("pong", grp))
                replaySteps.add(ReplayStep(s, ReplayCodec.ACTION_PONG, ReplayCodec.encodeMjTile(tile.code)))
                MjRules.sortHand(hands[s], laiziCode, que)
                SoundFx.tile(); VoiceEngine.playPong(s)
                turn = s; phase = "ai_turn"
                renderAll(); handler.postDelayed({ aiTurn(s) }, 460)
                return true
            }
            if (mode == "mj-guangdong" && (s + 3) % 4 == seat && notQue) {
                val opts = MjRules.findChiOptions(hands[s], tile)
                if (opts.isNotEmpty()) {
                    removeClaimedDiscard(seat, tile)
                    val (a, b) = opts.first()
                    hands[s].removeAll { it.id == a.id || it.id == b.id }
                    melds[s].add(MjMeld("chi", listOf(a, b, tile).sortedBy { it.v }))
                    replaySteps.add(ReplayStep(s, ReplayCodec.ACTION_CHI, ReplayCodec.encodeMjTile(tile.code)))
                    MjRules.sortHand(hands[s], laiziCode, que)
                    SoundFx.tile(); VoiceEngine.speakTts("吃！", 0)
                    turn = s; phase = "ai_turn"
                    renderAll(); handler.postDelayed({ aiTurn(s) }, 460)
                    return true
                }
            }
        }
        return false
    }

    private fun handleClaim(act: String) {
        val t = pendingTile ?: return
        val fromSeat = pendingSeat
        val isRob = pendingIsRobKong
        val huSeats = pendingHuSeats
        pendingTile = null
        pendingIsRobKong = false
        pendingHuSeats = emptyList()
        if (act == "pass") {
            replaySteps.add(ReplayStep(0, ReplayCodec.ACTION_PASS, 0))
            pendingCanHu = false; pendingCanPong = false; pendingCanKong = false
            pendingChiOptions = emptyList()
            val aiHuSeats = huSeats.filter { it != 0 }
            if (isRob) {
                if (aiHuSeats.isNotEmpty()) settleHu(aiHuSeats, null, fromSeat, robKong = true, winningTile = t)
                else finishPendingBuKong()
            } else if (aiHuSeats.isNotEmpty()) {
                // 玩家放过点炮牌，其余可胡 AI 依然按一炮多响结算
                settleHu(aiHuSeats, null, fromSeat, robKong = false, winningTile = t)
            } else {
                advanceTurn(fromSeat)
            }
            return
        }
        if (act == "hu") {
            settleHu(huSeats, selfDrawSeat = null, discarderSeat = fromSeat, robKong = isRob, winningTile = t)
            return
        }
        if (isRob) return
        if (act == "pong" || act == "kong") {
            replaySteps.add(ReplayStep(0, if (act == "kong") ReplayCodec.ACTION_KONG else ReplayCodec.ACTION_PONG, ReplayCodec.encodeMjTile(t.code)))
            removeClaimedDiscard(fromSeat, t)
            val need = if (act == "kong") 3 else 2
            val grp = mutableListOf(t); var rem = 0
            val it = hands[0].iterator()
            while (it.hasNext() && rem < need) {
                val x = it.next()
                if (x.code == t.code) { grp.add(x); it.remove(); rem++ }
            }
            melds[0].add(MjMeld(act, grp))
            MjRules.sortHand(hands[0], laiziCode, que[0])
            SoundFx.tile()
            pendingCanHu = false; pendingCanPong = false; pendingCanKong = false
            pendingChiOptions = emptyList()
            if (act == "kong") VoiceEngine.speakTts("杠！", 0) else VoiceEngine.playPong(0)
            onToast(if (act == "kong") "明杠！补摸一张" else "碰！请出牌")
            turn = 0
            if (act == "kong" && wall.isNotEmpty()) hands[0].add(wall.removeAt(wall.lastIndex))
            lastDrawnTileId = -1
            phase = "player_discard"
            renderAll()
        } else if (act == "chi" && pendingChiOptions.isNotEmpty()) {
            replaySteps.add(ReplayStep(0, ReplayCodec.ACTION_CHI, ReplayCodec.encodeMjTile(t.code)))
            removeClaimedDiscard(fromSeat, t)
            val (a, b) = pendingChiOptions.first()
            pendingChiOptions = emptyList()
            pendingCanHu = false; pendingCanPong = false; pendingCanKong = false
            hands[0].removeAll { it.id == a.id || it.id == b.id }
            val grp = listOf(a, b, t).sortedBy { it.v }
            melds[0].add(MjMeld("chi", grp))
            MjRules.sortHand(hands[0], laiziCode, que[0])
            SoundFx.tile()
            VoiceEngine.speakTts("吃！", 0)
            onToast("吃牌成功！请出牌")
            turn = 0
            phase = "player_discard"
            renderAll()
        }
    }

    private fun doAnKong(code: String) {
        if (phase != "player_discard" || turn != 0) return
        val grp = hands[0].filter { it.code == code }.take(4)
        if (grp.size < 4) return
        val ids = grp.map { it.id }.toSet()
        hands[0].removeAll { it.id in ids }
        melds[0].add(MjMeld("ankong", grp))
        replaySteps.add(ReplayStep(0, ReplayCodec.ACTION_AN_KONG, ReplayCodec.encodeMjTile(code)))
        SoundFx.tile(); TableFx.vibrate(context, false)
        VoiceEngine.speakTts("暗杠！", 0)
        onToast("暗杠！补摸一张")
        if (wall.isNotEmpty()) hands[0].add(wall.removeAt(wall.lastIndex))
        MjRules.sortHand(hands[0], laiziCode, que[0])
        selectedId = null
        renderAll()
    }

    private fun doBuKong(code: String) {
        if (phase != "player_discard" || turn != 0) return
        val tile = hands[0].firstOrNull { it.code == code } ?: return
        val mIdx = melds[0].indexOfFirst { it.type == "pong" && it.tiles.firstOrNull()?.code == code }
        if (mIdx < 0) return
        hands[0].remove(tile)
        val old = melds[0][mIdx]
        melds[0][mIdx] = MjMeld("kong", old.tiles + tile)
        replaySteps.add(ReplayStep(0, ReplayCodec.ACTION_BU_KONG, ReplayCodec.encodeMjTile(code)))
        performAfterBuKong(0, tile, code)
    }

    private fun aiAnKong(seat: Int, code: String) {
        val grp = hands[seat].filter { it.code == code }.take(4)
        if (grp.size < 4) return
        val ids = grp.map { it.id }.toSet()
        hands[seat].removeAll { it.id in ids }
        melds[seat].add(MjMeld("ankong", grp))
        replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_AN_KONG, ReplayCodec.encodeMjTile(code)))
        SoundFx.tile(); TableFx.vibrate(context, false)
        VoiceEngine.speakTts("暗杠！", 0)
        if (wall.isNotEmpty()) hands[seat].add(wall.removeAt(wall.lastIndex))
        MjRules.sortHand(hands[seat], laiziCode, que[seat])
        turn = seat; phase = "ai_turn"
        renderAll(); handler.postDelayed({ aiTurn(seat) }, 420)
    }

    private fun aiBuKong(seat: Int, tile: MjTile, code: String) {
        val mIdx = melds[seat].indexOfFirst { it.type == "pong" && it.tiles.firstOrNull()?.code == code }
        if (mIdx < 0) return
        hands[seat].removeAll { it.id == tile.id }
        val old = melds[seat][mIdx]
        melds[seat][mIdx] = MjMeld("kong", old.tiles + tile)
        replaySteps.add(ReplayStep(seat, ReplayCodec.ACTION_BU_KONG, ReplayCodec.encodeMjTile(code)))
        performAfterBuKong(seat, tile, code)
    }

    /** 补杠(巴杠)落牌后先检查抢杠胡；无人抢杠或玩家过后再补摸。 */
    private fun performAfterBuKong(seat: Int, tile: MjTile, code: String) {
        SoundFx.tile(); TableFx.vibrate(context, false)
        VoiceEngine.speakTts("补杠！", 0)
        pendingKongSeat = seat
        pendingKongCode = code
        val huSeats = MahjongAi.findMultiHuSeats(seat, tile, hands.toList(), winners, que.toList(), laiziCode)
        if (huSeats.isNotEmpty()) {
            pendingIsRobKong = true
            pendingHuSeats = huSeats
            pendingTile = tile
            pendingSeat = seat
            pendingCanHu = 0 in huSeats
            pendingCanPong = false; pendingCanKong = false; pendingChiOptions = emptyList()
            val names = arrayOf(getNickname(), "南·明月", "北·墨竹", "西·清风")
            if (0 in huSeats) {
                if (autoHu) {
                    settleHu(huSeats, null, seat, robKong = true, winningTile = tile)
                    return
                }
                if (autoPass) {
                    val aiHuSeats = huSeats.filter { it != 0 }
                    if (aiHuSeats.isNotEmpty()) settleHu(aiHuSeats, null, seat, robKong = true, winningTile = tile)
                    else finishPendingBuKong()
                    return
                }
                phase = "player_claim"
                onToast("⚡ ${names[seat]} 补杠，可抢杠胡！")
                tvTurnStatus.text = "⚡ 抢杠胡机会 · 请选择 抢杠胡 / 过"
                renderAll()
            } else {
                onToast("⚡ ${names[seat]} 补杠被抢杠胡！")
                settleHu(huSeats, null, seat, robKong = true, winningTile = tile)
            }
            return
        }
        finishPendingBuKong()
    }

    private fun finishPendingBuKong() {
        val seat = pendingKongSeat
        pendingKongSeat = -1
        pendingKongCode = null
        pendingIsRobKong = false
        pendingHuSeats = emptyList()
        pendingTile = null
        pendingSeat = -1
        if (seat < 0) return
        onToast("巴杠成功！补摸一张")
        if (wall.isNotEmpty()) hands[seat].add(wall.removeAt(wall.lastIndex))
        MjRules.sortHand(hands[seat], laiziCode, que[seat])
        selectedId = null
        turn = seat
        if (seat == 0) {
            if (autoHu && MjRules.canHu(hands[0], que[0], laiziCode)) {
                declareHu(0, true)
                return
            }
            lastDrawnTileId = hands[0].lastOrNull()?.id ?: -1
            phase = "player_discard"
            tvTurnStatus.text = "巴杠补摸完成 · 轮到你出牌"
            renderAll()
            scheduleAutoMoQieIfNeeded()
        } else {
            phase = "ai_turn"
            renderAll()
            handler.postDelayed({ aiTurn(seat) }, 420)
        }
    }

    private fun advanceTurn(prevSeat: Int) {
        if (wall.isEmpty()) {
            phase = "over"; renderAll()
            if (mode == "mj-sichuan" && 0 !in winners) {
                val active = (0..3).filter { it !in winners }
                val pigSeats = active.filter { s -> que[s] != null && hands[s].any { it.suit == que[s] } }
                val tingSeats = active.filter { s -> s !in pigSeats && MjRules.isTing(hands[s], que[s], laiziCode, mode) }
                val (won, desc, delta) = when {
                    0 in pigSeats -> Triple(false, "流局查花猪：手牌未打缺，赔付查花猪 400 金豆！", -400)
                    0 in tingSeats && active.any { it != 0 && it !in tingSeats } ->
                        Triple(true, "流局查大叫：你已听牌，收取未听牌/花猪赔付 +300 金豆！", 300)
                    0 !in tingSeats && tingSeats.isNotEmpty() ->
                        Triple(false, "流局查大叫：你未听牌被查叫，赔付 250 金豆！", -250)
                    else -> Triple(false, "牌墙摸完，本局流局（无人被查叫）！", 0)
                }
                StatsStore.recordGame(context, mode, won, 1, false, false, 0)
                ReplayStore.save(context, mode, won, delta, desc, replaySteps)
                onGameOver(won, desc, delta); return
            }
            StatsStore.recordGame(context, mode, false, 1, false, false, 0)
            ReplayStore.save(context, mode, false, 0, "牌墙摸完，本局流局（荒庄）！", replaySteps)
            onGameOver(false, "牌墙摸完，本局流局（荒庄）！", 0); return
        }
        var next = (prevSeat + 1) % 4
        var guard = 0
        while (next in winners && guard < 4) { next = (next + 1) % 4; guard++ }
        turn = next
        hands[next].add(wall.removeAt(wall.lastIndex))
        if (next == 0) {
            if (autoHu && MjRules.canHu(hands[0], que[0], laiziCode)) {
                declareHu(0, true)
                return
            }
            lastDrawnTileId = hands[0].last().id
            phase = "player_discard"; SoundFx.tile()
            tvTurnStatus.text = "轮到你出牌"
            renderAll()
            scheduleAutoMoQieIfNeeded()
        } else {
            phase = "ai_turn"; renderAll(); handler.postDelayed({ aiTurn(next) }, 560)
        }
    }

    private fun aiTurn(seat: Int) {
        if (phase != "ai_turn" || turn != seat || seat == 0) return
        if (MjRules.canHu(hands[seat], que[seat], laiziCode)) { declareHu(seat, true); return }
        val q = que[seat]
        val meldCount = melds[seat].size
        if (wall.isNotEmpty()) {
            // 合理暗杠：不破坏已听状态或能降低/保持向听数
            val anKongCode = hands[seat].firstOrNull { t ->
                t.code != laiziCode && (q == null || t.suit != q) &&
                    hands[seat].count { it.code == t.code } >= 4 &&
                    MahjongAi.shouldKong(hands[seat], meldCount, t, q, laiziCode)
            }?.code
            if (anKongCode != null) { aiAnKong(seat, anKongCode); return }
            // 补杠：补摸前由 performAfterBuKong 检测抢杠胡
            val buKong = melds[seat].firstOrNull { it.type == "pong" }?.tiles?.firstOrNull()?.code
                ?.let { code -> hands[seat].firstOrNull { it.code == code } }
                ?.takeIf { MahjongAi.shouldKong(hands[seat], meldCount, it, q, laiziCode, isBuKong = true) }
            if (buKong != null) { aiBuKong(seat, buKong, buKong.code); return }
        }
        val seen = visibleCounts()
        val river = seatDiscards.filterIndexed { s, _ -> s != seat }.flatten()
        val tile = MahjongAi.chooseDiscard(hands[seat], meldCount, q, laiziCode, seen, river)
        val idx = hands[seat].indexOfFirst { it.id == tile.id }
        if (idx >= 0) hands[seat].removeAt(idx)
        MjRules.sortHand(hands[seat], laiziCode, q)
        onDiscard(seat, tile)
    }

    private fun declareHu(seat: Int, selfDraw: Boolean) {
        settleHu(listOf(seat), if (selfDraw) seat else null, -1, robKong = false)
    }

    /** 统一结算自摸 / 点炮 / 一炮多响 / 抢杠胡（含玩家与多家 AI 同步胡牌）。 */
    private fun settleHu(
        winSeats: List<Int>,
        selfDrawSeat: Int?,
        discarderSeat: Int,
        robKong: Boolean,
        winningTile: MjTile? = null
    ) {
        if (winSeats.isEmpty()) return
        val names = arrayOf(getNickname(), "南·明月", "北·墨竹", "西·清风")
        val selfDraw = selfDrawSeat != null
        SoundFx.win()
        winSeats.forEach { VoiceEngine.playHu(it) }
        burstFx.playHuFireworks()
        TableFx.vibrate(context, true)
        if (!robKong && winningTile != null && discarderSeat in 0..3) {
            removeClaimedDiscard(discarderSeat, winningTile)
        }
        pendingCanHu = false; pendingCanPong = false; pendingCanKong = false
        pendingChiOptions = emptyList(); pendingHuSeats = emptyList()
        pendingIsRobKong = false; pendingTile = null; pendingSeat = -1
        pendingKongSeat = -1; pendingKongCode = null

        // 广东买马只摸一次，供本轮全部胡家共用
        val maHits = if (mode == "mj-guangdong") {
            val take = minOf(4, wall.size); var h = 0
            repeat(take) { if (wall.removeAt(wall.lastIndex).v in listOf(1, 5, 9)) h++ }
            h
        } else 0

        var playerMult = 1
        val details = mutableListOf<String>()
        val huPayload = winningTile?.let { ReplayCodec.encodeMjTile(it.code) } ?: 0
        for (s in winSeats) {
            val huAction = when {
                robKong -> ReplayCodec.ACTION_ROB_KONG_HU
                selfDraw && s == selfDrawSeat -> ReplayCodec.ACTION_SELF_DRAW_HU
                else -> ReplayCodec.ACTION_HU
            }
            replaySteps.add(ReplayStep(s, huAction, huPayload))
            if (winningTile != null && !selfDraw && hands[s].size % 3 == 1 &&
                hands[s].none { it.id == winningTile.id }) {
                hands[s].add(winningTile)
            }
            val (fanName, fanVal) = MjRules.evaluateFan(hands[s], melds[s], laiziCode)
            var mult = (if (selfDraw) 2 else 1) * fanVal
            var extra = "（$fanName ${fanVal}番）"
            if (robKong) {
                mult = mult * 2 + 2
                extra = "（⚡ 抢杠胡 · $fanName +2番 · ×${mult}倍）"
            }
            if (mode == "mj-guangdong") {
                mult += maHits
                extra = "（${if (robKong) "⚡ 抢杠胡 · " else ""}$fanName · 广东买马中 ${maHits} 匹，×${mult}倍）"
            }
            if (s == 0) {
                playerMult = mult
                if (isMultiplayer()) {
                    onSendGameAction(JSONObject().apply { put("action", "mj_hu"); put("selfDraw", selfDraw) })
                }
            }
            val actName = if (selfDraw) "自摸" else if (robKong) "⚡ 抢杠胡" else "点炮"
            details.add("${names[s]} ${actName}胡牌！$extra")
        }
        val summary = details.joinToString("；")
        if (mode == "mj-sichuan") {
            winSeats.forEach { winners.add(it) }
            onToast("$summary${if (winSeats.size > 1) "（一炮多响）" else ""}")
            if (0 in winSeats || winners.size >= 3) {
                phase = "over"; renderAll()
                val won = 0 in winSeats
                val delta = if (won) 400 * playerMult else -280 * winSeats.size
                StatsStore.recordGame(context, mode, won, playerMult, false, won, 0)
                ReplayStore.save(context, mode, won, delta, "$summary，血战收官！", replaySteps)
                if (!won) SoundFx.lose()
                onGameOver(won, "$summary，血战收官！", delta)
            } else {
                advanceTurn(winSeats.last())
            }
        } else {
            phase = "over"; renderAll()
            val won = 0 in winSeats
            val delta = (if (won) 350 * playerMult else -240 * winSeats.size)
            StatsStore.recordGame(context, mode, won, playerMult, false, won, 0)
            ReplayStore.save(context, mode, won, delta, summary, replaySteps)
            if (!won) SoundFx.lose()
            onGameOver(won, summary, delta)
        }
    }

    fun broadcastDealSnapshot() {
        if (!isMultiplayer() || !isHost()) return
        fun enc(list: List<MjTile>) = JSONArray().apply {
            list.forEach { t -> put(JSONObject().apply { put("id", t.id); put("s", t.suit); put("v", t.v); put("c", t.code) }) }
        }
        val seq = ++syncSeq
        onSendGameAction(JSONObject().apply {
            put("action", "mj_sync"); put("seq", seq); put("syncId", seq.toLong()); put("reset", seq == 1); put("mode", mode); put("phase", phase); put("turn", turn)
            put("wall", enc(wall))
            for (s in 0..3) put("h$s", enc(hands[s]))
        })
    }

    fun onRemoteGameAction(obj: JSONObject) {
        when (obj.optString("action")) {
            "mj_sync_req" -> {
                if (isHost()) broadcastDealSnapshot()
            }
            "mj_sync" -> {
                if (isHost()) return
                val sid = obj.optLong("seq", obj.optLong("syncId", 0L))
                val isReset = obj.optBoolean("reset", false)
                if (sid <= 0L || (!isReset && sid <= lastSyncId)) return
                lastSyncId = sid
                fun dec(arr: JSONArray?): MutableList<MjTile> {
                    val out = mutableListOf<MjTile>()
                    if (arr != null) for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        out.add(MjTile(o.getInt("id"), o.getString("s"), o.getInt("v"), o.getString("c")))
                    }
                    return out
                }
                stopTimers()
                lastDrawnTileId = -1
                mode = obj.optString("mode", mode)
                phase = obj.optString("phase", "player_discard")
                turn = obj.optInt("turn", 0)
                laiziCode = if (mode == "mj-hongzhong") "zi_5" else null
                wall = dec(obj.optJSONArray("wall"))
                hands[0] = dec(obj.optJSONArray("h1"))
                hands[1] = dec(obj.optJSONArray("h2"))
                hands[2] = dec(obj.optJSONArray("h3"))
                hands[3] = dec(obj.optJSONArray("h0"))
                pendingDealAnim = false
                pendingTile = null
                pendingSeat = -1
                pendingCanHu = false
                pendingCanPong = false
                pendingCanKong = false
                pendingChiOptions = emptyList()
                pendingHuSeats = emptyList()
                pendingIsRobKong = false
                pendingKongSeat = -1
                pendingKongCode = null
                swapBar.visibility = if (phase == "swap3") View.VISIBLE else View.GONE
                dingqueBar.visibility = if (phase == "dingque") View.VISIBLE else View.GONE
                tvTurnStatus.text = when (phase) {
                    "swap3" -> "四川血战 · 换三张（可点手牌调整3张同花色）"
                    "dingque" -> "换三张完成 · 请选择本局定缺花色"
                    "over" -> "本局已结束"
                    else -> if (turn == 0) "轮到你出牌" else "等待其他玩家出牌"
                }
                onToast("📡 已与房主同步麻将牌桌")
                renderAll()
            }
            "mj_discard" -> {
                val tid = obj.optInt("tileId", -1)
                for (s in 1..3) {
                    val idx = hands[s].indexOfFirst { it.id == tid }
                    if (idx >= 0) {
                        val t = hands[s].removeAt(idx)
                        onDiscard(s, t)
                        break
                    }
                }
            }
            "mj_hu" -> {
                if (phase != "over") declareHu(1, obj.optBoolean("selfDraw", false))
            }
        }
    }

    private fun buildTileView(
        t: MjTile,
        w: Int,
        h: Int,
        interactive: Boolean,
        lastHighlight: Boolean = false,
        sameHighlight: Boolean = false
    ): View {
        val isLaizi = laiziCode != null && t.code == laiziCode
        val isSel = interactive && (selectedId == t.id || (phase == "swap3" && t.id in swapSelectedIds))
        val sameCodeGlow = !interactive && selectedCode() != null && t.code == selectedCode()
        return MahjongTileView(context, t, isLaizi = isLaizi, isSelected = isSel,
            isHighlighted = lastHighlight || sameHighlight || sameCodeGlow).apply {
            translationY = when {
                isSel -> -context.dp(11).toFloat()
                sameHighlight || sameCodeGlow -> -context.dp(2).toFloat()
                else -> 0f
            }
            elevation = context.dp(if (isSel) 5 else if (sameHighlight || sameCodeGlow) 4 else 2).toFloat()
            layoutParams = LinearLayout.LayoutParams(w, h)
            if (interactive) {
                var downY = 0f
                setOnTouchListener { _, ev ->
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> { downY = ev.rawY; true }
                        MotionEvent.ACTION_UP -> {
                            if (downY - ev.rawY > context.dp(24)) discardPlayerTile(t.id)
                            else clickTile(t.id)
                            true
                        }
                        else -> false
                    }
                }
            }
        }
    }

    private fun renderOppTileWall(box: LinearLayout, count: Int, horizontal: Boolean) {
        box.removeAllViews()
        val n = count.coerceIn(0, 14)
        for (i in 0 until n) {
            val v = View(context).apply {
                background = context.gradBg(0xFF22C55E.toInt(), 0xFF15803D.toInt(), 3, 0xFFBBF7D0.toInt(), 1)
            }
            val lp = if (horizontal) {
                LinearLayout.LayoutParams(context.dp(14), context.dp(20)).apply { if (i > 0) leftMargin = context.dp(1) }
            } else {
                LinearLayout.LayoutParams(context.dp(9), context.dp(10)).apply { if (i > 0) topMargin = context.dp(1) }
            }
            box.addView(v, lp)
        }
    }

    private fun renderSeatRiver(box: LinearLayout, seat: Int, perRow: Int) {
        box.removeAllViews()
        val list = seatDiscards[seat].takeLast(perRow * 2)
        val rw = context.dp(20); val rh = context.dp(27)
        val selCode = selectedCode()
        list.chunked(perRow).forEachIndexed { rIdx, chunk ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            chunk.forEachIndexed { cIdx, t ->
                val isLast = seat == lastDiscardSeat && (rIdx * perRow + cIdx) == list.lastIndex
                val v = buildTileView(t, rw, rh, false, isLast, selCode != null && t.code == selCode)
                val lp = v.layoutParams as LinearLayout.LayoutParams
                if (cIdx > 0) lp.leftMargin = context.dp(1)
                row.addView(v, lp)
            }
            box.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (rIdx > 0) topMargin = context.dp(1)
            })
        }
    }

    private fun renderAll() {
        val qChar = mapOf("wan" to "万", "tiao" to "条", "tong" to "筒")
        fun applyQue(tv: TextView, suit: String?) {
            if (suit == null) { tv.visibility = View.GONE }
            else { tv.visibility = View.VISIBLE; tv.text = qChar[suit] ?: "" }
        }

        // Compass wall count & active turn arrow glow
        tvCompassWall.text = wall.size.toString()
        val activeCol = 0xFFFACC15.toInt()
        val dimCol = 0x4494A3B8
        tvArrowBot.setTextColor(if (turn == 0) activeCol else dimCol)
        tvArrowRight.setTextColor(if (turn == 1) activeCol else dimCol)
        tvArrowTop.setTextColor(if (turn == 2) activeCol else dimCol)
        tvArrowLeft.setTextColor(if (turn == 3) activeCol else dimCol)

        // Seat metadata & opponent tile walls
        tvTopMeta.text = "北·墨竹 ${if (2 in winners) "🏆" else "${hands[2].size}张"}"
        tvLeftMeta.text = "西·清风 ${if (3 in winners) "🏆" else "${hands[3].size}张"}"
        tvRightMeta.text = "南·明月 ${if (1 in winners) "🏆" else "${hands[1].size}张"}"
        tvMyName.text = "${getNickname()} [庄]"
        tvMyCoins.text = "🪙 %,d".format(getCoins())
        applyQue(tvMyQue, que[0])
        applyQue(tvRightQue, que[1])
        applyQue(tvTopQue, que[2])
        applyQue(tvLeftQue, que[3])

        renderOppTileWall(topTileWall, hands[2].size, horizontal = true)
        renderOppTileWall(leftTileWall, hands[3].size, horizontal = false)
        renderOppTileWall(rightTileWall, hands[1].size, horizontal = false)

        // 4-Zone Discard Rivers around Compass
        renderSeatRiver(riverTop, 2, 8)
        renderSeatRiver(riverBot, 0, 8)
        renderSeatRiver(riverLeft, 3, 5)
        renderSeatRiver(riverRight, 1, 5)

        // Auto-fit Melds + Single-Row Hand into available landscape width beside self card!
        lastBuiltWidth = width
        val availW = (if (width > 0) width else resources.displayMetrics.widthPixels) - context.dp(92)
        val meldTileCount = melds[0].sumOf { it.tiles.size }
        val handCount = hands[0].size
        val totalSlots = maxOf(14, handCount + meldTileCount)
        val tileW = ((availW - context.dp(24)) / totalSlots).coerceIn(context.dp(28), context.dp(46))
        val tileH = (tileW * 1.42f).toInt().coerceAtMost(context.dp(64))
        val meldW = (tileW * 0.80f).toInt()
        val meldH = (tileH * 0.80f).toInt()

        meldBox.removeAllViews()
        meldBox.visibility = if (melds[0].isEmpty()) View.GONE else View.VISIBLE
        val selCode = selectedCode()
        melds[0].forEach { m ->
            val grp = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(context.dp(2), context.dp(2), context.dp(2), context.dp(2))
                background = context.roundBg(0x55000000, 5, 0x44D4AF37, 1)
            }
            m.tiles.forEachIndexed { i, t ->
                val v = buildTileView(t, meldW, meldH, false, sameHighlight = selCode != null && t.code == selCode)
                val lp = v.layoutParams as LinearLayout.LayoutParams
                if (i > 0) lp.leftMargin = context.dp(1)
                grp.addView(v, lp)
            }
            meldBox.addView(grp, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(3) })
        }

        val runDeal = pendingDealAnim && width > 0
        if (runDeal) pendingDealAnim = false
        val dealInterp = DecelerateInterpolator(1.5f)

        handRow.removeAllViews()
        hands[0].forEachIndexed { idx, t ->
            val v = buildTileView(t, tileW, tileH, true)
            val lp = v.layoutParams as LinearLayout.LayoutParams
            if (idx > 0) {
                lp.leftMargin = if (hands[0].size % 3 == 2 && idx == hands[0].lastIndex) context.dp(10) else context.dp(2)
            }
            handRow.addView(v, lp)
            if (runDeal) {
                val targetTy = v.translationY
                val batch = idx / 4
                val delay = batch * 115L + (idx % 4) * 18L
                v.alpha = 0f; v.scaleX = 0.65f; v.scaleY = 0.65f
                v.translationY = -context.dp(54).toFloat()
                v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(targetTy)
                    .setStartDelay(delay).setDuration(220L).setInterpolator(dealInterp)
                    .withStartAction { if (idx % 4 == 0) SoundFx.tile() }
                    .start()
            }
        }

        // Floating Ting Hint Bar when selecting a tile to discard!
        if (phase == "player_discard" && turn == 0 && selectedId != null) {
            val simHand = hands[0].filter { it.id != selectedId }
            val vis = mutableMapOf<String, Int>()
            for (s in 0..3) {
                seatDiscards[s].forEach { vis[it.code] = (vis[it.code] ?: 0) + 1 }
                melds[s].forEach { ml -> ml.tiles.forEach { vis[it.code] = (vis[it.code] ?: 0) + 1 } }
            }
            hands[0].forEach { vis[it.code] = (vis[it.code] ?: 0) + 1 }
            val tings = MjRules.getTingSuggestions(simHand, melds[0], que[0], laiziCode, mode, vis)
            if (tings.isNotEmpty()) {
                val summary = tings.take(5).joinToString(" · ") { "${it.label}(余${it.remain}·${it.fanName})" }
                val more = if (tings.size > 5) " 等${tings.size}张" else ""
                tvTingBar.text = "🎯 听牌胡：$summary$more"
                tvTingBar.visibility = View.VISIBLE
            } else {
                tvTingBar.visibility = View.GONE
            }
        } else {
            tvTingBar.visibility = View.GONE
        }

        actionBar.removeAllViews()
        val gap = context.dp(8)
        if (phase == "player_claim" && pendingTile != null) {
            if (pendingIsRobKong) {
                if (pendingCanHu) actionBar.addView(compactBtn("⚡ 抢杠胡！", "gold", 12.5f) { handleClaim("hu") }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = gap })
                actionBar.addView(compactBtn("过", "dark", 12f) { handleClaim("pass") })
            } else {
            if (pendingCanHu) actionBar.addView(compactBtn("🏆 胡！", "gold", 12.5f) { handleClaim("hu") }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = gap })
            if (pendingCanKong) actionBar.addView(compactBtn("杠", "jade", 12f) { handleClaim("kong") }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = gap })
            if (pendingCanPong) actionBar.addView(compactBtn("碰", "jade", 12f) { handleClaim("pong") }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = gap })
            if (pendingChiOptions.isNotEmpty()) actionBar.addView(compactBtn("吃", "jade", 12f) { handleClaim("chi") }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = gap })
            actionBar.addView(compactBtn("过", "dark", 12f) { handleClaim("pass") })
            }
        } else if (phase == "player_discard" && turn == 0) {
            if (MjRules.canHu(hands[0], que[0], laiziCode)) {
                actionBar.addView(compactBtn("🏆 自摸胡！", "gold", 12.5f) { declareHu(0, true) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = gap })
            }
            // Check 暗杠 (4 of same code in hand)
            val anKongCode = hands[0].groupingBy { it.code }.eachCount().entries.firstOrNull { (c, cnt) ->
                cnt == 4 && hands[0].firstOrNull { it.code == c }?.suit != que[0]
            }?.key
            if (anKongCode != null) {
                actionBar.addView(compactBtn("暗杠", "gold", 11.5f) { doAnKong(anKongCode) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = gap })
            }
            // Check 补杠/巴杠 (existing pong meld matches a tile in hand)
            val buKongCode = melds[0].firstOrNull { ml ->
                ml.type == "pong" && hands[0].any { it.code == ml.tiles.firstOrNull()?.code }
            }?.tiles?.firstOrNull()?.code
            if (buKongCode != null) {
                actionBar.addView(compactBtn("补杠", "gold", 11.5f) { doBuKong(buKongCode) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = gap })
            }
            val bDis = compactBtn("打出选中牌", "jade", 11.5f) { selectedId?.let { discardPlayerTile(it) } }.apply { setEnabledStyled(selectedId != null) }
            actionBar.addView(bDis)
        }
    }

    /** 仅导出单机、未结束的麻将快照；联机局或已结束局返回 null。 */
    fun exportCheckpoint(): MahjongCheckpoint? {
        if (isMultiplayer() || phase == "idle" || phase == "over" || pendingIsRobKong) return null
        return MahjongCheckpoint(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            mode = mode,
            savedAtMs = System.currentTimeMillis(),
            wall = wall.toList(),
            hands = hands.map { it.toList() },
            melds = melds.map { seat -> seat.map { it.copy(tiles = it.tiles.toList()) } },
            discards = seatDiscards.map { it.toList() },
            que = que.toList(),
            phase = phase,
            turn = turn,
            laiziCode = laiziCode,
            winners = winners.toList(),
            lastDiscardSeat = lastDiscardSeat,
            swapSelectedIds = swapSelectedIds.toList(),
            pendingTile = pendingTile,
            pendingSeat = pendingSeat,
            pendingCanHu = pendingCanHu,
            pendingCanPong = pendingCanPong,
            pendingCanKong = pendingCanKong,
            pendingChiOptions = pendingChiOptions.map { it.first to it.second }
        )
    }

    /** 恢复断点并完整刷新四家牌面、副露、牌河与当前回合调度。 */
    fun restoreCheckpoint(cp: GameCheckpoint): Boolean {
        if (cp !is MahjongCheckpoint || isMultiplayer() || cp.mode != mode) return false
        if (cp.hands.size != 4 || cp.melds.size != 4 || cp.discards.size != 4 || cp.que.size != 4 ||
            cp.turn !in 0..3 || cp.phase !in setOf("swap3", "dingque", "player_discard", "player_claim", "ai_turn")) {
            return false
        }
        stopTimers()
        wall = cp.wall.toMutableList()
        for (i in 0..3) {
            hands[i] = cp.hands[i].toMutableList()
            melds[i] = cp.melds[i].map { it.copy(tiles = it.tiles.toList()) }.toMutableList()
            seatDiscards[i] = cp.discards[i].toMutableList()
            que[i] = cp.que[i]
        }
        winners.clear(); winners.addAll(cp.winners)
        lastDiscardSeat = cp.lastDiscardSeat
        phase = cp.phase
        turn = cp.turn
        laiziCode = cp.laiziCode
        swapSelectedIds.clear(); swapSelectedIds.addAll(cp.swapSelectedIds)
        pendingTile = cp.pendingTile
        pendingSeat = cp.pendingSeat
        pendingCanHu = cp.pendingCanHu
        pendingCanPong = cp.pendingCanPong
        pendingCanKong = cp.pendingCanKong
        pendingChiOptions = cp.pendingChiOptions.map { it.first to it.second }
        pendingIsRobKong = false
        pendingKongSeat = -1
        pendingKongCode = null
        val restoredPending = pendingTile
        pendingHuSeats = if (restoredPending != null && pendingSeat in 0..3)
            MahjongAi.findMultiHuSeats(pendingSeat, restoredPending, hands.toList(), winners, que.toList(), laiziCode)
        else emptyList()
        pendingCanHu = 0 in pendingHuSeats
        selectedId = null
        lastDrawnTileId = -1
        pendingDealAnim = false
        btnMute.text = if (SoundFx.muted) "🔇" else "🔊"
        tvMode.text = GAME_CATALOG.find { it.id == mode }?.title ?: "麻将"
        tvLaizi.visibility = if (laiziCode != null) View.VISIBLE else View.GONE
        swapBar.visibility = if (phase == "swap3") View.VISIBLE else View.GONE
        dingqueBar.visibility = if (phase == "dingque") View.VISIBLE else View.GONE
        tvTingBar.visibility = View.GONE
        tvTurnStatus.text = when (phase) {
            "swap3" -> "四川血战 · 换三张（可点手牌调整3张同花色）"
            "dingque" -> "换三张完成 · 请选择本局定缺花色"
            "player_claim" -> if (pendingIsRobKong) "⚡ 对手补杠 · 请选择抢杠胡 / 过" else "对手打出牌 · 请选择吃 / 碰 / 杠 / 胡或过"
            "ai_turn" -> "等待对手出牌..."
            else -> "轮到你出牌"
        }
        renderAll()
        if (phase == "ai_turn") handler.postDelayed({ aiTurn(turn) }, 560)
        return true
    }
}
