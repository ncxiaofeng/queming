package com.ncxiaofeng.queming

import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 本地紧凑二进制牌谱屋：每局一个 .qmr 文件，按时间倒序最多保留 [MAX_REPLAYS] 局。
 * 所有持久化操作均做异常兜底，绝不干扰正常牌局、联机同步与断点存档。
 */
object ReplayStore {
    const val MAX_REPLAYS = 100
    private const val DIR = "replays"
    private const val SUFFIX = ".qmr"

    private fun replayDir(ctx: Context): File? = try {
        File(ctx.filesDir, DIR).apply { if (!exists()) mkdirs() }
    } catch (_: Exception) {
        null
    }

    /** 在终局写入一局牌谱；相同毫秒时间戳用 nanoTime 后缀避免文件名冲突。 */
    fun save(
        ctx: Context,
        modeId: String,
        won: Boolean,
        delta: Int,
        summary: String,
        steps: List<ReplayStep>
    ) {
        try {
            val dir = replayDir(ctx) ?: return
            val modeCode = ReplayCodec.modeIdToCode(modeId)
            if (modeCode == 0) return
            val record = ReplayRecord(
                version = ReplayCodec.VERSION,
                modeCode = modeCode,
                timestampMs = System.currentTimeMillis(),
                won = won,
                delta = delta,
                summary = summary,
                steps = steps.toList()
            )
            val bytes = ReplayCodec.encode(record)
            val file = File(dir, "${record.timestampMs}_${System.nanoTime()}$SUFFIX")
            FileOutputStream(file).use { it.write(bytes) }
            prune(ctx)
        } catch (_: Exception) {
            // 牌谱属于附属功能，任何磁盘异常都不能影响结算流程
        }
    }

