package com.ncxiaofeng.queming

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.view.View
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class AvatarPreset(val icon: String, val name: String, val bgTop: Int, val bgBot: Int)

/** 牌面视觉配置：适老高对比度模式由设置中心读写并联动全局刷新（默认关闭，保持木刻国风不变）。 */
object CardVisualConfig {
    @Volatile var highContrastSenior: Boolean = false

    const val SENIOR_WHITE = 0xFFFFFFFF.toInt()
    const val SENIOR_IVORY = 0xFFF8FAFC.toInt()
    const val SENIOR_RED = 0xFFB91C1C.toInt()
    const val SENIOR_BLACK = 0xFF0B0F19.toInt()
    const val SENIOR_GREEN = 0xFF065F46.toInt()
    const val SENIOR_BLUE = 0xFF1E3A8A.toInt()
    const val CORNER_SCALE = 1.18f
    const val TILE_TEXT_SCALE = 1.12f
}

object ProfileStore {
    val PRESETS = listOf(
        AvatarPreset("🐼", "熊猫雅客", 0xFF14532D.toInt(), 0xFF052E16.toInt()),
        AvatarPreset("🦊", "青衣狐仙", 0xFF7C2D12.toInt(), 0xFF431407.toInt()),
        AvatarPreset("🐯", "锦衣猛虎", 0xFF92400E.toInt(), 0xFF451A03.toInt()),
        AvatarPreset("🐉", "翡翠金龙", 0xFF065F46.toInt(), 0xFF022C22.toInt()),
        AvatarPreset("🦚", "孔雀明王", 0xFF115E59.toInt(), 0xFF042F2E.toInt()),
        AvatarPreset("🐱", "招财灵猫", 0xFF881337.toInt(), 0xFF4C0519.toInt()),
        AvatarPreset("🦢", "仙鹤居士", 0xFF1E3A5F.toInt(), 0xFF0F172A.toInt()),
        AvatarPreset("🀄", "雀神金印", 0xFF991B1B.toInt(), 0xFF450A0A.toInt()),
        AvatarPreset("🍵", "茶道中人", 0xFF365314.toInt(), 0xFF1A2E05.toInt()),
        AvatarPreset("🎋", "墨竹书生", 0xFF0F5132.toInt(), 0xFF072B1B.toInt()),
        AvatarPreset("🌸", "赏樱侠客", 0xFF831843.toInt(), 0xFF500724.toInt()),
        AvatarPreset("👑", "牌桌霸主", 0xFF854D0E.toInt(), 0xFF422006.toInt())
    )

    private var cachedPhoto: Bitmap? = null
    private var photoLoaded = false

    fun getAvatarType(ctx: Context): String =
        ctx.getSharedPreferences("queming_prefs", Context.MODE_PRIVATE).getString("avatar_type", "preset") ?: "preset"

    fun getPresetIdx(ctx: Context): Int =
        ctx.getSharedPreferences("queming_prefs", Context.MODE_PRIVATE).getInt("avatar_preset", 0).coerceIn(0, PRESETS.lastIndex)

    fun setPreset(ctx: Context, idx: Int) {
        ctx.getSharedPreferences("queming_prefs", Context.MODE_PRIVATE).edit()
            .putString("avatar_type", "preset")
            .putInt("avatar_preset", idx.coerceIn(0, PRESETS.lastIndex))
            .apply()
    }

    fun getPhotoBitmap(ctx: Context): Bitmap? {
        if (!photoLoaded) {
            photoLoaded = true
            val f = File(ctx.filesDir, "user_avatar.png")
            if (f.exists()) {
                cachedPhoto = try { BitmapFactory.decodeFile(f.absolutePath) } catch (_: Exception) { null }
            }
        }
        return cachedPhoto
    }

    fun savePhotoFromUri(ctx: Context, uri: Uri): Boolean {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            val maxDim = maxOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
            var sample = 1
            while (maxDim / sample > 512) sample *= 2

            val decOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decOpts) }
                ?: return false

            val side = minOf(raw.width, raw.height)
            val x = (raw.width - side) / 2
            val y = (raw.height - side) / 2
            val square = Bitmap.createBitmap(raw, x, y, side, side)
            val scaled = Bitmap.createScaledBitmap(square, 256, 256, true)
            if (square != raw) square.recycle()
            if (scaled != square) raw.recycle()

            val f = File(ctx.filesDir, "user_avatar.png")
            FileOutputStream(f).use { scaled.compress(Bitmap.CompressFormat.PNG, 92, it) }
            cachedPhoto = scaled
            photoLoaded = true
            ctx.getSharedPreferences("queming_prefs", Context.MODE_PRIVATE).edit()
                .putString("avatar_type", "photo")
                .apply()
            true
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Circular gold-rimmed user or preset avatar view.
 */
/**
 * Rounded-square gold-rimmed in-app brand icon view (matches the launcher icon).
 */
class AppLogoView(context: Context) : View(context) {
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Palette.GOLD_MAIN
    }
    private val rect = RectF()
    private val clipPath = Path()

    companion object {
        private var cachedLogo: Bitmap? = null
        private fun getLogo(ctx: Context): Bitmap? {
            if (cachedLogo == null) {
                cachedLogo = try {
                    ctx.assets.open("app_icon.webp").use { BitmapFactory.decodeStream(it) }
                } catch (_: Exception) { null }
            }
            return cachedLogo
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 2f || h <= 2f) return
        val rad = w * 0.22f
        val sw = (w * 0.045f).coerceIn(1.5f, 3.5f)
        rect.set(sw / 2f, sw / 2f, w - sw / 2f, h - sw / 2f)

        val bmp = getLogo(context)
        if (bmp != null && !bmp.isRecycled) {
            canvas.save()
            clipPath.reset()
            clipPath.addRoundRect(rect, rad, rad, Path.Direction.CW)
            canvas.clipPath(clipPath)
            canvas.drawBitmap(bmp, null, rect, bmpPaint)
            canvas.restore()
        }
        borderPaint.strokeWidth = sw
        canvas.drawRoundRect(rect, rad, rad, borderPaint)
    }
}

