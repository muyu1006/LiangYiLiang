package com.example.liangyiliang.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.liangyiliang.R
import com.example.liangyiliang.game.skin.BallSkin
import com.example.liangyiliang.game.skin.BallSkins
import com.example.liangyiliang.game.skin.SkinArt
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** 碰到即失败的机关类型。 */
enum class DeathCause { BLACK_HOLE, FIRE }

/**
 * 平衡球迷宫游戏画布。
 *
 * 物理：倾角映射为重力加速度，球有速度、阻尼、墙体反弹与终点吸附。
 * 机关：致命黑洞（吸附）、周期火焰、可拾取金星、成对传送门。
 * 帧循环只在 [Phase.PLAYING] 运行。
 */
class BalanceBallView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Phase { READY, PLAYING, PAUSED, FINISHED }

    interface Listener {
        fun onWin(timeMs: Long, collisions: Int)
        fun onTick(timeMs: Long, collisions: Int) {}
        fun onImpact(strength: Float) {}
        /** 碰到致命机关。 */
        fun onDeath(cause: DeathCause) {}
        /** 拾取隐藏金星，[amount] 为奖励金币。 */
        fun onPickup(amount: Int) {}
    }

    var listener: Listener? = null

    private var level: GameLevel? = null
    private var phase = Phase.READY

    private var bx = 0f
    private var by = 0f
    private var vx = 0f
    private var vy = 0f
    private var radius = 0f
    private var holeRadius = 0f

    private var tiltX = 0f
    private var tiltY = 0f

    private var elapsedNs = 0L
    private val elapsedMs get() = elapsedNs / 1_000_000L
    private var collisions = 0
    private var lastFrameNs = 0L
    private var impactCooldownMs = 0L
    private var portalCooldownMs = 0L
    private var pulse = 0f

    private val wallRects = ArrayList<RectF>()
    private val blackHoleCircles = ArrayList<GCircle>()
    private val portalGeom = ArrayList<PortalGeom>()
    private val flameGeom = ArrayList<FlameGeom>()
    private val rewardGeom = ArrayList<RewardGeom>()
    private val density = resources.displayMetrics.density

    private data class GCircle(val x: Float, val y: Float, val r: Float, val pull: Float = 0f)
    private data class PortalGeom(val ax: Float, val ay: Float, val ar: Float,
                                  val bx: Float, val by: Float, val br: Float)
    private data class FlameGeom(val flame: Flame, val rect: RectF)
    private data class RewardGeom(val x: Float, val y: Float, val r: Float,
                                  val amount: Int, var picked: Boolean = false)

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val wallFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val wallStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
    }
    private val holeOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val holeInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val holeRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
    }
    private val startRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val fxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val starPath = Path()

    private var skin: BallSkin = BallSkins.classic
    private val trail = ArrayList<TrailDot>()
    private val particles = ArrayList<Particle>()
    private var emitAccumulator = 0f

    private class TrailDot(var x: Float, var y: Float, var life: Float)
    private class Particle(
        var x: Float, var y: Float, var vx: Float, var vy: Float,
        var life: Float, val maxLife: Float, val size: Float, val color: Int
    )

    fun setSkin(skinId: String?) {
        skin = BallSkins.byId(skinId)
        trail.clear()
        particles.clear()
        invalidate()
    }

    fun currentPhase(): Phase = phase

    fun loadLevel(level: GameLevel) {
        this.level = level
        pending = null
        elapsedNs = 0L
        impactCooldownMs = 0L
        collisions = 0
        vx = 0f; vy = 0f
        tiltX = 0f; tiltY = 0f
        portalCooldownMs = 0L
        phase = Phase.READY
        trail.clear()
        particles.clear()
        rebuildGeometry()
        invalidate()
    }

    fun setTilt(x: Float, y: Float) {
        tiltX = x.coerceIn(-45f, 45f)
        tiltY = y.coerceIn(-45f, 45f)
    }

    fun startPlay() {
        if (phase == Phase.FINISHED) return
        phase = Phase.PLAYING
        lastFrameNs = System.nanoTime()
        postInvalidateOnAnimation()
    }

    fun pausePlay() {
        if (phase == Phase.PLAYING) phase = Phase.PAUSED
    }

    fun resumePlay() {
        if (phase == Phase.PAUSED) {
            phase = Phase.PLAYING
            lastFrameNs = System.nanoTime()
            postInvalidateOnAnimation()
        }
    }

    internal data class Snapshot(
        val x: Float, val y: Float, val speedX: Float, val speedY: Float,
        val elapsed: Long, val hits: Int, val impactDelay: Long, val portalDelay: Long,
        val collected: List<Boolean>, val finished: Boolean
    )

    private var pending: Snapshot? = null

    internal fun snapshot(): Snapshot? {
        pending?.let { return it }
        if (width == 0 || height == 0 || phase == Phase.READY) return null
        return Snapshot(bx / width, by / height, vx / width, vy / height,
            elapsedNs, collisions, impactCooldownMs, portalCooldownMs, rewardGeom.map { it.picked },
            phase == Phase.FINISHED)
    }

    internal fun restore(state: Snapshot) {
        phase = if (state.finished) Phase.FINISHED else Phase.PAUSED
        elapsedNs = state.elapsed
        collisions = state.hits
        impactCooldownMs = state.impactDelay
        portalCooldownMs = state.portalDelay
        if (width == 0 || height == 0) {
            pending = state
        } else {
            pending = null
            bx = state.x * width
            by = state.y * height
            vx = state.speedX * width
            vy = state.speedY * height
            rewardGeom.forEachIndexed { i, item -> item.picked = state.collected.getOrNull(i) == true }
        }
        listener?.onTick(elapsedMs, collisions)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val playing = phase == Phase.PLAYING
        val state = pending ?: if (oldw > 0 && oldh > 0 && phase != Phase.READY) {
            Snapshot(bx / oldw, by / oldh, vx / oldw, vy / oldh, elapsedNs, collisions,
                impactCooldownMs, portalCooldownMs, rewardGeom.map { it.picked }, phase == Phase.FINISHED)
        } else null
        rebuildGeometry()
        if (state != null) restore(state)
        if (playing) resumePlay()
    }

    private fun rebuildGeometry() {
        val lv = level ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val shortSide = min(w, h)
        radius = shortSide * 0.030f
        holeRadius = shortSide * lv.hole.rFactor

        wallRects.clear()
        lv.walls.forEach {
            wallRects.add(RectF(it.x * w, it.y * h, (it.x + it.w) * w, (it.y + it.h) * h))
        }

        blackHoleCircles.clear()
        lv.blackHoles.forEach {
            blackHoleCircles.add(GCircle(it.cx * w, it.cy * h, shortSide * it.rFactor, it.pull))
        }

        flameGeom.clear()
        lv.flames.forEach {
            flameGeom.add(
                FlameGeom(it, RectF(it.x * w, it.y * h, (it.x + it.w) * w, (it.y + it.h) * h))
            )
        }

        rewardGeom.clear()
        lv.rewards.forEach {
            rewardGeom.add(
                RewardGeom(it.cx * w, it.cy * h, shortSide * it.rFactor, it.amount)
            )
        }

        portalGeom.clear()
        lv.portals.forEach {
            portalGeom.add(
                PortalGeom(
                    it.ax * w, it.ay * h, shortSide * it.rFactor,
                    it.bx * w, it.by * h, shortSide * it.rFactor
                )
            )
        }

        placeAtStart(lv)
    }

    private fun placeAtStart(lv: GameLevel) {
        bx = lv.start.x * width.toFloat()
        by = lv.start.y * height.toFloat()
    }

    private val toneAccent = intColor(R.color.accent)
    private val toneAmber = intColor(R.color.amber)
    private val toneSurface = intColor(R.color.surface)
    private val toneSurfaceAlt = intColor(R.color.surface_alt)
    private val toneDivider = intColor(R.color.divider)
    private val toneTextPrimary = intColor(R.color.text_primary)
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val lv = level
        val accent = toneAccent
        val amber = toneAmber
        val surface = toneSurface
        val surfaceAlt = toneSurfaceAlt
        val divider = toneDivider
        val textPrimary = toneTextPrimary

        bgPaint.color = surfaceAlt
        canvas.drawRoundRect(0f, 0f, w, h, 18f * density, 18f * density, bgPaint)

        gridPaint.color = divider
        val gap = 28f * density
        var gx = gap
        while (gx < w) {
            var gy = gap
            while (gy < h) {
                canvas.drawCircle(gx, gy, 1.1f * density, gridPaint)
                gy += gap
            }
            gx += gap
        }

        if (lv == null) return
        val now = SystemClock.uptimeMillis()

        // 起点环
        startRingPaint.color = amber
        canvas.drawCircle(lv.start.x * w, lv.start.y * h, radius * 1.25f, startRingPaint)

        // 终点洞
        val hx = lv.hole.cx * w
        val hy = lv.hole.cy * h
        pulse = (pulse + 0.03f) % 1f
        holeRingPaint.color = accent
        holeRingPaint.alpha = (180 * (1f - pulse)).toInt().coerceIn(0, 255)
        canvas.drawCircle(hx, hy, holeRadius * (1f + pulse * 0.45f), holeRingPaint)
        holeOuterPaint.color = darken(textPrimary, 0.35f)
        canvas.drawCircle(hx, hy, holeRadius, holeOuterPaint)
        holeInnerPaint.color = darken(textPrimary, 0.72f)
        canvas.drawCircle(hx, hy, holeRadius * 0.72f, holeInnerPaint)

        // 墙
        wallFillPaint.color = surface
        wallStrokePaint.color = accent
        wallRects.forEach { rect ->
            canvas.drawRoundRect(rect, 6f * density, 6f * density, wallFillPaint)
            canvas.drawRoundRect(rect, 6f * density, 6f * density, wallStrokePaint)
        }

        drawPortals(canvas, now)
        drawBlackHoles(canvas, now)
        drawRewards(canvas, now)
        drawFlames(canvas, now)

        drawTrail(canvas)
        SkinArt.draw(canvas, bx, by, radius, skin, now)
        drawParticles(canvas)

        if (phase == Phase.PLAYING) {
            val frameNow = System.nanoTime()
            advance(frameNow - lastFrameNs)
            lastFrameNs = frameNow
            postInvalidateOnAnimation()
        }
    }

    internal fun advance(deltaNs: Long) {
        if (phase != Phase.PLAYING || width <= 0 || height <= 0) return
        val lv = level ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        val hx = lv.hole.cx * w
        val hy = lv.hole.cy * h
        // 计时保留纳秒余量。把长帧分成小步，防止高速时穿过薄墙和机关。
        var remaining = deltaNs.coerceIn(0L, 250_000_000L)
        val before = elapsedMs
        while (remaining > 0 && phase == Phase.PLAYING) {
            val slice = min(remaining, 8_333_333L)
            val previous = elapsedMs
            elapsedNs += slice
            val delta = elapsedMs - previous
            impactCooldownMs -= delta
            portalCooldownMs -= delta
            val seconds = slice / 1_000_000_000f
            step(seconds, w, h, hx, hy)
            remaining -= slice
        }
        updateFx((elapsedMs - before) * 0.001f)
        if (before / 40 != elapsedMs / 40 || phase == Phase.FINISHED) listener?.onTick(elapsedMs, collisions)
    }

    private fun flameActive(f: Flame): Boolean =
        (elapsedMs + f.phaseMs) % f.periodMs < f.onMs

    private fun step(dt: Float, w: Float, h: Float, holeX: Float, holeY: Float) {
        val accelScale = w * 2.25f
        vx += (tiltX / 30f) * accelScale * dt
        vy += (tiltY / 30f) * accelScale * dt

        val damping = exp(-(if (tiltX == 0f && tiltY == 0f) 4.8f else 3.1f) * dt)
        vx *= damping; vy *= damping

        val maxSpeed = w * 1.25f
        val speed = hypot(vx, vy)
        if (speed > maxSpeed) {
            vx = vx / speed * maxSpeed
            vy = vy / speed * maxSpeed
        }

        bx += vx * dt
        by += vy * dt

        // 终点洞吸附
        val dxh = holeX - bx
        val dyh = holeY - by
        val distHole = hypot(dxh, dyh)
        if (distHole < holeRadius * 1.9f && distHole > 0.001f) {
            val pullBase = min(w, h)
            vx += dxh / distHole * pullBase * 5.2f * dt
            vy += dyh / distHole * pullBase * 5.2f * dt
        }

        // 黑洞吸附
        for (c in blackHoleCircles) {
            val dx = c.x - bx
            val dy = c.y - by
            val d = hypot(dx, dy)
            if (d < c.r * 2.3f && d > 0.001f) {
                vx += dx / d * min(w, h) * c.pull * dt
                vy += dy / d * min(w, h) * c.pull * dt
            }
        }

        // 边界
        if (bx < radius) {
            bx = radius
            bounce(-vx) { vx = -vx * WALL_RESTITUTION }
        } else if (bx > w - radius) {
            bx = w - radius
            bounce(vx) { vx = -vx * WALL_RESTITUTION }
        }
        if (by < radius) {
            by = radius
            bounce(-vy) { vy = -vy * WALL_RESTITUTION }
        } else if (by > h - radius) {
            by = h - radius
            bounce(vy) { vy = -vy * WALL_RESTITUTION }
        }

        for (rect in wallRects) resolveWall(rect)

        // 火焰致命判定
        for (fg in flameGeom) {
            if (flameActive(fg.flame) && circleHitsRect(fg.rect, radius * 0.72f)) {
                die(DeathCause.FIRE)
                return
            }
        }

        // 黑洞核心捕获
        for (c in blackHoleCircles) {
            if (hypot(c.x - bx, c.y - by) < c.r * 0.52f) {
                die(DeathCause.BLACK_HOLE)
                return
            }
        }

        // 终点
        if (hypot(holeX - bx, holeY - by) < holeRadius * 0.76f) {
            phase = Phase.FINISHED
            val finalTime = elapsedMs
            val finalCollisions = collisions
            burst(bx, by, 26, 0xFF35E0CF.toInt())
            listener?.onWin(finalTime, finalCollisions)
            invalidate()
            return
        }

        // 金星拾取
        for (r in rewardGeom) {
            if (!r.picked && hypot(r.x - bx, r.y - by) < radius + r.r * 0.95f) {
                r.picked = true
                burst(r.x, r.y, 18, 0xFFFFD700.toInt())
                val amount = r.amount
                listener?.onPickup(amount)
            }
        }

        // 传送门
        if (portalCooldownMs <= 0L) {
            for (p in portalGeom) {
                if (hypot(p.ax - bx, p.ay - by) < p.ar * 0.72f) {
                    teleportTo(p.bx, p.by, p.ax, p.ay, p.br)
                    break
                } else if (hypot(p.bx - bx, p.by - by) < p.br * 0.72f) {
                    teleportTo(p.ax, p.ay, p.bx, p.by, p.ar)
                    break
                }
            }
        }
    }

    private fun teleportTo(tx: Float, ty: Float, sx: Float, sy: Float, targetR: Float) {
        val speed = hypot(vx, vy)
        var dirX: Float
        var dirY: Float
        if (speed > width * 0.05f) {
            dirX = vx / speed; dirY = vy / speed
        } else {
            val dx = tx - sx; val dy = ty - sy
            val d = hypot(dx, dy).takeIf { it > 0.001f } ?: 1f
            dirX = dx / d; dirY = dy / d
        }
        burst(bx, by, 16, 0xFF00F0FF.toInt())
        bx = tx + dirX * targetR * 1.25f
        by = ty + dirY * targetR * 1.25f
        portalCooldownMs = 900L
        burst(tx, ty, 20, 0xFFFF4FD8.toInt())
        invalidate()
    }

    private fun die(cause: DeathCause) {
        if (phase == Phase.FINISHED) return
        phase = Phase.FINISHED
        burst(bx, by, 30, if (cause == DeathCause.FIRE) 0xFFFF7A18.toInt() else 0xFFB14BFF.toInt())
        listener?.onDeath(cause)
        invalidate()
    }

    private fun circleHitsRect(rect: RectF, hitRadius: Float): Boolean {
        val nx = max(rect.left, min(bx, rect.right))
        val ny = max(rect.top, min(by, rect.bottom))
        return hypot(bx - nx, by - ny) < hitRadius
    }

    private inline fun bounce(impactSpeed: Float, apply: () -> Unit) {
        val impact = impactSpeed.coerceAtLeast(0f)
        apply()
        if (impact > width * 0.18f && impactCooldownMs <= 0L) {
            impactCooldownMs = 120L
            if (impact > width * 0.32f) collisions++
            spawnBurst(impact)
            listener?.onImpact(impact)
        }
    }

    private fun resolveWall(rect: RectF) {
        val nearestX = max(rect.left, min(bx, rect.right))
        val nearestY = max(rect.top, min(by, rect.bottom))
        var dx = bx - nearestX
        var dy = by - nearestY
        val distSq = dx * dx + dy * dy

        if (distSq >= radius * radius) return

        if (distSq > 1e-6f) {
            val dist = kotlin.math.sqrt(distSq)
            val nx = dx / dist
            val ny = dy / dist
            val overlap = radius - dist
            bx += nx * overlap
            by += ny * overlap

            val vn = vx * nx + vy * ny
            if (vn < 0f) {
                bounce(-vn) {
                    vx -= (1f + WALL_RESTITUTION) * vn * nx
                    vy -= (1f + WALL_RESTITUTION) * vn * ny
                }
            }
        } else {
            val left = bx - rect.left
            val right = rect.right - bx
            val top = by - rect.top
            val bottom = rect.bottom - by
            val minPen = min(min(left, right), min(top, bottom))
            when (minPen) {
                left -> { bx = rect.left - radius; if (vx > 0) vx = -vx * WALL_RESTITUTION }
                right -> { bx = rect.right + radius; if (vx < 0) vx = -vx * WALL_RESTITUTION }
                top -> { by = rect.top - radius; if (vy > 0) vy = -vy * WALL_RESTITUTION }
                else -> { by = rect.bottom + radius; if (vy < 0) vy = -vy * WALL_RESTITUTION }
            }
        }
    }

    // ---------- 机关绘制 ----------

    private fun drawBlackHoles(canvas: Canvas, now: Long) {
        blackHoleCircles.forEachIndexed { i, c ->
            val t = now / 1000f + i
            // 危险外晕
            fxPaint.color = 0x66B14BFF.toInt()
            fxPaint.alpha = 70
            canvas.drawCircle(c.x, c.y, c.r * (1.5f + 0.12f * sin(t * 3f)), fxPaint)

            // 旋转吸附螺旋
            strokePaint.color = 0xFFB14BFF.toInt()
            strokePaint.alpha = 200
            strokePaint.strokeWidth = 3f * density
            val rot = t * 220f
            canvas.drawArc(
                c.x - c.r * 1.15f, c.y - c.r * 1.15f,
                c.x + c.r * 1.15f, c.y + c.r * 1.15f,
                rot, 100f, false, strokePaint
            )
            strokePaint.color = 0xFFFF3D6E.toInt()
            canvas.drawArc(
                c.x - c.r * 0.85f, c.y - c.r * 0.85f,
                c.x + c.r * 0.85f, c.y + c.r * 0.85f,
                -rot * 1.4f, 70f, false, strokePaint
            )

            // 核心
            fxPaint.color = 0xFF120726.toInt()
            canvas.drawCircle(c.x, c.y, c.r * 0.62f, fxPaint)
            strokePaint.color = 0xFF2A1450.toInt()
            strokePaint.strokeWidth = 2f * density
            canvas.drawCircle(c.x, c.y, c.r * 0.62f, strokePaint)
        }
    }

    private fun drawFlames(canvas: Canvas, now: Long) {
        flameGeom.forEachIndexed { index, fg ->
            val r = fg.rect
            val active = flameActive(fg.flame)
            // 喷射槽
            fxPaint.color = 0xFF2A2030.toInt()
            canvas.drawRoundRect(r, 6f * density, 6f * density, fxPaint)

            if (active) {
                val flick = 0.85f + 0.15f * sin(now / 45f + index * 2f)
                val fw = r.width()
                val fh = r.height()
                // 外焰
                fxPaint.color = 0xFFFF4D2E.toInt()
                fxPaint.alpha = 235
                canvas.drawRoundRect(
                    r.left, r.top + fh * 0.12f * flick, r.right, r.bottom,
                    8f * density, 8f * density, fxPaint
                )
                // 中焰
                fxPaint.color = 0xFFFF7A18.toInt()
                canvas.drawRoundRect(
                    r.left + fw * 0.14f, r.top + fh * 0.28f * flick,
                    r.right - fw * 0.14f, r.bottom,
                    7f * density, 7f * density, fxPaint)
                // 内焰
                fxPaint.color = 0xFFFFE08A.toInt()
                canvas.drawRoundRect(
                    r.left + fw * 0.30f, r.top + fh * 0.48f,
                    r.right - fw * 0.30f, r.bottom,
                    6f * density, 6f * density, fxPaint)
                // 顶部火苗
                fxPaint.color = 0xFFFFB347.toInt()
                repeat(3) { k ->
                    val fx = r.left + fw * (0.25f + 0.25f * k)
                    val fr = fw * (0.10f + 0.03f * sin(now / 60f + k + index))
                    canvas.drawCircle(fx, r.top + fh * 0.18f, fr, fxPaint)
                }
            } else {
                // 熄灭时的警示灯
                val f = fg.flame
                val untilFire = f.periodMs - (elapsedMs + f.phaseMs) % f.periodMs
                val warn = if (untilFire < 400L) 0xFFFFB347.toInt() else 0xFF35E0CF.toInt()
                fxPaint.color = warn
                canvas.drawCircle(r.centerX(), r.centerY(), r.height() * 0.16f, fxPaint)
            }
        }
    }

    private fun drawRewards(canvas: Canvas, now: Long) {
        rewardGeom.forEachIndexed { i, rw ->
            if (rw.picked) return@forEachIndexed
            val t = now / 1000f + i
            val floatY = sin(t * 2.4f) * rw.r * 0.18f
            val cx = rw.x
            val cy = rw.y + floatY

            fxPaint.color = 0x66FFD700.toInt()
            fxPaint.alpha = 90
            canvas.drawCircle(cx, cy, rw.r * (1.5f + 0.12f * sin(t * 3f)), fxPaint)

            val rot = t * 0.9f
            starPath.reset()
            val outer = rw.r
            val inner = rw.r * 0.45f
            for (k in 0 until 10) {
                val rad = if (k % 2 == 0) outer else inner
                val a = rot + k * Math.PI / 5.0 - Math.PI / 2.0
                val px = cx + (rad * cos(a)).toFloat()
                val py = cy + (rad * sin(a)).toFloat()
                if (k == 0) starPath.moveTo(px, py) else starPath.lineTo(px, py)
            }
            starPath.close()
            fxPaint.color = 0xFFFFD700.toInt()
            canvas.drawPath(starPath, fxPaint)
            strokePaint.color = 0xFFFFF3B0.toInt()
            strokePaint.strokeWidth = 1.6f * density
            canvas.drawPath(starPath, strokePaint)
        }
    }

    private fun drawPortals(canvas: Canvas, now: Long) {
        portalGeom.forEach { p ->
            drawOnePortal(canvas, p.ax, p.ay, p.ar, 0xFF00F0FF.toInt(), now, 0f)
            drawOnePortal(canvas, p.bx, p.by, p.br, 0xFFFF4FD8.toInt(), now, 1.7f)
        }
    }

    private fun drawOnePortal(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int, now: Long, phase: Float) {
        val t = now / 1000f + phase
        fxPaint.color = color
        fxPaint.alpha = 60
        canvas.drawCircle(cx, cy, r * 1.35f, fxPaint)

        fxPaint.color = 0x33101820
        fxPaint.alpha = 70
        canvas.drawCircle(cx, cy, r * 0.92f, fxPaint)

        strokePaint.strokeWidth = 3.5f * density
        strokePaint.color = color
        strokePaint.alpha = 230
        canvas.drawArc(
            cx - r, cy - r, cx + r, cy + r,
            t * 200f, 120f, false, strokePaint
        )
        strokePaint.alpha = 150
        canvas.drawArc(
            cx - r * 0.66f, cy - r * 0.66f, cx + r * 0.66f, cy + r * 0.66f,
            -t * 260f, 90f, false, strokePaint
        )
    }

    // ---------- 粒子 / 拖尾 ----------

    private fun drawTrail(canvas: Canvas) {
        if (trail.isEmpty()) return
        val color = SkinArt.primary(skin, SystemClock.uptimeMillis())
        trail.forEach { dot ->
            val f = dot.life.coerceIn(0f, 1f)
            fxPaint.color = color
            fxPaint.alpha = (120 * f * f).toInt().coerceIn(0, 255)
            canvas.drawCircle(dot.x, dot.y, radius * (0.30f + 0.55f * f), fxPaint)
        }
    }

    private fun drawParticles(canvas: Canvas) {
        if (particles.isEmpty()) return
        particles.forEach { p ->
            val f = (p.life / p.maxLife).coerceIn(0f, 1f)
            fxPaint.color = p.color
            fxPaint.alpha = (220 * f).toInt().coerceIn(0, 255)
            canvas.drawCircle(p.x, p.y, p.size * (0.5f + 0.5f * f), fxPaint)
        }
    }

    private fun updateFx(dt: Float) {
        val trailIt = trail.iterator()
        while (trailIt.hasNext()) {
            val dot = trailIt.next()
            dot.life -= dt * 2.6f
            if (dot.life <= 0f) trailIt.remove()
        }

        val speed = hypot(vx, vy)
        if (speed > width * 0.10f) {
            emitAccumulator += dt
            if (emitAccumulator >= 0.018f) {
                emitAccumulator = 0f
                trail.add(TrailDot(bx, by, 1f))
                if (trail.size > 24) trail.removeAt(0)

                if (skin.effect != com.example.liangyiliang.game.skin.SkinEffect.CLASSIC &&
                    Random.nextFloat() < 0.65f
                ) {
                    val backAngle = atan2(-vy, -vx)
                    val angle = backAngle + (Random.nextFloat() - 0.5f) * 1.1f
                    val sp = width * (0.05f + Random.nextFloat() * 0.12f)
                    val maxLife = 0.30f + Random.nextFloat() * 0.35f
                    particles.add(
                        Particle(
                            bx, by, cos(angle) * sp, sin(angle) * sp,
                            maxLife, maxLife,
                            radius * (0.10f + Random.nextFloat() * 0.14f),
                            SkinArt.primary(skin, SystemClock.uptimeMillis())
                        )
                    )
                }
            }
        }

        val damping = exp(-2.0f * dt)
        val particleIt = particles.iterator()
        while (particleIt.hasNext()) {
            val p = particleIt.next()
            p.life -= dt
            if (p.life <= 0f) {
                particleIt.remove()
                continue
            }
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vx *= damping
            p.vy *= damping
        }
        if (particles.size > 200) particles.subList(0, particles.size - 200).clear()
    }

    private fun spawnBurst(impact: Float) {
        if (impact <= width * 0.18f) return
        val count = (6 + (impact / width * 22f).toInt()).coerceIn(6, 18)
        burst(bx, by, count, SkinArt.primary(skin, SystemClock.uptimeMillis()))
    }

    private fun burst(x: Float, y: Float, count: Int, color: Int) {
        repeat(count) {
            val angle = Random.nextFloat() * 6.2831855f
            val sp = width * (0.10f + Random.nextFloat() * 0.38f)
            val maxLife = 0.30f + Random.nextFloat() * 0.45f
            particles.add(
                Particle(
                    x, y, cos(angle) * sp, sin(angle) * sp,
                    maxLife, maxLife,
                    radius * (0.08f + Random.nextFloat() * 0.16f),
                    color
                )
            )
        }
        if (particles.size > 220) particles.subList(0, particles.size - 220).clear()
    }

    private fun intColor(res: Int): Int = ContextCompat.getColor(context, res)

    private fun darken(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    companion object {
        private const val WALL_RESTITUTION = 0.26f
    }
}