    /** 读取全部可解码牌谱，按时间倒序返回（文件名 + 记录）。 */
    fun loadAll(ctx: Context): List<Pair<String, ReplayRecord>> {
        return try {
            val dir = replayDir(ctx) ?: return emptyList()
            (dir.listFiles { f -> f.isFile && f.name.endsWith(SUFFIX) } ?: emptyArray())
                .mapNotNull { f ->
                    val rec = ReplayCodec.decode(f.readBytes())
                    if (rec != null) f.name to rec else null
                }
                .sortedByDescending { it.second.timestampMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun delete(ctx: Context, fileName: String) {
        try {
            val dir = replayDir(ctx) ?: return
            // 仅允许删除本目录内的 .qmr 文件，杜绝路径穿越
            if (!fileName.endsWith(SUFFIX) || fileName.contains('/') || fileName.contains('\\')) return
            File(dir, fileName).delete()
        } catch (_: Exception) {}
    }

    fun clearAll(ctx: Context) {
        try {
            val dir = replayDir(ctx) ?: return
            (dir.listFiles { f -> f.isFile && f.name.endsWith(SUFFIX) } ?: emptyArray())
                .forEach { it.delete() }
        } catch (_: Exception) {}
    }

    private fun prune(ctx: Context) {
        try {
            val dir = replayDir(ctx) ?: return
            val files = (dir.listFiles { f -> f.isFile && f.name.endsWith(SUFFIX) } ?: emptyArray())
                .sortedByDescending { it.lastModified() }
            for (i in MAX_REPLAYS until files.size) files[i].delete()
        } catch (_: Exception) {}
    }

    private fun fmtTime(ts: Long): String = try {
        SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(ts))
    } catch (_: Exception) {
        ts.toString()
    }

    private fun fmtDelta(delta: Int): String = if (delta >= 0) "+$delta" else "$delta"

    /** 首页「📜 牌谱」入口：统一国风牌谱列表 + 逐步复盘查看器。 */
    fun showReplayDialog(ctx: Context) {
        ReplayDialogController(ctx).openList()
    }

    /** 管理牌谱列表、删除确认与逐步复盘三个国风弹窗的切换。 */
    private class ReplayDialogController(private val ctx: Context) {
        private var listDialog: Dialog? = null
        private var viewerDialog: Dialog? = null

        fun openList() {
            try {
                viewerDialog?.dismiss()
                viewerDialog = null
                listDialog?.dismiss()
                listDialog = null

                val entries = loadAll(ctx)
                val root = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(12), ctx.dp(10))
                    setBackgroundColor(0xFF0A221A.toInt())
                }
                if (entries.isEmpty()) {
                    root.addView(TextView(ctx).apply {
                        text = "📜 尚无牌谱记录\n完成一局后，紧凑二进制牌谱会自动归档于此（最多 $MAX_REPLAYS 局）。"
                        setTextColor(Palette.TEXT_SUB)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        gravity = Gravity.CENTER
                        setLineSpacing(ctx.dp(4).toFloat(), 1f)
                        setPadding(ctx.dp(12), ctx.dp(28), ctx.dp(12), ctx.dp(28))
                    })
                } else {
                    val totalBytes = entries.sumOf { ReplayCodec.encode(it.second).size }
                    root.addView(TextView(ctx).apply {
                        text = "共 ${entries.size}/$MAX_REPLAYS 局 · 合计 $totalBytes 字节"
                        setTextColor(Palette.GOLD_LIGHT)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        setPadding(ctx.dp(4), 0, ctx.dp(4), ctx.dp(8))
                    })
                    entries.forEach { (fileName, rec) ->
                        val bytesLen = ReplayCodec.encode(rec).size
                        val row = LinearLayout(ctx).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(ctx.dp(10), ctx.dp(8), ctx.dp(8), ctx.dp(8))
                            background = ctx.roundBg(0x44000000, 8, 0x33D4AF37, 1)
                            isClickable = true
                            isFocusable = true
                        }
                        val info = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                        info.addView(TextView(ctx).apply {
                            text = "${ReplayCodec.modeCodeToTitle(rec.modeCode)}  " +
                                (if (rec.won) "✅ 胜" else "❌ 负") + "  ${fmtDelta(rec.delta)} 金豆"
                            setTextColor(if (rec.won) 0xFF86EFAC.toInt() else Palette.GOLD_LIGHT)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                            setTypeface(null, Typeface.BOLD)
                        })
                        info.addView(TextView(ctx).apply {
                            text = "${fmtTime(rec.timestampMs)} · ${rec.steps.size} 步 · $bytesLen 字节"
                            setTextColor(Palette.TEXT_SUB)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                        })
                        row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        row.addView(ctx.makeStyledButton("🗑", "dark", 11f) {
                            delete(ctx, fileName)
                            openList()
                        }, LinearLayout.LayoutParams(ctx.dp(40), LinearLayout.LayoutParams.WRAP_CONTENT))
                        row.setOnClickListener { openViewer(fileName, rec) }
                        root.addView(row, LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = ctx.dp(6) })
                    }
                }

                listDialog = ctx.createQuemingDialog(
                    "📜 雀鸣牌谱屋",
                    root,
                    positiveText = "关闭",
                    negativeText = if (entries.isEmpty()) null else "🗑 清空全部",
                    negativeStyle = "crimson",
                    onNegative = {
                        if (entries.isNotEmpty()) confirmClearAll()
                    }
                )
            } catch (_: Exception) {}
        }

        private fun confirmClearAll() {
            ctx.createQuemingMessageDialog(
                "🗑 清空全部牌谱",
                "将删除本地全部 ${loadAll(ctx).size} 局牌谱，此操作不可恢复。",
                positiveText = "确认清空",
                positiveStyle = "crimson",
                onPositive = {
                    clearAll(ctx)
                    openList()
                },
                negativeText = "取消"
            )
        }

        private fun openViewer(fileName: String, rec: ReplayRecord) {
            try {
                listDialog?.dismiss()
                listDialog = null
                val bytesLen = ReplayCodec.encode(rec).size
                var index = 0
                var expanded = false

                val root = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(12), ctx.dp(10))
                    setBackgroundColor(0xFF0A221A.toInt())
                }
                root.addView(TextView(ctx).apply {
                    text = "🏮 ${ReplayCodec.modeCodeToTitle(rec.modeCode)} · " +
                        (if (rec.won) "✅ 胜" else "❌ 负") + " ${fmtDelta(rec.delta)} 金豆"
                    setTextColor(Palette.GOLD_LIGHT)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    setTypeface(null, Typeface.BOLD)
                })
                root.addView(TextView(ctx).apply {
                    text = "${fmtTime(rec.timestampMs)} · ${rec.steps.size} 步 · $bytesLen 字节"
                    setTextColor(Palette.TEXT_SUB)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    setPadding(0, ctx.dp(2), 0, ctx.dp(6))
                })
                if (rec.summary.isNotBlank()) {
                    root.addView(TextView(ctx).apply {
                        text = rec.summary
                        setTextColor(Palette.TEXT_MAIN)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        setPadding(ctx.dp(8), ctx.dp(6), ctx.dp(8), ctx.dp(6))
                        background = ctx.roundBg(0x44000000, 8, 0x33D4AF37, 1)
                    }, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = ctx.dp(8) })
                }

                val stepLog = TextView(ctx).apply {
                    setTextColor(Palette.TEXT_MAIN)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setLineSpacing(ctx.dp(3).toFloat(), 1f)
                    setPadding(ctx.dp(10), ctx.dp(10), ctx.dp(10), ctx.dp(10))
                    background = ctx.roundBg(0x66041B14, 10, 0x55D4AF37, 1)
                }

                var refresh: () -> Unit = {}
                val btnPrev = ctx.makeStyledButton("⏮ 上一步", "dark", 11.5f) {
                    if (index > 0) { index--; refresh() }
                }
                val btnNext = ctx.makeStyledButton("⏭ 下一步", "gold", 11.5f) {
                    if (index < rec.steps.size - 1) { index++; refresh() }
                }
                lateinit var btnExpand: TextView
                btnExpand = ctx.makeStyledButton("全部展开", "jade", 11.5f) {
                    expanded = !expanded
                    refresh()
                }
                refresh = {
                    stepLog.text = if (rec.steps.isEmpty()) {
                        "本局暂无逐步记录"
                    } else if (expanded) {
                        rec.steps.mapIndexed { i, s ->
                            "${i + 1}. ${ReplayCodec.formatStep(rec.modeCode, s)}"
                        }.joinToString("\n")
                    } else {
                        val step = rec.steps[index]
                        "第 ${index + 1} / ${rec.steps.size} 步\n\n" +
                            ReplayCodec.formatStep(rec.modeCode, step)
                    }
                    btnExpand.text = if (expanded) "收起全部" else "全部展开"
                    btnPrev.setEnabledStyled(!expanded && index > 0)
                    btnNext.setEnabledStyled(!expanded && index < rec.steps.size - 1)
                }
                refresh()

                root.addView(stepLog, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = ctx.dp(8) })
                val nav = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                nav.addView(btnPrev, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { rightMargin = ctx.dp(4) })
                nav.addView(btnNext, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { leftMargin = ctx.dp(4); rightMargin = ctx.dp(4) })
                nav.addView(btnExpand, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { leftMargin = ctx.dp(4) })
                root.addView(nav)

                viewerDialog = ctx.createQuemingDialog(
                    "📜 逐步复盘",
                    root,
                    positiveText = "📜 返回列表",
                    positiveStyle = "gold",
                    onPositive = { openList() },
                    negativeText = "🗑 删除本局",
                    negativeStyle = "crimson",
                    onNegative = {
                        delete(ctx, fileName)
                        openList()
                    }
                )
            } catch (_: Exception) {}
        }
    }
}