class AvatarView(context: Context, private val fixedPresetIdx: Int? = null) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Palette.GOLD_MAIN
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val clipPath = Path()

    fun refresh() = invalidate()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = min(w, h) / 2f
        val cx = w / 2f
        val cy = h / 2f
        val strokeW = (r * 0.11f).coerceIn(2f, 5f)
        val innerR = r - strokeW

        val usePhoto = fixedPresetIdx == null && ProfileStore.getAvatarType(context) == "photo"
        val bmp = if (usePhoto) ProfileStore.getPhotoBitmap(context) else null

        canvas.save()
        clipPath.reset()
        clipPath.addCircle(cx, cy, innerR, Path.Direction.CW)
        canvas.clipPath(clipPath)

        if (bmp != null && !bmp.isRecycled) {
            paint.shader = null
            canvas.drawBitmap(bmp, null, RectF(cx - innerR, cy - innerR, cx + innerR, cy + innerR), paint)
        } else {
            val idx = fixedPresetIdx ?: ProfileStore.getPresetIdx(context)
            val preset = ProfileStore.PRESETS[idx.coerceIn(0, ProfileStore.PRESETS.lastIndex)]
            paint.shader = LinearGradient(cx, cy - innerR, cx, cy + innerR, preset.bgTop, preset.bgBot, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, innerR, paint)
            paint.shader = null

            textPaint.textSize = innerR * 1.12f
            val fm = textPaint.fontMetrics
            val baseline = cy - (fm.ascent + fm.descent) / 2f
            canvas.drawText(preset.icon, cx, baseline, textPaint)
        }
        canvas.restore()

        borderPaint.strokeWidth = strokeW
        canvas.drawCircle(cx, cy, r - strokeW / 2f, borderPaint)
    }
}

/**
 * Authentic vector-drawn Playing Card View (ivory card stock, real vector pips,
 * casino pip layouts, royal court frames, imperial Jokers, and crimson lattice card back).
 */
/**
 * Lazy in-memory cache for high-resolution vintage playing card textures bundled in assets/cards/.
 */
object CardArtCache {
    private val cache = HashMap<String, Bitmap?>()

    fun get(ctx: Context, key: String): Bitmap? {
        if (cache.containsKey(key)) return cache[key]
        val bmp = try {
            ctx.assets.open("cards/$key.webp").use { BitmapFactory.decodeStream(it) }
        } catch (_: Exception) {
            null
        }
        cache[key] = bmp
        return bmp
    }

    fun keyFor(card: PlayingCard?, faceDown: Boolean): String? {
        if (faceDown || card == null) return "card_back"
        if (card.rank == 17) return "card_joker_big"
        if (card.rank == 16) return "card_joker_small"
        val s = when (card.suit) {
            "♠" -> "s"; "♥" -> "h"; "♣" -> "c"; "♦" -> "d"; else -> return null
        }
        if (card.rank == 14) return "card_14_$s"
        if (card.rank in 11..13) return "card_${card.rank}_$s"
        return null
    }
}

