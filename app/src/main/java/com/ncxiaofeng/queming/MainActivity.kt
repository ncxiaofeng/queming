package com.ncxiaofeng.queming

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.widget.FrameLayout
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    companion object {
        private const val CHECKPOINT_PREFS = "queming_checkpoint"
        private const val CHECKPOINT_KEY = "checkpoint_json"
    }

    private val prefs by lazy { getSharedPreferences("queming_prefs", Context.MODE_PRIVATE) }
    private val checkpointPrefs by lazy { getSharedPreferences(CHECKPOINT_PREFS, Context.MODE_PRIVATE) }
    private var coins: Int = 10000
    private var nickname: String = "雅客"
    private var currentMode: String? = null
    private var currentCat: String = "all"
    private var activeToast: Toast? = null
    private var topHeaderBasePadTop = 0
    private var contentBasePadLeft = 0
    private var contentBasePadTop = 0
    private var contentBasePadRight = 0
    private var contentBasePadBottom = 0

    private lateinit var netManager: NetManager
    private lateinit var rootLayout: LinearLayout
    private lateinit var topHeader: LinearLayout
    private lateinit var contentScroll: ScrollView
    private lateinit var contentContainer: LinearLayout
    private lateinit var gameHost: FrameLayout
    private lateinit var tvNetStatus: TextView
    private lateinit var tvCoins: TextView
    private lateinit var btnSound: TextView
    private lateinit var btnBackLobby: TextView
    private lateinit var headerAvatar: AvatarView
    private lateinit var lobbyAvatar: AvatarView
    private lateinit var tvLobbyNick: TextView
    private var dialogPreviewAvatar: AvatarView? = null
    private val REQ_PICK_AVATAR = 4021

    private lateinit var lobbyView: LinearLayout
    private lateinit var lobbyGrid: LinearLayout
    private lateinit var catTabBar: LinearLayout

    private lateinit var cardTable: CardTableView
    private lateinit var mjTable: MahjongTableView
    private lateinit var zjhTable: ZjhTableView

    // Active Net dialog live refresh callback
    private var netDialogRefresh: (() -> Unit)? = null
    private var gameOverDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        configureEdgeToEdgeWindow()

        VoiceEngine.init(this)
        coins = prefs.getInt("coins", 10000)
        nickname = prefs.getString("nickname", "雅客") ?: "雅客"

        netManager = NetManager(this).apply {
            onToast = { showMsg(it) }
            onStateChanged = {
                updateHeaderNetPill()
                netDialogRefresh?.invoke()
            }
            onRemoteStartGame = { modeId -> launchGame(modeId) }
            onChatMessage = { sender, msg ->
                if (currentMode?.startsWith("ddz-") == true || currentMode == "pdk-classic") {
                    cardTable.showChatBubble(1, "$sender：$msg")
                } else if (currentMode?.startsWith("mj-") == true) {
                    mjTable.showChatBubble(sender, msg)
                }
                val matched = QuickChatCatalog.PHRASES.find { it.text == msg }
                if (matched != null) VoiceEngine.playQuickPhrase(matched, 1)
                else VoiceEngine.speakTts(msg, 1)
            }
            onGameAction = { obj ->
                val act = obj.optString("action")
                if (act.startsWith("card_")) cardTable.onRemoteGameAction(obj)
                else if (act.startsWith("mj_")) mjTable.onRemoteGameAction(obj)
            }
            onPeerJoined = {
                if (netManager.isHost) {
                    if (currentMode?.startsWith("ddz-") == true || currentMode == "pdk-classic") cardTable.broadcastDealSnapshot()
                    else if (currentMode?.startsWith("mj-") == true) mjTable.broadcastDealSnapshot()
                }
            }
        }

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.BG_DEEP)
        }

        topHeader = buildTopHeader()
        topHeaderBasePadTop = topHeader.paddingTop
        rootLayout.addView(topHeader)

        contentScroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
        }
        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(18))
        }
        contentBasePadLeft = contentContainer.paddingLeft
        contentBasePadTop = contentContainer.paddingTop
        contentBasePadRight = contentContainer.paddingRight
        contentBasePadBottom = contentContainer.paddingBottom
        contentScroll.addView(contentContainer)
        rootLayout.addView(contentScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        gameHost = FrameLayout(this).apply {
            visibility = View.GONE
        }
        rootLayout.addView(gameHost, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        rootLayout.setOnApplyWindowInsetsListener { _, insets -> applySafeAreaInsets(insets) }

        lobbyView = buildLobbyView()
        cardTable = CardTableView(
            this,
            getNickname = { nickname },
            getCoins = { coins },
            getPeerNames = { netManager.peers.toList() },
            isOnline = { netManager.isOnline },
            isHost = { netManager.isHost },
            onSendGameAction = { obj -> netManager.sendGameAction(obj) },
            onBackLobby = { showLobby() },
            onToast = { showMsg(it) },
            onSendTableChat = { msg -> netManager.sendChat(nickname, msg) },
            onGameOver = { won, desc, delta -> handleGameOver(won, desc, delta) }
        )
        mjTable = MahjongTableView(
            this,
            getNickname = { nickname },
            getCoins = { coins },
            isMultiplayer = { netManager.isOnline },
            isHost = { netManager.isHost },
            onSendGameAction = { obj -> netManager.sendGameAction(obj) },
            onBackLobby = { showLobby() },
            onToast = { showMsg(it) },
            onSendTableChat = { msg -> netManager.sendChat(nickname, msg) },
            onGameOver = { won, desc, delta -> handleGameOver(won, desc, delta) }
        )
        zjhTable = ZjhTableView(
            this,
            getNickname = { nickname },
            getCoins = { coins },
            onBackLobby = { showLobby() },
            onGameOver = { won, desc, delta -> handleGameOver(won, desc, delta) }
        )

        setContentView(rootLayout)
        showLobby()
        checkPendingCheckpoint()
    }

    /** Android 15 强制 Edge-to-Edge：横屏牌桌铺满刘海挖孔，仅由内部内容安全区避让。 */
    @Suppress("DEPRECATION")
    private fun configureEdgeToEdgeWindow() {
        try {
            window.attributes = window.attributes.apply {
                if (Build.VERSION.SDK_INT >= 30) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else if (Build.VERSION.SDK_INT >= 28) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            if (Build.VERSION.SDK_INT in 24..34) {
                window.statusBarColor = Color.TRANSPARENT
                window.navigationBarColor = Color.TRANSPARENT
            }
            if (Build.VERSION.SDK_INT >= 29) {
                window.isNavigationBarContrastEnforced = false
            }
            if (Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false)
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility =
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            }
        } catch (_: Throwable) {}
    }

    @Suppress("DEPRECATION")
    private fun applySafeAreaInsets(insets: WindowInsets): WindowInsets {
        val top: Int
        val bottom: Int
        val left: Int
        val right: Int
        val cutLeft: Int
        val cutRight: Int
        val cutTop: Int
        if (Build.VERSION.SDK_INT >= 30) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val cutout = insets.getInsets(WindowInsets.Type.displayCutout())
            top = bars.top
            bottom = bars.bottom
            left = bars.left
            right = bars.right
            cutLeft = cutout.left
            cutRight = cutout.right
            cutTop = cutout.top
        } else {
            top = insets.systemWindowInsetTop
            bottom = insets.systemWindowInsetBottom
            left = insets.systemWindowInsetLeft
            right = insets.systemWindowInsetRight
            val cutout = if (Build.VERSION.SDK_INT >= 28) insets.displayCutout else null
            cutLeft = cutout?.safeInsetLeft ?: 0
            cutRight = cutout?.safeInsetRight ?: 0
            cutTop = cutout?.safeInsetTop ?: 0
        }
        if (currentMode == null) {
            // 竖屏大厅：顶栏避让状态栏/刘海，内容区避让底部手势条与左右安全区
            topHeader.setPadding(
                topHeader.paddingLeft, topHeaderBasePadTop + maxOf(top, cutTop), topHeader.paddingRight, topHeader.paddingBottom
            )
            contentContainer.setPadding(
                contentBasePadLeft + maxOf(left, cutLeft),
                contentBasePadTop,
                contentBasePadRight + maxOf(right, cutRight),
                contentBasePadBottom + bottom
            )
            gameHost.setPadding(0, 0, 0, 0)
        } else {
            // 横屏沉浸牌桌：牌桌背景全出血铺满物理屏与挖孔区，仅内部内容安全避让
            val safeLeft = maxOf(cutLeft, if (left > 0 && cutLeft > 0) left else cutLeft)
            val safeRight = maxOf(cutRight, if (right > 0 && cutRight > 0) right else cutRight)
            gameHost.setPadding(0, 0, 0, 0)
            cardTable.setSafeAreaInsets(safeLeft, safeRight)
            mjTable.setSafeAreaInsets(safeLeft, safeRight)
            zjhTable.setSafeAreaInsets(safeLeft, safeRight)
            topHeader.setPadding(
                topHeader.paddingLeft, topHeaderBasePadTop, topHeader.paddingRight, topHeader.paddingBottom
            )
        }
        return if (Build.VERSION.SDK_INT >= 30) WindowInsets.CONSUMED else insets.consumeSystemWindowInsets()
    }

    private fun showMsg(msg: String) {
        activeToast?.cancel()
        activeToast = Toast.makeText(this, msg, Toast.LENGTH_SHORT)
        activeToast?.show()
    }

    private fun addCoins(delta: Int) {
        coins = maxOf(0, coins + delta)
        prefs.edit().putInt("coins", coins).apply()
        tvCoins.text = "🪙 %,d".format(coins)
    }

    private fun buildTopHeader(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setBackgroundColor(0xFF0A231B.toInt())

            // Brand Logo + Title
            val seal = AppLogoView(this@MainActivity).apply {
                setOnClickListener { showLobby() }
            }
            val title = TextView(this@MainActivity).apply {
                text = "雀鸣"; setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                setTypeface(null, Typeface.BOLD); isSingleLine = true
                setPadding(dp(7), 0, dp(6), 0)
                setOnClickListener { showLobby() }
            }

            tvNetStatus = TextView(this@MainActivity).apply {
                text = "● 单机"
                setTextColor(0xFF6EE7B7.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); isSingleLine = true
                setPadding(dp(8), dp(5), dp(8), dp(5))
                background = roundBg(0x66062B20, 99, 0x66D4AF37, 1)
                setOnClickListener { openNetDialog() }
            }

            tvCoins = TextView(this@MainActivity).apply {
                text = "🪙 %,d".format(coins)
                setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); setTypeface(null, Typeface.BOLD)
                isSingleLine = true
                setPadding(dp(8), dp(5), dp(8), dp(5))
                background = roundBg(0x66000000, 99, 0x55D4AF37, 1)
            }

            btnSound = TextView(this@MainActivity).apply {
                text = "🔊"; gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(7), dp(5), dp(7), dp(5))
                background = roundBg(0x66062B20, 8, 0x44D4AF37, 1)
                setOnClickListener {
                    SoundFx.muted = !SoundFx.muted
                    text = if (SoundFx.muted) "🔇" else "🔊"
                    showMsg(if (SoundFx.muted) "音效已静音" else "音效已开启")
                }
            }

            val btnStats = TextView(this@MainActivity).apply {
                text = "🏆"; gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(7), dp(5), dp(7), dp(5))
                background = roundBg(0x66062B20, 8, 0x44D4AF37, 1)
                setOnClickListener { StatsStore.showStatsDialog(this@MainActivity, nickname, coins) }
            }

            val btnRules = TextView(this@MainActivity).apply {
                text = "📖"; gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(7), dp(5), dp(7), dp(5))
                background = roundBg(0x66062B20, 8, 0x44D4AF37, 1)
                setOnClickListener { openRulesDialog() }
            }

            btnBackLobby = TextView(this@MainActivity).apply {
                text = "🏠"; gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(7), dp(5), dp(7), dp(5))
                background = roundBg(0x44D4AF37, 8, 0x88D4AF37.toInt(), 1)
                visibility = View.GONE
                setOnClickListener { showLobby() }
            }

            headerAvatar = AvatarView(this@MainActivity).apply {
                setOnClickListener { openProfileDialog() }
            }
            addView(seal, LinearLayout.LayoutParams(dp(34), dp(34)))
            addView(title)
            addView(View(this@MainActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(headerAvatar, LinearLayout.LayoutParams(dp(28), dp(28)).apply { rightMargin = dp(5) })
            addView(tvNetStatus)
            addView(tvCoins, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(5) })
            addView(btnSound, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(5) })
            addView(btnStats, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(4) })
            addView(btnRules, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(4) })
            addView(btnBackLobby, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(4) })
        }
    }

    private fun updateHeaderNetPill() {
        when (netManager.mode) {
            "lan" -> { tvNetStatus.text = "● 局域网"; tvNetStatus.setTextColor(0xFFFDE047.toInt()) }
            "bt" -> { tvNetStatus.text = "● 蓝牙"; tvNetStatus.setTextColor(0xFF7DD3FC.toInt()) }
            else -> { tvNetStatus.text = "● 单机"; tvNetStatus.setTextColor(0xFF6EE7B7.toInt()) }
        }
    }

    private fun buildLobbyView(): LinearLayout {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Compact Hero Banner
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = gradBg(Palette.WOOD_TOP, Palette.WOOD_BOT, 16, 0x66D4AF37, 2)
        }
        hero.addView(TextView(this).apply {
            text = "🀄 8大本地玩法 · 📡 局域网自动搜房 / 原生蓝牙"
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(10), dp(3), dp(10), dp(3))
            background = roundBg(0x33D4AF37, 99, 0x55D4AF37, 1)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val heroTitleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(4))
        }
        heroTitleRow.addView(AppLogoView(this), LinearLayout.LayoutParams(dp(42), dp(42)).apply { rightMargin = dp(10) })
        heroTitleRow.addView(TextView(this).apply {
            text = "茶香落子，好友本地约局"
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f); setTypeface(null, Typeface.BOLD)
        })
        hero.addView(heroTitleRow)
        hero.addView(TextView(this).apply {
            text = "纯原生 Kotlin 引擎 · 零卡顿离线畅玩，支持局域网免码搜房与原生蓝牙直连。"
            setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        })

        val ctaRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        ctaRow.addView(makeStyledButton("📡 局域网 / 蓝牙", "gold", 12.5f) { openNetDialog() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        ctaRow.addView(makeStyledButton("🎁 领每日金豆", "jade", 12.5f) { claimDailyBonus() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) })
        hero.addView(ctaRow)
        root.addView(hero)

        // Category Tabs + Nickname Bar
        val tabScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        catTabBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(12), 0, dp(6)) }
        tabScroll.addView(catTabBar)
        root.addView(tabScroll)

        // Profile Bar (Custom Avatar + Nickname)
        val profileCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundBg(0x6606261C, 12, 0x44D4AF37, 1)
            setOnClickListener { openProfileDialog() }
        }
        lobbyAvatar = AvatarView(this)
        profileCard.addView(lobbyAvatar, LinearLayout.LayoutParams(dp(38), dp(38)))
        val nameCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(8), 0)
        }
        tvLobbyNick = TextView(this).apply {
            text = nickname
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setTypeface(null, Typeface.BOLD)
        }
        nameCol.addView(tvLobbyNick)
        nameCol.addView(TextView(this).apply {
            text = "点击自定义头像与牌桌昵称"
            setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        })
        profileCard.addView(nameCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        profileCard.addView(makeStyledButton("🏆 战绩", "jade", 11f) { StatsStore.showStatsDialog(this, nickname, coins) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        profileCard.addView(makeStyledButton("✎ 编辑", "dark", 11f) { openProfileDialog() })
        root.addView(profileCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })

        lobbyGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(lobbyGrid)

        renderCatTabs()
        renderLobbyCards()
        return root
    }

    private fun renderCatTabs() {
        catTabBar.removeAllViews()
        val tabs = listOf("all" to "全部 (8)", "ddz" to "斗地主 (3)", "mj" to "麻将 (3)", "extra" to "拓展 (2)")
        tabs.forEachIndexed { idx, (cat, lbl) ->
            val active = cat == currentCat
            val btn = TextView(this).apply {
                text = lbl; isSingleLine = true
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (active) Palette.TEXT_DARK else Palette.TEXT_MAIN)
                setPadding(dp(14), dp(6), dp(14), dp(6))
                background = if (active) roundBg(0xFFF0C446.toInt(), 99) else roundBg(0x7709261D, 99, 0x44D4AF37, 1)
                setOnClickListener {
                    currentCat = cat
                    renderCatTabs()
                    renderLobbyCards()
                }
            }
            catTabBar.addView(btn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (idx > 0) leftMargin = dp(8)
            })
        }
    }

    private fun renderLobbyCards() {
        lobbyGrid.removeAllViews()
        val items = if (currentCat == "all") GAME_CATALOG else GAME_CATALOG.filter { it.cat == currentCat }
        items.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(10)) }
            pair.forEachIndexed { idx, m ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(11), dp(11), dp(11), dp(11))
                    background = gradBg(0xFF123B2E.toInt(), 0xFF091D17.toInt(), 14, 0x44D4AF37, 1)
                }
                val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                top.addView(TextView(this).apply {
                    text = m.emblem; gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                    background = roundBg(0x66000000, 10, 0x55D4AF37, 1)
                }, LinearLayout.LayoutParams(dp(36), dp(36)))
                top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                top.addView(TextView(this).apply {
                    text = m.tag; setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                    setPadding(dp(7), dp(2), dp(7), dp(2))
                    background = roundBg(0x28F0C446, 99, 0x55D4AF37, 1)
                })
                card.addView(top)

                card.addView(TextView(this).apply {
                    text = m.title; setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTypeface(null, Typeface.BOLD); setPadding(0, dp(8), 0, dp(3))
                })
                card.addView(TextView(this).apply {
                    text = m.desc; setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    maxLines = 2
                })
                card.addView(TextView(this).apply {
                    text = "${m.players} · ${m.stake}"; setTextColor(0xFFFCD34D.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    setPadding(0, dp(6), 0, dp(8))
                })

                val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                btnRow.addView(makeStyledButton("开局", "gold", 12f) { launchGame(m.id) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(5) })
                btnRow.addView(makeStyledButton("联机", "jade", 12f) { openNetDialog(m.id) })
                card.addView(btnRow)

                row.addView(card, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (idx == 0) rightMargin = dp(5) else leftMargin = dp(5)
                })
            }
            if (pair.size == 1) {
                row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = dp(5) })
            }
            lobbyGrid.addView(row)
        }
    }

    private fun claimDailyBonus() {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (prefs.getString("daily_date", "") == today) {
            showMsg("今日金豆已领取，明天再来吧！")
            return
        }
        prefs.edit().putString("daily_date", today).apply()
        addCoins(2000)
        SoundFx.win()
        showMsg("🎁 领取成功！+2,000 金豆")
    }

    @Suppress("DEPRECATION")
    private fun setImmersiveFullscreen(enable: Boolean) {
        val decor = try { window?.decorView } catch (_: Throwable) { null } ?: return
        decor.post {
            try {
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    val ctrl = window?.insetsController ?: return@post
                    if (enable) {
                        ctrl.hide(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.navigationBars())
                        ctrl.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    } else {
                        ctrl.show(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.navigationBars())
                    }
                } else {
                    decor.systemUiVisibility = if (enable) {
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    } else {
                        // 保持 Edge-to-Edge 布局标志，由 rootLayout 的 insets 监听统一分配安全区
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    private fun detachView(v: View) {
        (v.parent as? ViewGroup)?.removeView(v)
    }

    private fun dismissGameOverDialog() {
        gameOverDialog?.dismiss()
        gameOverDialog = null
    }

    private fun showLobby() {
        dismissGameOverDialog()
        cardTable.stopTimers()
        mjTable.stopTimers()
        currentMode = null
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        topHeader.visibility = View.VISIBLE
        btnBackLobby.visibility = View.GONE
        setImmersiveFullscreen(false)
        detachView(cardTable)
        detachView(mjTable)
        detachView(zjhTable)
        gameHost.removeAllViews()
        gameHost.visibility = View.GONE
        contentScroll.visibility = View.VISIBLE
        detachView(lobbyView)
        contentContainer.removeAllViews()
        contentContainer.addView(lobbyView)
        contentScroll.scrollTo(0, 0)
        rootLayout.requestApplyInsets()
    }

    private fun checkBankruptcyRelief() {
        val relief = StatsStore.tryClaimBankruptcyRelief(this, coins)
        if (relief > 0) {
            addCoins(relief)
            SoundFx.win()
            showMsg("🎁 触发破产保护！已自动发放 +3,000 救济金豆")
        }
    }

    private fun targetTableFor(modeId: String): View = when {
        modeId.startsWith("ddz-") || modeId == "pdk-classic" -> cardTable
        modeId.startsWith("mj-") -> mjTable
        else -> zjhTable
    }

    private fun startTableFor(modeId: String) {
        // 主动开局 / 重开新局时清除旧断点
        clearCheckpoint()
        when {
            modeId.startsWith("ddz-") || modeId == "pdk-classic" -> cardTable.startGame(modeId)
            modeId.startsWith("mj-") -> mjTable.startGame(modeId)
            else -> zjhTable.startGame()
        }
    }

    private fun launchGame(modeId: String) {
        dismissGameOverDialog()
        checkBankruptcyRelief()
        cardTable.stopTimers()
        mjTable.stopTimers()
        currentMode = modeId
        val targetView = targetTableFor(modeId)
        val alreadyMounted = gameHost.visibility == View.VISIBLE && targetView.parent === gameHost && gameHost.childCount == 1
        if (!alreadyMounted) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            topHeader.visibility = View.GONE
            btnBackLobby.visibility = View.VISIBLE
            setImmersiveFullscreen(true)
            contentScroll.visibility = View.GONE
            gameHost.visibility = View.VISIBLE
            detachView(cardTable)
            detachView(mjTable)
            detachView(zjhTable)
            gameHost.removeAllViews()
            val fullLp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            gameHost.addView(targetView, fullLp)
        }
        startTableFor(modeId)
        rootLayout.requestApplyInsets()
    }

    private fun handleGameOver(won: Boolean, desc: String, delta: Int) {
        clearCheckpoint()
        if (currentMode == "zjh-classic") {
            StatsStore.recordGame(this, "zjh-classic", won, 1, false, false, 0)
        }
        addCoins(delta)
        val relief = StatsStore.tryClaimBankruptcyRelief(this, coins)
        val reliefNote = if (relief > 0) {
            addCoins(relief)
            "\n\n🎁 触发破产保护：已自动发放 +3,000 救济金豆！"
        } else ""
        val sign = if (delta >= 0) "+" else ""
        dismissGameOverDialog()
        gameOverDialog = AlertDialog.Builder(this)
            .setTitle(if (won) "🏆 大获全胜！" else if (delta == 0) "🤝 和气流局" else "🍵 惜败一筹")
            .setMessage("$desc\n\n本局金豆变化：$sign$delta$reliefNote")
            .setPositiveButton("再来一局") { _, _ ->
                gameOverDialog = null
                val mode = currentMode ?: return@setPositiveButton
                val targetView = targetTableFor(mode)
                if (gameHost.visibility == View.VISIBLE && targetView.parent === gameHost) {
                    checkBankruptcyRelief()
                    cardTable.stopTimers()
                    mjTable.stopTimers()
                    if (netManager.isOnline && netManager.isHost) {
                        netManager.broadcastStartGame(nickname, mode)
                    }
                    startTableFor(mode)
                } else {
                    launchGame(mode)
                }
            }
            .setNegativeButton("返回大厅") { _, _ ->
                gameOverDialog = null
                showLobby()
            }
            .setCancelable(false)
            .show()
    }

    private fun openRulesDialog() {
        val msg = """
            🃏 斗地主系列（经典 / 天地癞子 / 不洗牌）
            支持单张、对子、三带、顺子、连对、飞机、炸弹与王炸。天地癞子每局抽选金底百搭牌；不洗牌场连张聚合、炸弹频发。

            🀄 麻将系列（四川血战 / 广东推倒胡 / 红中癞子）
            四川血战108张开局定缺、仅碰杠不吃、血战到底；广东推倒胡136张胡牌自动买马；红中癞子4张红中万能百搭。

            ⚡ 拓展棋牌（跑得快 & 欢乐炸金花）
            跑得快16张红桃3先出、有牌必管；炸金花三张暗牌闷跟、加注、随时开牌比大小。
        """.trimIndent()
        AlertDialog.Builder(this)
            .setTitle("雀鸣 · 玩法规则速览")
            .setMessage(msg)
            .setPositiveButton("知道了", null)
            .show()
    }

    private fun openNetDialog(defaultMode: String = "ddz-classic") {
        var activeTab = "lan"
        var selectedMode = defaultMode

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackgroundColor(Palette.BG_CARD)
        }

        // Tabs
        val tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(10)) }
        val btnTabLan = makeStyledButton("📡 局域网直连", "gold", 12f) {}
        val btnTabBt = makeStyledButton("🔵 蓝牙直连", "dark", 12f) {}
        tabRow.addView(btnTabLan, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        tabRow.addView(btnTabBt, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) })
        container.addView(tabRow)

        val bodyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        container.addView(bodyBox)

        // Shared Peers & Chat
        val tvPeers = TextView(this).apply {
            setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(8), dp(8), dp(8), dp(6))
        }
        val tvChat = TextView(this).apply {
            setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = roundBg(0x66000000, 8, 0x33D4AF37, 1)
            minLines = 3; maxLines = 6
        }
        val chatRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(8)) }
        val etChat = EditText(this).apply {
            hint = "发送房间消息..."; setHintTextColor(0x88B5D6C9.toInt()); setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            background = roundBg(0x66000000, 8, 0x44D4AF37, 1)
            setPadding(dp(10), dp(7), dp(10), dp(7))
        }
        val btnSend = makeStyledButton("发送", "jade", 12f) {
            val t = etChat.text.toString().trim()
            if (t.isNotEmpty()) { netManager.sendChat(nickname, t); etChat.setText("") }
        }
        chatRow.addView(etChat, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        chatRow.addView(btnSend)

        container.addView(tvPeers)
        container.addView(tvChat)
        container.addView(chatRow)

        val dialog = AlertDialog.Builder(this)
            .setTitle("雀鸣联机中心")
            .setView(ScrollView(this).apply { addView(container) })
            .setPositiveButton("空位补AI开局") { _, _ ->
                netManager.broadcastStartGame(nickname, selectedMode)
                launchGame(selectedMode)
            }
            .setNegativeButton("关闭", null)
            .create()

        fun renderBody() {
            bodyBox.removeAllViews()
            tvPeers.text = "当前席位：${(listOf("$nickname(我)") + netManager.peers).joinToString(" · ")}"
            tvChat.text = netManager.chatLogs.takeLast(6).joinToString("\n")

            if (activeTab == "lan") {
                val r1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                r1.addView(makeStyledButton("🏠 一键建房", "gold", 12f) { netManager.startLanHost(nickname) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(5) })
                r1.addView(makeStyledButton("🔍 自动搜房", "jade", 12f) { netManager.startLanDiscovery() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(5) })
                bodyBox.addView(r1)

                if (netManager.hostShortCode.isNotEmpty()) {
                    val hostRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(10), dp(8), dp(10), dp(8))
                        background = roundBg(0x66052E22, 10, Palette.GOLD_MAIN, 1)
                    }
                    hostRow.addView(TextView(this).apply {
                        text = "6位短房号：${netManager.hostShortCode}\n本机IP：${netManager.hostIp}"
                        setTextColor(Palette.GOLD_LIGHT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f); setTypeface(null, Typeface.BOLD)
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    hostRow.addView(makeStyledButton("复制", "gold", 11.5f) {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("code", netManager.hostShortCode))
                        showMsg("已复制短房号：${netManager.hostShortCode}")
                    })
                    bodyBox.addView(hostRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
                }

                // Short code / IP join bar
                val joinRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(6)) }
                val etCode = EditText(this).apply {
                    hint = "输入6位短房号或IP"; setHintTextColor(0x88B5D6C9.toInt()); setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); inputType = InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                    background = roundBg(0x66000000, 8, 0x55D4AF37, 1)
                    setPadding(dp(10), dp(7), dp(10), dp(7))
                }
                val btnJoin = makeStyledButton("加入", "gold", 12f) {
                    val v = etCode.text.toString().trim()
                    if (v.isEmpty()) showMsg("请输入6位短房号或IP") else netManager.connectLan(v, nickname)
                }
                joinRow.addView(etCode, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
                joinRow.addView(btnJoin)
                bodyBox.addView(joinRow)

                // Discovered rooms
                netManager.discoveredLanRooms.forEach { room ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(10), dp(7), dp(10), dp(7))
                        background = roundBg(0x55000000, 9, 0x55D4AF37, 1)
                    }
                    row.addView(TextView(this).apply {
                        text = "🏠 ${room.hostName}的牌桌\n房号 ${room.code} · ${room.ip}"
                        setTextColor(Palette.TEXT_MAIN); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    row.addView(makeStyledButton("一键加入", "gold", 11.5f) { netManager.connectLan(room.ip, nickname) })
                    bodyBox.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(5) })
                }
            } else {
                val r1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                r1.addView(makeStyledButton("🔍 扫描蓝牙设备", "gold", 12f) { netManager.startBtScan() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(5) })
                r1.addView(makeStyledButton("📡 开启蓝牙候客", "jade", 12f) { netManager.startBtHost(nickname) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(5) })
                bodyBox.addView(r1)

                netManager.discoveredBtDevices.forEach { dev ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(10), dp(7), dp(10), dp(7))
                        background = roundBg(0x55000000, 9, 0x5538BDF8, 1)
                    }
                    row.addView(TextView(this).apply {
                        text = "🔵 ${dev.name}\n${if (dev.bonded) "系统已配对" else "附近蓝牙设备"}"
                        setTextColor(Palette.TEXT_MAIN); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    row.addView(makeStyledButton("直连", "jade", 11.5f) { netManager.connectBt(dev.address, dev.name, nickname) })
                    bodyBox.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(5) })
                }
            }
        }

        fun updateTabStyles() {
            if (activeTab == "lan") {
                btnTabLan.setTextColor(Palette.TEXT_DARK)
                btnTabLan.background = gradBg(0xFFF3D277.toInt(), 0xFFB8861B.toInt(), 11, 0xAAFFF2C6.toInt(), 1)
                btnTabBt.setTextColor(Palette.GOLD_LIGHT)
                btnTabBt.background = roundBg(0x66000000, 11, 0x55D4AF37, 1)
            } else {
                btnTabBt.setTextColor(Palette.TEXT_DARK)
                btnTabBt.background = gradBg(0xFFF3D277.toInt(), 0xFFB8861B.toInt(), 11, 0xAAFFF2C6.toInt(), 1)
                btnTabLan.setTextColor(Palette.GOLD_LIGHT)
                btnTabLan.background = roundBg(0x66000000, 11, 0x55D4AF37, 1)
            }
        }
        btnTabLan.setOnClickListener { activeTab = "lan"; updateTabStyles(); renderBody() }
        btnTabBt.setOnClickListener { activeTab = "bt"; updateTabStyles(); renderBody() }
        updateTabStyles()
        netDialogRefresh = { renderBody() }
        dialog.setOnDismissListener { netDialogRefresh = null }

        renderBody()
        dialog.show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        netManager.onPermissionResult(requestCode)
    }

    private fun refreshAllProfiles() {
        headerAvatar.refresh()
        if (::lobbyAvatar.isInitialized) lobbyAvatar.refresh()
        if (::tvLobbyNick.isInitialized) tvLobbyNick.text = nickname
        dialogPreviewAvatar?.refresh()
        cardTable.refreshProfile()
        mjTable.refreshProfile()
        zjhTable.refreshProfile()
    }

    private fun openProfileDialog() {
        val scroll = ScrollView(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(0xFF0A2019.toInt())
        }
        scroll.addView(box)

        // Top preview + gallery picker
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val preview = AvatarView(this)
        dialogPreviewAvatar = preview
        topRow.addView(preview, LinearLayout.LayoutParams(dp(64), dp(64)))

        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
        }
        rightCol.addView(TextView(this).apply {
            text = "个人牌桌名片"; setTextColor(Palette.GOLD_LIGHT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setTypeface(null, Typeface.BOLD)
        })
        rightCol.addView(makeStyledButton("📷 从手机相册选头像", "gold", 11.5f) {
            try {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
                startActivityForResult(intent, REQ_PICK_AVATAR)
            } catch (_: Exception) {
                showMsg("无法打开系统相册")
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        topRow.addView(rightCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(topRow)

        // Nickname input
        box.addView(TextView(this).apply {
            text = "牌桌昵称（最多10字）"; setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(0, 0, 0, dp(4))
        })
        val etNick = EditText(this).apply {
            setText(nickname)
            setTextColor(Palette.GOLD_LIGHT); setHintTextColor(0x88B5D6C9.toInt())
            hint = "请输入昵称"
            isSingleLine = true
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundBg(0x66000000, 10, 0x66D4AF37, 1)
        }
        box.addView(etNick, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        // Built-in 12 Neo-Chinese avatar presets (4x3 grid)
        box.addView(TextView(this).apply {
            text = "或选择国风内置头像"; setTextColor(Palette.TEXT_SUB); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(0, 0, 0, dp(6))
        })

        val presetGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun rebuildPresets() {
            presetGrid.removeAllViews()
            val isPresetMode = ProfileStore.getAvatarType(this) == "preset"
            val curIdx = ProfileStore.getPresetIdx(this)
            ProfileStore.PRESETS.chunked(4).forEachIndexed { rIdx, rowItems ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(6)) }
                rowItems.forEachIndexed { cIdx, preset ->
                    val idx = rIdx * 4 + cIdx
                    val selected = isPresetMode && idx == curIdx
                    val cell = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                        setPadding(dp(4), dp(6), dp(4), dp(6))
                        background = roundBg(if (selected) 0x44D4AF37 else 0x44000000, 10, if (selected) 0xFFFACC15.toInt() else 0x33D4AF37, if (selected) 2 else 1)
                        setOnClickListener {
                            ProfileStore.setPreset(this@MainActivity, idx)
                            SoundFx.chip()
                            refreshAllProfiles()
                            rebuildPresets()
                        }
                    }
                    cell.addView(AvatarView(this, fixedPresetIdx = idx), LinearLayout.LayoutParams(dp(40), dp(40)))
                    cell.addView(TextView(this).apply {
                        text = preset.name; setTextColor(if (selected) Palette.GOLD_LIGHT else Palette.TEXT_SUB)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f); isSingleLine = true; gravity = Gravity.CENTER
                        setPadding(0, dp(3), 0, 0)
                    })
                    row.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (cIdx > 0) leftMargin = dp(5)
                    })
                }
                presetGrid.addView(row)
            }
        }
        rebuildPresets()
        box.addView(presetGrid)

        val dlg = AlertDialog.Builder(this)
            .setView(scroll)
            .setPositiveButton("保存名片") { _, _ ->
                val n = etNick.text.toString().trim().take(10)
                if (n.isNotEmpty()) {
                    nickname = n
                    prefs.edit().putString("nickname", nickname).apply()
                }
                refreshAllProfiles()
                showMsg("名片已更新：$nickname")
            }
            .setNegativeButton("关闭", null)
            .create()
        dlg.setOnDismissListener { dialogPreviewAvatar = null }
        dlg.show()
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_AVATAR && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            if (ProfileStore.savePhotoFromUri(this, uri)) {
                SoundFx.win()
                refreshAllProfiles()
                showMsg("自定义头像设置成功！")
            } else {
                showMsg("读取图片失败，请换一张图片试试")
            }
        }
    }

    override fun onBackPressed() {
        if (currentMode != null) showLobby() else super.onBackPressed()
    }

    override fun onPause() {
        super.onPause()
        saveCheckpoint()
    }

    /** 仅针对单机且未结束的牌局写入带版本号的轻量 JSON 断点。 */
    private fun saveCheckpoint() {
        val mode = currentMode ?: return
        if (netManager.isOnline) return
        val cp = when {
            mode.startsWith("ddz-") || mode == "pdk-classic" -> cardTable.exportCheckpoint()
            mode.startsWith("mj-") -> mjTable.exportCheckpoint()
            mode == "zjh-classic" -> zjhTable.exportCheckpoint()
            else -> null
        } ?: return
        try {
            checkpointPrefs.edit().putString(CHECKPOINT_KEY, SessionCheckpointCodec.encode(cp)).apply()
        } catch (_: Throwable) {}
    }

    private fun clearCheckpoint() {
        checkpointPrefs.edit().remove(CHECKPOINT_KEY).apply()
    }

    /** 进入大厅时检测有效断点存档，提示继续或放弃。 */
    private fun checkPendingCheckpoint() {
        val raw = checkpointPrefs.getString(CHECKPOINT_KEY, null) ?: return
        val cp = SessionCheckpointCodec.decode(raw)
        if (cp == null) {
            clearCheckpoint()
            return
        }
        val modeTitle = GAME_CATALOG.find { it.id == cp.mode }?.title ?: run {
            clearCheckpoint()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("发现未完成的牌局（$modeTitle），是否继续？")
            .setMessage("上次离桌时已保存断点，继续牌局将恢复牌面与当前回合。")
            .setPositiveButton("继续牌局") { _, _ ->
                launchGame(cp.mode)
                val restored = when {
                    cp is CardCheckpoint -> cardTable.restoreCheckpoint(cp)
                    cp is MahjongCheckpoint -> mjTable.restoreCheckpoint(cp)
                    cp is ZjhCheckpoint -> zjhTable.restoreCheckpoint(cp)
                    else -> false
                }
                if (!restored) {
                    clearCheckpoint()
                    showMsg("断点恢复失败，已开启新局")
                }
            }
            .setNegativeButton("放弃并清空") { _, _ ->
                clearCheckpoint()
                showMsg("已清空断点存档")
            }
            .setCancelable(false)
            .show()
    }

    override fun onDestroy() {
        cardTable.stopTimers()
        mjTable.stopTimers()
        VoiceEngine.release()
        netManager.destroy()
        super.onDestroy()
    }
}