class PlayingCardView(
    context: Context,
    private val card: PlayingCard?,
    private val isLaizi: Boolean = false,
    private val isSelected: Boolean = false,
    private val faceDown: Boolean = false,
    private val compact: Boolean = false
) : View(context) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }
    private val rect = RectF()
    private val innerRect = RectF()
    private val clipPath = Path()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 2f || h <= 2f) return
        val rad = (w * 0.11f).coerceIn(context.dp(4).toFloat(), context.dp(8).toFloat())
        val hc = CardVisualConfig.highContrastSenior

        rect.set(1.2f, 1.2f, w - 1.2f, h - 1.2f)

        // Check if we have a real high-res vintage texture for this card (JQK, Jokers, A♠, Card Back)
        val artKey = CardArtCache.keyFor(card, faceDown)
        val artBmp = if (artKey != null) CardArtCache.get(context, artKey) else null
        if (artBmp != null && !artBmp.isRecycled) {
            canvas.save()
            clipPath.reset()
            clipPath.addRoundRect(rect, rad, rad, Path.Direction.CW)
            canvas.clipPath(clipPath)
            canvas.drawBitmap(artBmp, null, rect, bmpPaint)
            if (isLaizi && !faceDown) {
                bgPaint.shader = null
                bgPaint.color = 0x3AFACC15
                canvas.drawRect(rect, bgPaint)
            }
            canvas.restore()

            borderPaint.color = when {
                isSelected -> 0xFFF5C842.toInt()
                hc -> CardVisualConfig.SENIOR_BLACK
                isLaizi && !faceDown -> Palette.GOLD_MAIN
                else -> 0xFFB8AB8E.toInt()
            }
            borderPaint.strokeWidth = when {
                isSelected -> context.dp(if (hc) 3 else 2).toFloat()
                hc -> context.dp(2).toFloat()
                else -> context.dp(1).toFloat()
            }
            canvas.drawRoundRect(rect, rad, rad, borderPaint)

            if (isLaizi && !faceDown) drawLaiziSeal(canvas, w)
            return
        }

        if (faceDown || card == null) {
            drawCardBack(canvas, w, h, rad)
            return
        }

        // 适老高对比度：纯白牌底 + 深色加粗外框；默认保持木刻国风象牙渐变
        if (hc) {
            bgPaint.shader = null
            bgPaint.color = CardVisualConfig.SENIOR_WHITE
        } else {
            val topCol = if (isLaizi) 0xFFFFF9DC.toInt() else 0xFFFAF5E8.toInt()
            val botCol = if (isLaizi) 0xFFFDE68A.toInt() else 0xFFEDE4CE.toInt()
            bgPaint.shader = LinearGradient(0f, 0f, 0f, h, topCol, botCol, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(rect, rad, rad, bgPaint)
        bgPaint.shader = null

        // Outer border (golden highlight when selected)
        borderPaint.color = when {
            isSelected -> 0xFFF5C842.toInt()
            hc -> CardVisualConfig.SENIOR_BLACK
            isLaizi -> Palette.GOLD_MAIN
            else -> 0xFFB8AB8E.toInt()
        }
        borderPaint.strokeWidth = when {
            isSelected -> context.dp(if (hc) 3 else 2).toFloat()
            hc -> context.dp(2).toFloat()
            else -> context.dp(1).toFloat()
        }
        canvas.drawRoundRect(rect, rad, rad, borderPaint)

        val suitCol = when {
            hc && card.isRed -> CardVisualConfig.SENIOR_RED
            hc -> CardVisualConfig.SENIOR_BLACK
            card.isRed -> 0xFFBE2026.toInt()
            else -> 0xFF1B2028.toInt()
        }
        pipPaint.color = suitCol
        textPaint.color = suitCol



        if (card.rank >= 16) {
            drawJokerFace(canvas, w, h, card.rank == 17)
        } else {
            drawCornerIndices(canvas, w, h, card, suitCol)
            if (!compact && w >= context.dp(40)) {
                drawCenterArt(canvas, w, h, card, suitCol)
            } else {
                drawSuitPip(canvas, card.suit, w * 0.54f, h * 0.64f, min(w, h) * 0.24f, suitCol)
            }
        }

        if (isLaizi) drawLaiziSeal(canvas, w)
    }

    private fun drawLaiziSeal(canvas: Canvas, w: Float) {
        val br = (w * 0.16f).coerceIn(context.dp(6).toFloat(), context.dp(10).toFloat())
        val bx = w - br - context.dp(3)
        val by = br + context.dp(3)
        pipPaint.color = 0xFFD97706.toInt()
        canvas.drawCircle(bx, by, br, pipPaint)
        borderPaint.color = 0xFFFFF3B0.toInt()
        borderPaint.strokeWidth = 1f
        canvas.drawCircle(bx, by, br, borderPaint)
        textPaint.color = 0xFFFFFBEB.toInt()
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = br * 1.25f
        val fm = textPaint.fontMetrics
        canvas.drawText("赖", bx, by - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private fun drawCardBack(canvas: Canvas, w: Float, h: Float, rad: Float) {
        bgPaint.shader = LinearGradient(0f, 0f, w, h, 0xFF991B1B.toInt(), 0xFF4C090C.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect, rad, rad, bgPaint)
        bgPaint.shader = null

        borderPaint.color = Palette.GOLD_MAIN
        borderPaint.strokeWidth = context.dp(1).toFloat()
        canvas.drawRoundRect(rect, rad, rad, borderPaint)

        val pad = (w * 0.11f).coerceAtLeast(3f)
        innerRect.set(pad, pad, w - pad, h - pad)
        borderPaint.color = 0x99F8E3A3.toInt()
        borderPaint.strokeWidth = 1f
        canvas.drawRoundRect(innerRect, rad * 0.6f, rad * 0.6f, borderPaint)

        // Subtle diamond lattice
        canvas.save()
        canvas.clipRect(innerRect)
        linePaint.color = 0x30F8E3A3
        linePaint.strokeWidth = 1f
        val step = (w * 0.20f).coerceAtLeast(6f)
        var x = -h
        while (x < w + h) {
            canvas.drawLine(x, 0f, x + h, h, linePaint)
            canvas.drawLine(x + h, 0f, x, h, linePaint)
            x += step
        }
        canvas.restore()

        // Center gold medallion
        val mr = min(w, h) * 0.22f
        pipPaint.color = 0xFF5C0D11.toInt()
        canvas.drawCircle(w / 2f, h / 2f, mr, pipPaint)
        borderPaint.color = Palette.GOLD_LIGHT
        borderPaint.strokeWidth = 1.4f
        canvas.drawCircle(w / 2f, h / 2f, mr, borderPaint)

        textPaint.color = Palette.GOLD_LIGHT
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = mr * 1.15f
        val fm = textPaint.fontMetrics
        canvas.drawText("雀", w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private fun drawCornerIndices(canvas: Canvas, w: Float, h: Float, c: PlayingCard, col: Int) {
        val lbl = CardRules.rankLabel(c.rank)
        val hc = CardVisualConfig.highContrastSenior
        val scale = if (hc) CardVisualConfig.CORNER_SCALE else 1f
        val cx = w * 0.185f
        val rankSize = (w * (if (lbl == "10") 0.215f else 0.255f) * scale)
            .coerceIn(context.dp(if (hc) 11 else 9).toFloat(), context.dp(if (hc) 19 else 16).toFloat())
        val pipSize = (w * 0.155f * scale)
            .coerceIn(context.dp(if (hc) 7 else 6).toFloat(), context.dp(if (hc) 13 else 11).toFloat())

        textPaint.color = col
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = rankSize
        textPaint.textScaleX = if (lbl == "10") 0.84f else 1f

        val topRankY = h * 0.055f - textPaint.fontMetrics.ascent
        val topPipY = topRankY + pipSize * 0.88f

        // Top-left index
        canvas.drawText(lbl, cx, topRankY, textPaint)
        drawSuitPip(canvas, c.suit, cx, topPipY, pipSize, col)

        // Bottom-right inverted 180° index (real poker card!)
        if (!compact && w >= context.dp(42)) {
            canvas.save()
            canvas.rotate(180f, w / 2f, h / 2f)
            canvas.drawText(lbl, cx, topRankY, textPaint)
            drawSuitPip(canvas, c.suit, cx, topPipY, pipSize, col)
            canvas.restore()
        }
        textPaint.textScaleX = 1f
    }

    private fun drawCenterArt(canvas: Canvas, w: Float, h: Float, c: PlayingCard, col: Int) {
        when (c.rank) {
            14 -> { // Unified classic Ace across all 4 suits
                val pipS = min(w, h) * 0.42f
                drawSuitPip(canvas, c.suit, w / 2f, h / 2f, pipS, col)
            }
            in 11..13 -> { // Court Cards J, Q, K
                drawCourtArt(canvas, w, h, c, col)
            }
            else -> { // Number cards 2..10 with real poker pip layouts!
                val positions = pipLayout(c.rank)
                val pipS = (min(w, h) * when {
                    c.rank <= 4 -> 0.19f
                    c.rank <= 7 -> 0.165f
                    else -> 0.145f
                })
                val boxL = w * 0.31f
                val boxR = w * 0.69f
                val boxT = h * 0.21f
                val boxB = h * 0.79f
                for ((nx, ny, flip) in positions) {
                    val px = boxL + (boxR - boxL) * nx
                    val py = boxT + (boxB - boxT) * ny
                    canvas.save()
                    if (flip) canvas.rotate(180f, px, py)
                    drawSuitPip(canvas, c.suit, px, py, pipS, col)
                    canvas.restore()
                }
            }
        }
    }

    private fun drawCourtArt(canvas: Canvas, w: Float, h: Float, c: PlayingCard, col: Int) {
        val fl = w * 0.28f
        val fr = w * 0.72f
        val ft = h * 0.19f
        val fb = h * 0.81f
        innerRect.set(fl, ft, fr, fb)

        // Soft royal tinted backdrop
        bgPaint.shader = LinearGradient(
            fl, ft, fr, fb,
            if (c.isRed) 0x16DC2626 else 0x141E293B,
            0x18D4AF37,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(innerRect, 4f, 4f, bgPaint)
        bgPaint.shader = null

        // Double golden royal frame
        borderPaint.color = 0xBBD4AF37.toInt()
        borderPaint.strokeWidth = 1.3f
        canvas.drawRoundRect(innerRect, 4f, 4f, borderPaint)

        // Vector royal crown at top of frame
        val cw = (fr - fl) * 0.56f
        val ch = cw * 0.45f
        val ccx = (fl + fr) / 2f
        val ccy = ft + ch * 1.15f
        path.reset()
        path.moveTo(ccx - cw / 2f, ccy + ch / 2f)
        path.lineTo(ccx - cw * 0.46f, ccy - ch * 0.35f)
        path.lineTo(ccx - cw * 0.18f, ccy + ch * 0.05f)
        path.lineTo(ccx, ccy - ch * 0.55f)
        path.lineTo(ccx + cw * 0.18f, ccy + ch * 0.05f)
        path.lineTo(ccx + cw * 0.46f, ccy - ch * 0.35f)
        path.lineTo(ccx + cw / 2f, ccy + ch / 2f)
        path.close()
        pipPaint.color = Palette.GOLD_MAIN
        canvas.drawPath(path, pipPaint)

        // Regal letter + suit emblem
        val lbl = CardRules.rankLabel(c.rank)
        textPaint.color = col
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = (fr - fl) * 0.72f
        val fm = textPaint.fontMetrics
        canvas.drawText(lbl, ccx, h * 0.53f - (fm.ascent + fm.descent) / 2f, textPaint)
        drawSuitPip(canvas, c.suit, ccx, fb - (fb - ft) * 0.21f, (fr - fl) * 0.44f, col)
    }

    private fun drawJokerFace(canvas: Canvas, w: Float, h: Float, isBig: Boolean) {
        val hc = CardVisualConfig.highContrastSenior
        val mainCol = when {
            hc && isBig -> CardVisualConfig.SENIOR_RED
            hc -> CardVisualConfig.SENIOR_BLACK
            isBig -> 0xFFC81E2B.toInt()
            else -> 0xFF1E293B.toInt()
        }
        val accentCol = if (isBig) Palette.GOLD_MAIN else 0xFF64748B.toInt()

        // Vertical corner label (大 / 王 or 小 / 王)
        val cx = w * 0.175f
        val sz = (w * 0.21f * if (hc) CardVisualConfig.CORNER_SCALE else 1f)
            .coerceIn(context.dp(if (hc) 10 else 8).toFloat(), context.dp(if (hc) 16 else 13).toFloat())
        textPaint.color = mainCol
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = sz
        val topY = h * 0.07f - textPaint.fontMetrics.ascent
        canvas.drawText(if (isBig) "大" else "小", cx, topY, textPaint)
        canvas.drawText("王", cx, topY + sz * 1.08f, textPaint)

        if (!compact && w >= context.dp(42)) {
            canvas.save()
            canvas.rotate(180f, w / 2f, h / 2f)
            canvas.drawText(if (isBig) "大" else "小", cx, topY, textPaint)
            canvas.drawText("王", cx, topY + sz * 1.08f, textPaint)
            canvas.restore()
        }

        // Center ornate jester crown + star medallion
        val ccx = w * 0.54f
        val ccy = h * 0.50f
        val r = min(w, h) * 0.24f

        borderPaint.color = accentCol
        borderPaint.strokeWidth = 1.6f
        canvas.drawCircle(ccx, ccy, r, borderPaint)

        // Jester 3-point crown
        path.reset()
        path.moveTo(ccx - r * 0.72f, ccy + r * 0.28f)
        path.lineTo(ccx - r * 0.78f, ccy - r * 0.36f)
        path.lineTo(ccx - r * 0.26f, ccy - r * 0.02f)
        path.lineTo(ccx, ccy - r * 0.64f)
        path.lineTo(ccx + r * 0.26f, ccy - r * 0.02f)
        path.lineTo(ccx + r * 0.78f, ccy - r * 0.36f)
        path.lineTo(ccx + r * 0.72f, ccy + r * 0.28f)
        path.close()
        pipPaint.color = mainCol
        canvas.drawPath(path, pipPaint)

        // Bells on crown tips
        pipPaint.color = accentCol
        val br = r * 0.13f
        canvas.drawCircle(ccx - r * 0.78f, ccy - r * 0.38f, br, pipPaint)
        canvas.drawCircle(ccx, ccy - r * 0.66f, br, pipPaint)
        canvas.drawCircle(ccx + r * 0.78f, ccy - r * 0.38f, br, pipPaint)

        // Base ribbon
        pipPaint.color = accentCol
        canvas.drawRoundRect(RectF(ccx - r * 0.72f, ccy + r * 0.32f, ccx + r * 0.72f, ccy + r * 0.52f), 3f, 3f, pipPaint)
    }

    private fun drawSuitPip(canvas: Canvas, suit: String, cx: Float, cy: Float, size: Float, col: Int) {
        val r = size * 0.5f
        pipPaint.color = col
        path.reset()
        when (suit) {
            "♦" -> {
                path.moveTo(cx, cy - r * 1.12f)
                path.quadTo(cx + r * 0.38f, cy - r * 0.38f, cx + r * 0.88f, cy)
                path.quadTo(cx + r * 0.38f, cy + r * 0.38f, cx, cy + r * 1.12f)
                path.quadTo(cx - r * 0.38f, cy + r * 0.38f, cx - r * 0.88f, cy)
                path.quadTo(cx - r * 0.38f, cy - r * 0.38f, cx, cy - r * 1.12f)
                path.close()
                canvas.drawPath(path, pipPaint)
            }
            "♥" -> {
                path.moveTo(cx, cy + r * 1.02f)
                path.cubicTo(cx - r * 1.15f, cy + r * 0.28f, cx - r * 1.10f, cy - r * 0.85f, cx - r * 0.45f, cy - r * 0.88f)
                path.cubicTo(cx - r * 0.15f, cy - r * 0.90f, cx, cy - r * 0.55f, cx, cy - r * 0.34f)
                path.cubicTo(cx, cy - r * 0.55f, cx + r * 0.15f, cy - r * 0.90f, cx + r * 0.45f, cy - r * 0.88f)
                path.cubicTo(cx + r * 1.10f, cy - r * 0.85f, cx + r * 1.15f, cy + r * 0.28f, cx, cy + r * 1.02f)
                path.close()
                canvas.drawPath(path, pipPaint)
            }
            "♠" -> {
                path.moveTo(cx, cy - r * 1.08f)
                path.cubicTo(cx + r * 1.08f, cy - r * 0.15f, cx + r * 1.05f, cy + r * 0.65f, cx + r * 0.38f, cy + r * 0.62f)
                path.cubicTo(cx + r * 0.18f, cy + r * 0.60f, cx + r * 0.08f, cy + r * 0.45f, cx + r * 0.08f, cy + r * 0.45f)
                path.lineTo(cx + r * 0.34f, cy + r * 1.02f)
                path.lineTo(cx - r * 0.34f, cy + r * 1.02f)
                path.lineTo(cx - r * 0.08f, cy + r * 0.45f)
                path.cubicTo(cx - r * 0.08f, cy + r * 0.45f, cx - r * 0.18f, cy + r * 0.60f, cx - r * 0.38f, cy + r * 0.62f)
                path.cubicTo(cx - r * 1.05f, cy + r * 0.65f, cx - r * 1.08f, cy - r * 0.15f, cx, cy - r * 1.08f)
                path.close()
                canvas.drawPath(path, pipPaint)
            }
            "♣" -> {
                val lobeR = r * 0.43f
                canvas.drawCircle(cx, cy - r * 0.46f, lobeR, pipPaint)
                canvas.drawCircle(cx - r * 0.46f, cy + r * 0.10f, lobeR, pipPaint)
                canvas.drawCircle(cx + r * 0.46f, cy + r * 0.10f, lobeR, pipPaint)
                canvas.drawCircle(cx, cy + r * 0.02f, lobeR * 0.55f, pipPaint)
                path.moveTo(cx - r * 0.12f, cy + r * 0.18f)
                path.lineTo(cx + r * 0.12f, cy + r * 0.18f)
                path.lineTo(cx + r * 0.34f, cy + r * 1.02f)
                path.lineTo(cx - r * 0.34f, cy + r * 1.02f)
                path.close()
                canvas.drawPath(path, pipPaint)
            }
        }
    }

    private fun pipLayout(rank: Int): List<Triple<Float, Float, Boolean>> = when (rank) {
        15 -> listOf(Triple(0.5f, 0.15f, false), Triple(0.5f, 0.85f, true)) // 2
        3 -> listOf(Triple(0.5f, 0.12f, false), Triple(0.5f, 0.5f, false), Triple(0.5f, 0.88f, true))
        4 -> listOf(Triple(0.22f, 0.14f, false), Triple(0.78f, 0.14f, false), Triple(0.22f, 0.86f, true), Triple(0.78f, 0.86f, true))
        5 -> listOf(Triple(0.22f, 0.14f, false), Triple(0.78f, 0.14f, false), Triple(0.5f, 0.5f, false), Triple(0.22f, 0.86f, true), Triple(0.78f, 0.86f, true))
        6 -> listOf(
            Triple(0.22f, 0.12f, false), Triple(0.78f, 0.12f, false),
            Triple(0.22f, 0.50f, false), Triple(0.78f, 0.50f, false),
            Triple(0.22f, 0.88f, true), Triple(0.78f, 0.88f, true)
        )
        7 -> listOf(
            Triple(0.22f, 0.12f, false), Triple(0.78f, 0.12f, false),
            Triple(0.50f, 0.31f, false),
            Triple(0.22f, 0.50f, false), Triple(0.78f, 0.50f, false),
            Triple(0.22f, 0.88f, true), Triple(0.78f, 0.88f, true)
        )
        8 -> listOf(
            Triple(0.22f, 0.12f, false), Triple(0.78f, 0.12f, false),
            Triple(0.50f, 0.31f, false),
            Triple(0.22f, 0.50f, false), Triple(0.78f, 0.50f, false),
            Triple(0.50f, 0.69f, true),
            Triple(0.22f, 0.88f, true), Triple(0.78f, 0.88f, true)
        )
        9 -> listOf(
            Triple(0.20f, 0.10f, false), Triple(0.80f, 0.10f, false),
            Triple(0.20f, 0.36f, false), Triple(0.80f, 0.36f, false),
            Triple(0.50f, 0.50f, false),
            Triple(0.20f, 0.64f, true), Triple(0.80f, 0.64f, true),
            Triple(0.20f, 0.90f, true), Triple(0.80f, 0.90f, true)
        )
        10 -> listOf(
            Triple(0.20f, 0.08f, false), Triple(0.80f, 0.08f, false),
            Triple(0.50f, 0.22f, false),
            Triple(0.20f, 0.36f, false), Triple(0.80f, 0.36f, false),
            Triple(0.20f, 0.64f, true), Triple(0.80f, 0.64f, true),
            Triple(0.50f, 0.78f, true),
            Triple(0.20f, 0.92f, true), Triple(0.80f, 0.92f, true)
        )
        else -> listOf(Triple(0.5f, 0.5f, false))
    }
}

/**
 * Authentic 3D Carved Jade-and-Ivory Mahjong Tile View.
 * Draws traditional 筒 (concentric dots), 条 (bamboo stalks & 幺鸡), 万 (calligraphy), and 字牌 (including classic 白板 frame).
 */
class MahjongTileView(
    context: Context,
    private val tile: MjTile,
    private val isLaizi: Boolean = false,
    private val isSelected: Boolean = false,
    private val isHighlighted: Boolean = false
) : View(context) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 2f || h <= 2f) return
        val rad = (w * 0.14f).coerceIn(3f, context.dp(6).toFloat())
        val jadeTopH = (h * 0.13f).coerceAtLeast(3f)
        val hc = CardVisualConfig.highContrastSenior

        // 1. 3D Emerald Jade Back Layer (visible at top edge)
        rect.set(1f, 1f, w - 1f, h - 1f)
        fillPaint.shader = LinearGradient(0f, 0f, 0f, h, 0xFF158059.toInt(), 0xFF064E3B.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect, rad, rad, fillPaint)
        fillPaint.shader = null

        // 2. Carved Ivory Front Face (offset below jade rim)
        val faceTop = jadeTopH
        val faceRect = RectF(1.5f, faceTop, w - 1.5f, h - 1.5f)
        val ivTop = if (hc) CardVisualConfig.SENIOR_WHITE else if (isLaizi) 0xFFFFF9DC.toInt() else 0xFFFAF5E8.toInt()
        val ivBot = if (hc) CardVisualConfig.SENIOR_IVORY else if (isLaizi) 0xFFFDE68A.toInt() else 0xFFE8DEC6.toInt()
        fillPaint.shader = LinearGradient(0f, faceTop, 0f, h, ivTop, ivBot, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(faceRect, rad * 0.85f, rad * 0.85f, fillPaint)
        fillPaint.shader = null

        // Subtle recessed inner bevel on ivory face
        strokePaint.color = if (hc) 0xFF475569.toInt() else 0x55C7B899
        strokePaint.strokeWidth = if (hc) 1.4f else 1f
        canvas.drawRoundRect(RectF(faceRect.left + 2f, faceRect.top + 2f, faceRect.right - 2f, faceRect.bottom - 2f), rad * 0.65f, rad * 0.65f, strokePaint)

        // Outer border (golden halo when selected or last discard)
        strokePaint.color = if (isSelected || isHighlighted) 0xFFFACC15.toInt()
        else if (hc) CardVisualConfig.SENIOR_BLACK
        else 0xFF0A4732.toInt()
        strokePaint.strokeWidth = if (isSelected || isHighlighted) context.dp(if (hc) 3 else 2).toFloat()
        else if (hc) context.dp(2).toFloat()
        else 1.2f
        canvas.drawRoundRect(rect, rad, rad, strokePaint)

        // 3. Traditional Tile Artwork inside faceRect
        val padX = w * 0.11f
        val padY = (h - faceTop) * 0.09f
        val artL = faceRect.left + padX
        val artR = faceRect.right - padX
        val artT = faceRect.top + padY
        val artB = faceRect.bottom - padY

        when (tile.suit) {
            "tong" -> drawTong(canvas, tile.v, artL, artT, artR, artB)
            "tiao" -> drawTiao(canvas, tile.v, artL, artT, artR, artB)
            "wan" -> drawWan(canvas, tile.v, artL, artT, artR, artB)
            else -> drawHonor(canvas, tile.v, artL, artT, artR, artB)
        }

        // Laizi mini badge
        if (isLaizi && w >= context.dp(24)) {
            val br = (w * 0.16f).coerceIn(4f, context.dp(7).toFloat())
            val bx = w - br - 2.5f
            val by = faceTop + br + 2f
            fillPaint.color = 0xFFD97706.toInt()
            canvas.drawCircle(bx, by, br, fillPaint)
            textPaint.color = 0xFFFFFBEB.toInt()
            textPaint.textSize = br * 1.25f
            val fm = textPaint.fontMetrics
            canvas.drawText("赖", bx, by - (fm.ascent + fm.descent) / 2f, textPaint)
        }
    }

    private val isHighContrast: Boolean get() = CardVisualConfig.highContrastSenior
    private val tileTextScale: Float get() = if (isHighContrast) CardVisualConfig.TILE_TEXT_SCALE else 1f
    private fun inkCol(): Int = if (isHighContrast) CardVisualConfig.SENIOR_BLACK else 0xFF1E293B.toInt()
    private fun redCol(): Int = if (isHighContrast) CardVisualConfig.SENIOR_RED else 0xFFDC2626.toInt()
    private fun greenCol(): Int = if (isHighContrast) CardVisualConfig.SENIOR_GREEN else 0xFF047857.toInt()
    private fun blueCol(): Int = if (isHighContrast) CardVisualConfig.SENIOR_BLUE else 0xFF1D4ED8.toInt()

    private fun drawWan(canvas: Canvas, v: Int, l: Float, t: Float, r: Float, b: Float) {
        val cx = (l + r) / 2f
        val ah = b - t
        val aw = r - l
        // Top Chinese numeral in deep navy-ink
        textPaint.color = inkCol()
        textPaint.textSize = min(aw * 0.88f, ah * 0.44f) * tileTextScale
        var fm = textPaint.fontMetrics
        canvas.drawText(MjRules.CN_NUM[v], cx, t + ah * 0.26f - (fm.ascent + fm.descent) / 2f, textPaint)

        // Bottom 萬 in classic vermilion red
        textPaint.color = if (isHighContrast) CardVisualConfig.SENIOR_RED else 0xFFB91C1C.toInt()
        textPaint.textSize = min(aw * 0.92f, ah * 0.48f) * tileTextScale
        fm = textPaint.fontMetrics
        canvas.drawText("萬", cx, t + ah * 0.74f - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private fun drawHonor(canvas: Canvas, v: Int, l: Float, t: Float, r: Float, b: Float) {
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        val aw = r - l
        val ah = b - t
        if (v == 7) {
            // Classic 白板 (double cobalt-blue rectangular carved frame)
            strokePaint.color = blueCol()
            strokePaint.strokeWidth = (aw * 0.08f).coerceAtLeast(if (isHighContrast) 1.8f else 1.4f)
            canvas.drawRoundRect(RectF(l + aw * 0.06f, t + ah * 0.06f, r - aw * 0.06f, b - ah * 0.06f), 3f, 3f, strokePaint)
            strokePaint.strokeWidth = (aw * 0.04f).coerceAtLeast(if (isHighContrast) 1.2f else 0.9f)
            canvas.drawRoundRect(RectF(l + aw * 0.18f, t + ah * 0.16f, r - aw * 0.18f, b - ah * 0.16f), 2f, 2f, strokePaint)
            return
        }
        val ch = if (v == 6) "發" else (MjRules.HONORS[v] ?: "中")
        textPaint.color = when (v) {
            5 -> redCol() // 中 crimson
            6 -> greenCol() // 發 emerald
            else -> inkCol() // 东南西北 deep ink
        }
        textPaint.textSize = min(aw * 1.05f, ah * 0.68f) * tileTextScale
        val fm = textPaint.fontMetrics
        canvas.drawText(ch, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private fun drawCirclePip(canvas: Canvas, cx: Float, cy: Float, radius: Float, outerCol: Int, coreCol: Int) {
        fillPaint.color = outerCol
        canvas.drawCircle(cx, cy, radius, fillPaint)
        fillPaint.color = 0xFFFFFEF8.toInt()
        canvas.drawCircle(cx, cy, radius * 0.62f, fillPaint)
        fillPaint.color = coreCol
        canvas.drawCircle(cx, cy, radius * 0.36f, fillPaint)
    }

    private fun drawTong(canvas: Canvas, v: Int, l: Float, t: Float, r: Float, b: Float) {
        val aw = r - l
        val ah = b - t
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        val green = greenCol()
        val blue = blueCol()
        val red = redCol()

        if (v == 1) {
            // Ornate 1筒 floral medallion
            val mr = min(aw, ah) * 0.44f
            fillPaint.color = green
            canvas.drawCircle(cx, cy, mr, fillPaint)
            fillPaint.color = 0xFFFFFEF8.toInt()
            canvas.drawCircle(cx, cy, mr * 0.78f, fillPaint)
            // 6 petals around core
            fillPaint.color = blue
            for (k in 0 until 6) {
                val ang = k * Math.PI / 3.0
                val px = cx + (mr * 0.54f * cos(ang)).toFloat()
                val py = cy + (mr * 0.54f * sin(ang)).toFloat()
                canvas.drawCircle(px, py, mr * 0.16f, fillPaint)
            }
            fillPaint.color = red
            canvas.drawCircle(cx, cy, mr * 0.34f, fillPaint)
            fillPaint.color = Palette.GOLD_LIGHT
            canvas.drawCircle(cx, cy, mr * 0.13f, fillPaint)
            return
        }

        val dots: List<Triple<Float, Float, Int>> = when (v) {
            2 -> listOf(Triple(0.5f, 0.25f, green), Triple(0.5f, 0.75f, blue))
            3 -> listOf(Triple(0.22f, 0.18f, blue), Triple(0.5f, 0.5f, red), Triple(0.78f, 0.82f, green))
            4 -> listOf(Triple(0.26f, 0.24f, blue), Triple(0.74f, 0.24f, green), Triple(0.26f, 0.76f, green), Triple(0.74f, 0.76f, blue))
            5 -> listOf(
                Triple(0.24f, 0.20f, blue), Triple(0.76f, 0.20f, green),
                Triple(0.50f, 0.50f, red),
                Triple(0.24f, 0.80f, green), Triple(0.76f, 0.80f, blue)
            )
            6 -> listOf(
                Triple(0.26f, 0.18f, green), Triple(0.74f, 0.18f, green),
                Triple(0.26f, 0.54f, red), Triple(0.74f, 0.54f, red),
                Triple(0.26f, 0.84f, red), Triple(0.74f, 0.84f, red)
            )
            7 -> listOf(
                Triple(0.20f, 0.14f, green), Triple(0.50f, 0.24f, green), Triple(0.80f, 0.34f, green),
                Triple(0.26f, 0.60f, red), Triple(0.74f, 0.60f, red),
                Triple(0.26f, 0.86f, red), Triple(0.74f, 0.86f, red)
            )
            8 -> listOf(
                Triple(0.26f, 0.14f, blue), Triple(0.74f, 0.14f, blue),
                Triple(0.26f, 0.38f, blue), Triple(0.74f, 0.38f, blue),
                Triple(0.26f, 0.62f, blue), Triple(0.74f, 0.62f, blue),
                Triple(0.26f, 0.86f, blue), Triple(0.74f, 0.86f, blue)
            )
            else -> listOf(
                Triple(0.18f, 0.16f, green), Triple(0.50f, 0.16f, green), Triple(0.82f, 0.16f, green),
                Triple(0.18f, 0.50f, red), Triple(0.50f, 0.50f, red), Triple(0.82f, 0.50f, red),
                Triple(0.18f, 0.84f, blue), Triple(0.50f, 0.84f, blue), Triple(0.82f, 0.84f, blue)
            )
        }
        val rad = min(aw, ah) * when {
            v <= 3 -> 0.22f
            v <= 5 -> 0.19f
            v <= 7 -> 0.16f
            else -> 0.145f
        }
        for ((nx, ny, col) in dots) {
            drawCirclePip(canvas, l + aw * nx, t + ah * ny, rad, col, col)
        }
    }

    private fun drawBambooStalk(canvas: Canvas, cx: Float, cy: Float, bw: Float, bh: Float, col: Int) {
        fillPaint.color = col
        val r = bw * 0.45f
        canvas.drawRoundRect(RectF(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f), r, r, fillPaint)
        // Center bamboo node highlight
        fillPaint.color = 0xFFFFFEF8.toInt()
        canvas.drawRect(cx - bw * 0.42f, cy - bh * 0.06f, cx + bw * 0.42f, cy + bh * 0.06f, fillPaint)
    }

    private fun drawTiao(canvas: Canvas, v: Int, l: Float, t: Float, r: Float, b: Float) {
        val aw = r - l
        val ah = b - t
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        val green = greenCol()
        val red = redCol()
        val blue = blueCol()

        if (v == 1) {
            // Stylized 1条 (幺鸡 / jade-and-crimson sparrow crest)
            val mr = min(aw, ah) * 0.36f
            // Tail feathers
            fillPaint.color = green
            canvas.drawOval(RectF(cx - mr * 0.75f, cy - mr * 0.1f, cx + mr * 0.75f, cy + mr * 1.15f), fillPaint)
            // Body
            fillPaint.color = red
            canvas.drawCircle(cx, cy - mr * 0.15f, mr * 0.56f, fillPaint)
            // Head + eye
            fillPaint.color = green
            canvas.drawCircle(cx, cy - mr * 0.78f, mr * 0.36f, fillPaint)
            fillPaint.color = Palette.GOLD_LIGHT
            canvas.drawCircle(cx + mr * 0.10f, cy - mr * 0.82f, mr * 0.10f, fillPaint)
            // Wing highlight
            fillPaint.color = Palette.GOLD_MAIN
            canvas.drawOval(RectF(cx - mr * 0.32f, cy - mr * 0.25f, cx + mr * 0.32f, cy + mr * 0.35f), fillPaint)
            return
        }

        val stalks: List<Triple<Float, Float, Int>> = when (v) {
            2 -> listOf(Triple(0.5f, 0.26f, green), Triple(0.5f, 0.74f, green))
            3 -> listOf(Triple(0.5f, 0.24f, blue), Triple(0.28f, 0.74f, green), Triple(0.72f, 0.74f, green))
            4 -> listOf(Triple(0.28f, 0.26f, green), Triple(0.72f, 0.26f, blue), Triple(0.28f, 0.74f, blue), Triple(0.72f, 0.74f, green))
            5 -> listOf(
                Triple(0.24f, 0.24f, green), Triple(0.76f, 0.24f, blue),
                Triple(0.50f, 0.50f, red),
                Triple(0.24f, 0.76f, blue), Triple(0.76f, 0.76f, green)
            )
            6 -> listOf(
                Triple(0.22f, 0.25f, green), Triple(0.50f, 0.25f, green), Triple(0.78f, 0.25f, green),
                Triple(0.22f, 0.75f, blue), Triple(0.50f, 0.75f, blue), Triple(0.78f, 0.75f, blue)
            )
            7 -> listOf(
                Triple(0.50f, 0.16f, red),
                Triple(0.22f, 0.50f, green), Triple(0.50f, 0.50f, blue), Triple(0.78f, 0.50f, green),
                Triple(0.22f, 0.84f, green), Triple(0.50f, 0.84f, blue), Triple(0.78f, 0.84f, green)
            )
            8 -> listOf(
                Triple(0.20f, 0.20f, green), Triple(0.50f, 0.20f, green), Triple(0.80f, 0.20f, green),
                Triple(0.35f, 0.50f, blue), Triple(0.65f, 0.50f, blue),
                Triple(0.20f, 0.80f, green), Triple(0.50f, 0.80f, green), Triple(0.80f, 0.80f, green)
            )
            else -> listOf(
                Triple(0.20f, 0.18f, red), Triple(0.50f, 0.18f, blue), Triple(0.80f, 0.18f, green),
                Triple(0.20f, 0.50f, red), Triple(0.50f, 0.50f, blue), Triple(0.80f, 0.50f, green),
                Triple(0.20f, 0.82f, red), Triple(0.50f, 0.82f, blue), Triple(0.80f, 0.82f, green)
            )
        }
        val bw = (aw * if (v >= 6) 0.18f else 0.22f).coerceAtLeast(2.4f)
        val bh = ah * if (v >= 7) 0.26f else 0.36f
        for ((nx, ny, col) in stalks) {
            drawBambooStalk(canvas, l + aw * nx, t + ah * ny, bw, bh, col)
        }
    }
}
