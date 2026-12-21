package dev.homedroid

import android.animation.ValueAnimator
import android.app.AlarmManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextPaint
import android.text.format.DateFormat
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.max

/**
 * The dock: a clock face, vital tiles, and (when [interactive]) tap-to-show controls and the
 * customisation sheet. Shared by [DockActivity] and the [DockDream] screen saver.
 */
class DockScreen(baseCtx: Context, private val interactive: Boolean, private val host: Host) {
    /** The app language (PT-BR by default), not just the phone's: tiles and sheet follow it. */
    val ctx: Context = AppLocale.wrap(baseCtx, Config(baseCtx).language)
    val copy: DockCore.Copy = DockCopy(ctx)
    interface Host {
        fun exit()
        /** Night mode or auto-dim changed: lower the backlight while [low] is true. */
        fun setDim(low: Boolean)
        /** "Screen off" hours with the sleep option: let the system turn the screen off. */
        fun setKeepScreenOn(on: Boolean) {}
        /** Runs [then] once the phone is unlocked (immediately if it isn't locked). */
        fun requestUnlock(then: () -> Unit) = then()
        fun requestNotificationPermission() {}
    }

    val prefs = DockPrefs(ctx)
    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = (v * density).toInt()

    val colors = DockColors()
    private var target = DockColors()
    private val from = DockColors()
    private var colorAnim: ValueAnimator? = null
    private var chromeAnim: ValueAnimator? = null
    private var night = false
    private var display: DockCore.Display? = null
    private var lastTouch = android.os.SystemClock.elapsedRealtime()
    private var slot = 0L

    private val ui = Handler(Looper.getMainLooper())
    private var sampler: ScheduledExecutorService? = null
    @Volatile private var snapshot = DockCore.Snapshot()
    private var running = false
    private var lastMinute = -1

    val root: DockRoot = DockRoot(ctx)
    val clock = ClockView(ctx, colors)
    private val layout = DockLayout(ctx)
    private val tileViews = HashMap<DockCore.Tile, TileView>()
    private var tiles = prefs.tiles
    private val controls = LinearLayout(ctx)
    private val hint = TextView(ctx)
    /** Black cover for "screen off" hours; a tap wakes the dock for a minute. */
    private val blanker = View(ctx)
    private var settings: DockSettings? = null

    init {
        root.setBackgroundColor(colors.bg)
        root.setPadding(dp(20f), dp(20f), dp(20f), dp(20f))
        root.addView(layout, FrameLayout.LayoutParams(-1, -1))
        layout.addView(clock)
        blanker.setBackgroundColor(0xFF000000.toInt())
        blanker.visibility = View.GONE
        blanker.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        root.addView(blanker, FrameLayout.LayoutParams(-1, -1))
        clock.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        clock.isFocusable = interactive
        root.setOnApplyWindowInsetsListener { v, insets ->
            // Stay clear of camera cut-outs; the system bars are hidden anyway.
            val cut = insets.displayCutout
            val p = dp(20f)
            v.setPadding(p + (cut?.safeInsetLeft ?: 0), p + (cut?.safeInsetTop ?: 0), p + (cut?.safeInsetRight ?: 0), p + (cut?.safeInsetBottom ?: 0))
            insets
        }
        clock.state.prompt = "${DockData.host(ctx)}:~$ date"
        clock.state.brand = ctx.getString(R.string.dock_brand)
        if (interactive) buildControls()
        applyPrefs()
        colorAnim?.cancel()
        colors.set(target)
        root.setBackgroundColor(colors.bg)
    }

    // ---- Lifecycle -------------------------------------------------------------------------

    fun start() {
        if (running) return
        running = true
        lastMinute = -1
        tick.run()
        sampler = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "dock-sampler").apply { isDaemon = true } }.also {
            it.scheduleWithFixedDelay({
                val s = runCatching { DockData.sample(ctx, prefs.use24h, copy) }.getOrNull() ?: return@scheduleWithFixedDelay
                snapshot = s
                ui.post { if (running) showData(s) }
            }, 0, SAMPLE_SECONDS, TimeUnit.SECONDS)
        }
        if (interactive && !prefs.hinted) showHint()
        scheduleChromeFade()
    }

    /** A touch: wake from auto-dim or "screen off", show the chrome again. */
    fun touched() {
        lastTouch = android.os.SystemClock.elapsedRealtime()
        if (colors.chrome < 1f) animateChrome(1f, 200)
        scheduleChromeFade()
        if (display?.let { it.blank || it.level < 1f || it.lowLight } == true) updateDisplay()
    }

    private val fadeChrome = Runnable { if (prefs.oledCare && prefs.fadeChrome) animateChrome(0f, 1500) }

    private fun scheduleChromeFade() {
        ui.removeCallbacks(fadeChrome)
        if (running && prefs.oledCare && prefs.fadeChrome) ui.postDelayed(fadeChrome, DockCore.CHROME_FADE_SECONDS * 1000L)
        else if (colors.chrome < 1f) animateChrome(1f, 300)
    }

    private fun animateChrome(to: Float, ms: Long) {
        chromeAnim?.cancel()
        chromeAnim = ValueAnimator.ofFloat(colors.chrome, to).apply {
            duration = ms
            addUpdateListener { colors.chrome = it.animatedValue as Float; invalidateAll() }
            start()
        }
    }

    private fun invalidateAll() {
        clock.invalidate()
        for (i in 1 until layout.childCount) layout.getChildAt(i).invalidate()
    }

    fun stop() {
        running = false
        ui.removeCallbacksAndMessages(null)
        sampler?.shutdownNow(); sampler = null
        // Finish any crossfade now, so the colours never freeze half-way.
        colorAnim?.end()
        chromeAnim?.end()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = Calendar.getInstance()
            val h = now.get(Calendar.HOUR_OF_DAY); val m = now.get(Calendar.MINUTE); val sec = now.get(Calendar.SECOND)
            clock.setTime(h, m, sec, prefs.use24h, prefs.showSeconds)
            val minuteOfDay = h * 60 + m
            if (minuteOfDay != lastMinute) {
                lastMinute = minuteOfDay
                onMinute(now, minuteOfDay)
            }
            // Wake exactly on the next second (or minute) boundary: no drift, no wasted frames.
            val ms = now.get(Calendar.MILLISECOND)
            val delay = if (prefs.showSeconds) 1000L - ms else 60_000L - sec * 1000L - ms
            ui.postDelayed(this, delay.coerceAtLeast(16))
        }
    }

    private fun onMinute(now: Calendar, minuteOfDay: Int) {
        val locale = copy.locale
        clock.state.date = DateFormat.format(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), now).toString()
        clock.state.dateShort = DateFormat.format(DateFormat.getBestDateTimePattern(locale, "EEEd"), now).toString().uppercase(locale)
        clock.contentDescription = "${DockCore.spoken(now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), prefs.use24h)}, ${clock.state.date}"
        clock.relayout()
        val epochMinute = now.timeInMillis / 60_000
        updateDisplay(minuteOfDay)
        swapLayout(if (prefs.oledCare && prefs.layoutSwap) DockCore.swapSlot(epochMinute) else 0L)
        shiftForBurnIn(epochMinute)
    }

    private fun shiftForBurnIn(minute: Long) {
        val (dx, dy) = if (prefs.oledCare && prefs.burnIn) DockCore.burnInOffset(minute, dp(BURN_IN_DP)) else 0 to 0
        layout.animate().translationX(dx.toFloat()).translationY(dy.toFloat()).setDuration(1500).start()
    }

    /** Every [DockCore.SWAP_MINUTES]: fade out, trade the clock's side and rotate the tiles, fade in. */
    private fun swapLayout(newSlot: Long) {
        if (newSlot == slot) return
        slot = newSlot
        layout.animate().alpha(0f).setDuration(500).withEndAction {
            arrangeTiles()
            layout.animate().alpha(1f).setDuration(700).start()
        }.start()
    }

    private fun arrangeTiles() {
        layout.mirrored = DockCore.mirrored(slot)
        layout.removeViews(1, layout.childCount - 1)
        for (t in DockCore.rotate(tiles, slot)) layout.addView(tileViews.getOrPut(t) { TileView(ctx, colors, t) })
        layout.requestLayout()
    }

    /** Applies night mode, dimming, "screen off" and the keep-on flag for the current minute. */
    private fun updateDisplay(minuteOfDay: Int = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }) {
        val idle = (android.os.SystemClock.elapsedRealtime() - lastTouch) / 60_000
        // The screen saver ends on any touch, so "idle" there means "since it started".
        val d = DockCore.display(prefs.care(), minuteOfDay, idle)
        val old = display
        if (d == old) return
        display = d
        night = d.night
        host.setDim(d.lowLight)
        host.setKeepScreenOn(!d.mayTimeout)
        if (old == null || old.night != d.night || old.level != d.level) { target = palette(d.night).dimmed(d.level); animateColors() }
        if (old?.blank != d.blank) {
            blanker.animate().cancel()
            if (d.blank) { blanker.alpha = 0f; blanker.visibility = View.VISIBLE; blanker.animate().alpha(1f).setDuration(1500).start() }
            else blanker.animate().alpha(0f).setDuration(400).withEndAction { blanker.visibility = View.GONE }.start()
        }
    }

    // ---- Preferences and colour ------------------------------------------------------------

    /** Re-reads every setting; called at start and after each change in the sheet. */
    fun applyPrefs() {
        clock.setFace(prefs.face)
        clock.oled = prefs.oledCare
        tiles = prefs.tiles
        if (!(prefs.oledCare && prefs.layoutSwap)) slot = 0L
        arrangeTiles()
        showData(snapshot)
        display = null // re-evaluate night, dimming and screen-off with the new settings
        updateDisplay()
        if (running) {
            lastMinute = -1
            ui.removeCallbacks(tick); tick.run()
        }
        scheduleChromeFade()
        clock.relayout()
    }

    private fun palette(night: Boolean): DockColors {
        if (night) return DockColors.night()
        if (prefs.palette == DockCore.DYNAMIC && Build.VERSION.SDK_INT >= 31) {
            return DockColors.day(ctx.getColor(android.R.color.system_accent1_200), ctx.getColor(android.R.color.system_accent3_300))
        }
        val p = DockCore.palette(prefs.palette)
        return DockColors.day(p.primary, p.secondary)
    }

    private fun animateColors() {
        colorAnim?.cancel()
        from.set(colors)
        colorAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900
            addUpdateListener {
                colors.mix(from, target, it.animatedFraction)
                root.setBackgroundColor(colors.bg)
                invalidateAll()
            }
            start()
        }
    }

    private fun showData(s: DockCore.Snapshot) {
        val st = clock.state
        st.battery = s.battery
        st.charging = s.charging
        st.cpu = if (s.cpuPercent < 0) -1f else (s.cpuPercent / 100).toFloat()
        st.batteryLine = when {
            s.battery < 0 -> ""
            s.charging -> ctx.getString(R.string.dock_battery_charging_line, s.battery)
            else -> "${s.battery}%"
        }
        st.serverLine = DockCore.serverLine(s, copy)
        st.ringLine = listOfNotNull(
            if (s.battery >= 0) ctx.getString(R.string.dock_ring_battery, s.battery) else null,
            if (s.cpuPercent >= 0) ctx.getString(R.string.dock_ring_cpu, s.cpuPercent.toInt()) else null,
        ).joinToString(" · ")
        clock.invalidate()
        for (t in tiles) tileViews[t]?.set(DockCore.tile(t, s, copy))
    }

    // ---- Controls --------------------------------------------------------------------------

    private val hideControls = Runnable { fadeControls(false) }
    private val alwaysShowControls get() = ctx.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun buildControls() {
        controls.orientation = LinearLayout.HORIZONTAL
        controls.alpha = 0f
        controls.visibility = View.GONE
        fun button(kind: Int, label: String, action: () -> Unit) = IconButton(ctx, kind, colors).apply {
            contentDescription = label
            setOnClickListener { action(); scheduleHide() }
            controls.addView(this, LinearLayout.LayoutParams(dp(52f), dp(52f)).apply { marginStart = dp(8f) })
        }
        button(IconButton.MOON, ctx.getString(R.string.dock_night_mode)) {
            prefs.night = if (night) DockCore.NIGHT_OFF else DockCore.NIGHT_ALWAYS
            applyPrefs()
        }
        button(IconButton.TUNE, ctx.getString(R.string.dock_customize)) { openSettings() }
        button(IconButton.CLOSE, ctx.getString(R.string.dock_close)) { host.exit() }
        root.addView(controls, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))

        hint.text = ctx.getString(R.string.dock_hint)
        hint.textSize = 13f
        hint.setTextColor(colors.muted)
        hint.gravity = Gravity.CENTER
        hint.alpha = 0f
        root.addView(hint, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))

        val gestures = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean { touched(); return true }
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean { fadeControls(controls.visibility != View.VISIBLE || controls.alpha < 1f); return true }
            override fun onLongPress(e: MotionEvent) = openSettings()
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                val dy = e2.y - (e1?.y ?: e2.y)
                if (vy > 1200 * density && dy > 96 * density && abs(dy) > abs(e2.x - (e1?.x ?: e2.x))) { host.exit(); return true }
                return false
            }
        })
        root.setOnTouchListener { _, e -> gestures.onTouchEvent(e) }
        root.performClickAction = { fadeControls(true) }
        if (alwaysShowControls) fadeControls(true)
    }

    private fun scheduleHide() {
        ui.removeCallbacks(hideControls)
        if (!alwaysShowControls) ui.postDelayed(hideControls, 5000)
    }

    private fun fadeControls(show: Boolean) {
        controls.animate().cancel()
        if (show) {
            controls.visibility = View.VISIBLE
            controls.animate().alpha(1f).setDuration(220).start()
            scheduleHide()
        } else {
            controls.animate().alpha(0f).setDuration(320).withEndAction { controls.visibility = View.GONE }.start()
        }
    }

    private fun showHint() {
        hint.setTextColor(colors.muted)
        hint.animate().alpha(1f).setStartDelay(600).setDuration(500).withEndAction {
            hint.animate().alpha(0f).setStartDelay(4000).setDuration(800).start()
        }.start()
        prefs.hinted = true
    }

    fun openSettings() {
        if (!interactive) return
        host.requestUnlock {
            fadeControls(false)
            val sheet = settings ?: DockSettings(this, host).also { settings = it }
            sheet.show(root)
        }
    }

    /** Back: closes the sheet if open. Returns true if it handled the press. */
    fun back(): Boolean = settings?.let { if (it.open) { it.hide(); true } else false } ?: false

    val settingsOpen get() = settings?.open == true

    /** After a rotation: re-plan the layout and re-anchor the sheet. */
    fun rotated() {
        layout.requestLayout()
        clock.relayout()
        settings?.let { if (it.open) it.place(root) }
    }

    companion object {
        private const val SAMPLE_SECONDS = 3L
        private const val BURN_IN_DP = 10f
    }
}

/** The dock's root; routes accessibility clicks to the controls. */
class DockRoot(ctx: Context) : FrameLayout(ctx) {
    var performClickAction: (() -> Unit)? = null
    override fun performClick(): Boolean { super.performClick(); performClickAction?.invoke(); return true }
}

/**
 * Places the clock and the tiles. Portrait: a proportioned clock block (brand, time, date)
 * over two wide columns of tiles that fill the rest of the screen — no dead space in the
 * middle and no squeezed third column. Landscape: the clock beside the same two columns.
 * Under OLED care the two blocks trade places every [DockCore.SWAP_MINUTES] minutes.
 */
class DockLayout(ctx: Context) : ViewGroup(ctx) {
    /** OLED care: clock on the right (landscape) or bottom (portrait), tiles on the other side. */
    var mirrored = false
    private val density = ctx.resources.displayMetrics.density
    private val gap = (12 * density).toInt()
    private val rects = ArrayList<IntArray>()

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec); val h = MeasureSpec.getSize(hSpec)
        setMeasuredDimension(w, h)
        plan(w - paddingLeft - paddingRight, h - paddingTop - paddingBottom)
        for (i in 0 until childCount) {
            val r = rects.getOrNull(i) ?: continue
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(r[2] - r[0], MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(r[3] - r[1], MeasureSpec.EXACTLY))
        }
    }

    private fun plan(w: Int, h: Int) {
        rects.clear()
        val n = childCount - 1
        val landscape = w > h
        val (cols, rows) = DockCore.grid(n, landscape)
        if (n <= 0) { rects += intArrayOf(0, 0, w, h); return }
        // Cards never grow past a comfortable height; spare room goes to the clock block.
        val maxCellH = (176 * density).toInt()
        if (landscape) {
            val areaW = min((w * 0.44f).toInt(), (cols * 240 * density).toInt())
            val cellW = (areaW - gap * (cols - 1)) / cols
            val cellH = min((h - gap * (rows - 1)) / rows, maxCellH)
            val top = (h - (cellH * rows + gap * (rows - 1))) / 2
            val clockX = if (mirrored) areaW + gap * 2 else 0
            val tilesX = if (mirrored) 0 else w - areaW
            rects += intArrayOf(clockX, 0, clockX + w - areaW - gap * 2, h)
            for (i in 0 until n) {
                val c = i % cols; val r = i / cols
                val x = tilesX + c * (cellW + gap); val y = top + r * (cellH + gap)
                rects += intArrayOf(x, y, x + cellW, y + cellH)
            }
        } else {
            val cellW = (w - gap * (cols - 1)) / cols
            // The clock block takes about a third of the height; the tiles fill the rest.
            var clockH = (h * 0.32f).toInt()
            val cellH = min((h - clockH - gap * 2 - gap * (rows - 1)) / rows, maxCellH)
            val areaH = cellH * rows + gap * (rows - 1)
            clockH = h - areaH - gap * 2
            val clockY = if (mirrored) areaH + gap * 2 else 0
            val tilesY = if (mirrored) 0 else clockH + gap * 2
            rects += intArrayOf(0, clockY, w, clockY + clockH)
            for (i in 0 until n) {
                val c = i % cols; val r = i / cols
                // A short last row is centred.
                val inRow = if (r == rows - 1) n - r * cols else cols
                val offset = (w - (inRow * cellW + (inRow - 1) * gap)) / 2
                val x = offset + c * (cellW + gap); val y = tilesY + r * (cellH + gap)
                rects += intArrayOf(x, y, x + cellW, y + cellH)
            }
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val rc = rects.getOrNull(i) ?: continue
            getChildAt(i).layout(paddingLeft + rc[0], paddingTop + rc[1], paddingLeft + rc[2], paddingTop + rc[3])
        }
    }
}

/**
 * One vital as a card: a small icon and label on top, the value and its detail anchored to
 * the bottom over an optional progress bar. Text shrinks or wraps to two lines — it is
 * never cut off with an ellipsis. The server card carries the accent, so the server's
 * state is the first thing read wherever OLED rotation puts it. Canvas-drawn.
 */
class TileView(ctx: Context, private val colors: DockColors, private val tile: DockCore.Tile) : View(ctx) {
    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = v * density
    private var data = DockCore.TileText("", "", "", DockCore.Tone.NEUTRAL)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = DockFaces.sans(600); letterSpacing = 0.02f }
    private val value = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = DockFaces.sans(650); fontFeatureSettings = "tnum" }
    private val detail = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = DockFaces.sans(400) }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val rect = RectF()
    private var detailLines: List<String> = emptyList()
    private var pad = 0f; private var radius = 0f; private var dotR = 0f
    private var yLabel = 0f; private var yValue = 0f; private var yDetail = 0f; private var yBar = 0f
    private var labelSize = 0f; private var valueSize = 0f; private var detailSize = 0f

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES }

    fun set(t: DockCore.TileText) {
        if (t == data) return
        data = t
        contentDescription = "${t.label}: ${t.value}, ${t.detail}"
        fitText()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        rect.set(0f, 0f, w.toFloat(), h.toFloat())
        radius = dp(20f)
        pad = dp(16f).coerceAtMost(w * 0.09f)
        dotR = dp(4f)
        bar.strokeWidth = dp(4f)
        icon.strokeWidth = dp(1.8f)
        fitText()
    }

    /** Sizes every line to the card: shrink first, wrap the detail, never ellipsize. */
    private fun fitText() {
        if (width <= 0 || height <= 0) return
        val room = width - pad * 2
        // Label sits beside a 20dp icon, clear of the status dot.
        labelSize = dp(13f)
        label.textSize = labelSize
        val labelRoom = room - dp(28f) - if (toneColor() != 0) dotR * 3 else 0f
        while (label.textSize > dp(10f) && label.measureText(data.label) > labelRoom) label.textSize *= 0.94f
        labelSize = label.textSize
        // Value: one line, shrunk as far as needed (a long IP address still fits whole).
        valueSize = dp(30f).coerceAtMost(height * 0.26f)
        value.textSize = valueSize
        if (value.measureText(data.value) > room && data.value.isNotEmpty())
            value.textSize = (valueSize * room / value.measureText(data.value)).coerceAtLeast(dp(12f))
        valueSize = value.textSize
        // Detail: up to two wrapped lines, shrinking before it would ever need cutting.
        detailSize = dp(14f)
        detailLines = emptyList()
        while (detailSize >= dp(10.5f)) {
            detail.textSize = detailSize
            val wrapped = DockCore.wrap(data.detail, 2) { detail.measureText(it) <= room }
            if (wrapped != null) { detailLines = wrapped; break }
            detailSize *= 0.92f
        }
        if (detailLines.isEmpty() && data.detail.isNotEmpty()) {
            detail.textSize = detailSize
            detailLines = listOf(data.detail)
        }
        // Anchor value + detail + bar to the bottom; the label row stays on top.
        yLabel = pad + labelSize * 0.85f
        yBar = height - pad
        val barRoom = if (data.progress >= 0f) dp(16f) else 0f
        val detailH = detailLines.size * detailSize * 1.3f
        yDetail = yBar - barRoom - detailH + detailSize * 0.85f
        yValue = yDetail - detailSize * 0.85f - dp(6f)
        if (detailLines.isEmpty()) yValue = yBar - barRoom
    }

    private fun toneColor() = when (data.tone) {
        DockCore.Tone.OK -> colors.accent
        DockCore.Tone.WARN -> colors.warn
        DockCore.Tone.BAD -> colors.bad
        DockCore.Tone.NEUTRAL -> 0
    }

    override fun onDraw(canvas: Canvas) {
        // Surfaces, labels and tracks are static "chrome": under OLED care they fade when idle.
        val server = tile == DockCore.Tile.SERVER
        bg.color = colors.faded(if (server) DockCore.blend(colors.accent, colors.surface, 0.16f) else colors.surface)
        canvas.drawRoundRect(rect, radius, radius, bg)
        if (server) {
            border.color = colors.faded(DockCore.blend(colors.accent, colors.bg, 0.55f))
            border.strokeWidth = dp(1.5f)
            val inset = border.strokeWidth / 2
            canvas.drawRoundRect(inset, inset, width - inset, height - inset, radius, radius, border)
        }
        val tone = toneColor()
        icon.color = colors.faded(if (tone != 0) tone else colors.muted)
        drawIcon(canvas, pad, pad - dp(2f), dp(20f))
        label.color = colors.faded(colors.muted)
        label.textSize = labelSize
        canvas.drawText(data.label, pad + dp(28f), yLabel, label)
        if (tone != 0) { bg.color = tone; canvas.drawCircle(width - pad - dotR, yLabel - labelSize * 0.32f, dotR, bg) }
        value.color = colors.ink
        value.textSize = valueSize
        canvas.drawText(data.value, pad, yValue, value)
        detail.color = colors.muted
        detail.textSize = detailSize
        for ((i, line) in detailLines.withIndex())
            canvas.drawText(line, pad, yDetail + i * detailSize * 1.3f, detail)
        if (data.progress >= 0f) {
            val x0 = pad; val x1 = width - pad
            bar.color = colors.faded(colors.track)
            canvas.drawLine(x0, yBar, x1, yBar, bar)
            bar.color = if (tone != 0 && data.tone != DockCore.Tone.OK) tone else colors.accent
            canvas.drawLine(x0, yBar, x0 + (x1 - x0) * data.progress.coerceIn(0.01f, 1f), yBar, bar)
        }
    }

    /** A discreet line icon per tile, drawn in a [s]×[s] box at ([x], [y]). */
    private fun drawIcon(canvas: Canvas, x: Float, y: Float, s: Float) {
        val u = s / 24f
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            canvas.drawLine(x + x1 * u, y + y1 * u, x + x2 * u, y + y2 * u, icon)
        fun box(x1: Float, y1: Float, x2: Float, y2: Float, r: Float = 3f) =
            canvas.drawRoundRect(x + x1 * u, y + y1 * u, x + x2 * u, y + y2 * u, r * u, r * u, icon)
        fun circle(cx: Float, cy: Float, r: Float) = canvas.drawCircle(x + cx * u, y + cy * u, r * u, icon)
        when (tile) {
            DockCore.Tile.SERVER -> { box(3f, 4f, 21f, 10f); box(3f, 14f, 21f, 20f); line(6.5f, 7f, 6.6f, 7f); line(6.5f, 17f, 6.6f, 17f) }
            DockCore.Tile.BATTERY -> {
                box(2f, 8f, 19f, 16f, 2.5f); line(21.5f, 11f, 21.5f, 13f)
                if (data.progress > 0f) {
                    bg.color = icon.color
                    val w = (15f * data.progress.coerceIn(0f, 1f)).coerceAtLeast(1.5f)
                    canvas.drawRoundRect(x + 3.5f * u, y + 9.5f * u, x + (3.5f + w) * u, y + 14.5f * u, 1.5f * u, 1.5f * u, bg)
                }
            }
            DockCore.Tile.CPU -> {
                box(6f, 6f, 18f, 18f); box(10f, 10f, 14f, 14f, 1.5f)
                for (p in floatArrayOf(9f, 12f, 15f)) { line(p, 2.5f, p, 6f); line(p, 18f, p, 21.5f); line(2.5f, p, 6f, p); line(18f, p, 21.5f, p) }
            }
            DockCore.Tile.RAM -> { box(2f, 7f, 22f, 15f, 2f); for (p in floatArrayOf(7f, 11f, 15f, 19f)) line(p, 10f, p, 12f); for (p in floatArrayOf(6f, 12f, 18f)) line(p, 15f, p, 18.5f) }
            DockCore.Tile.STORAGE -> { box(3f, 5f, 21f, 19f, 4f); line(3f, 12f, 21f, 12f) }
            DockCore.Tile.NETWORK -> {
                line(8f, 19f, 8f, 6f); line(4.5f, 9.5f, 8f, 5.5f); line(11.5f, 9.5f, 8f, 5.5f)
                line(16f, 5f, 16f, 18f); line(12.5f, 14.5f, 16f, 18.5f); line(19.5f, 14.5f, 16f, 18.5f)
            }
            DockCore.Tile.UPTIME -> { circle(12f, 12f, 8.5f); line(12f, 7.5f, 12f, 12f); line(12f, 12f, 15.5f, 14f) }
            DockCore.Tile.ADDRESS -> { box(3f, 4.5f, 21f, 16f); line(9f, 20f, 15f, 20f); line(12f, 16f, 12f, 20f) }
            DockCore.Tile.TAILSCALE -> {
                circle(6f, 6f, 2.6f); circle(18f, 9f, 2.6f); circle(9f, 18f, 2.6f)
                line(8.3f, 7f, 15.6f, 8.3f); line(7f, 8.4f, 8.3f, 15.6f); line(11.3f, 16.6f, 16f, 11.2f)
            }
            DockCore.Tile.ALARM -> { circle(12f, 13f, 7.5f); line(12f, 9.5f, 12f, 13f); line(12f, 13f, 15f, 15f); line(5f, 3.5f, 7.5f, 6f); line(19f, 3.5f, 16.5f, 6f) }
            DockCore.Tile.DATE -> { box(3.5f, 5f, 20.5f, 20f); line(3.5f, 10f, 20.5f, 10f); line(8f, 2.5f, 8f, 7f); line(16f, 2.5f, 16f, 7f) }
        }
    }
}

/** Round, line-drawn icon buttons for the dock's controls. */
class IconButton(ctx: Context, private val kind: Int, private val colors: DockColors) : View(ctx) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val moon = Path()

    init { isClickable = true; isFocusable = true }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val s = min(w, h) / 24f
        moon.reset()
        val outer = Path().apply { addCircle(w / 2f, h / 2f, 6.5f * s, Path.Direction.CW) }
        val bite = Path().apply { addCircle(w / 2f + 3.6f * s, h / 2f - 3f * s, 5.4f * s, Path.Direction.CW) }
        moon.op(outer, bite, Path.Op.DIFFERENCE)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val s = min(width, height) / 24f
        fill.color = if (isPressed) colors.track else colors.surface
        canvas.drawCircle(cx, cy, min(cx, cy), fill)
        pen.color = colors.ink; pen.strokeWidth = 1.7f * s; fill.color = colors.ink
        when (kind) {
            CLOSE -> { canvas.drawLine(cx - 4.5f * s, cy - 4.5f * s, cx + 4.5f * s, cy + 4.5f * s, pen); canvas.drawLine(cx + 4.5f * s, cy - 4.5f * s, cx - 4.5f * s, cy + 4.5f * s, pen) }
            TUNE -> for ((i, y) in floatArrayOf(-4.5f, 0f, 4.5f).withIndex()) {
                canvas.drawLine(cx - 6f * s, cy + y * s, cx + 6f * s, cy + y * s, pen)
                val kx = cx + floatArrayOf(-2.5f, 3f, -0.5f)[i] * s
                fill.color = colors.surface; canvas.drawCircle(kx, cy + y * s, 2.2f * s, fill)
                canvas.drawCircle(kx, cy + y * s, 2.2f * s, pen)
            }
            else -> canvas.drawPath(moon, fill)
        }
    }

    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }

    companion object { const val MOON = 0; const val TUNE = 1; const val CLOSE = 2 }
}

/** The tile words, from the string catalogue in the app language. */
class DockCopy(private val ctx: Context) : DockCore.Copy {
    override val locale: Locale = ctx.resources.configuration.locales[0] ?: Locale.getDefault()
    override fun label(t: DockCore.Tile): String = ctx.getString(when (t) {
        DockCore.Tile.SERVER -> R.string.dock_tile_server
        DockCore.Tile.BATTERY -> R.string.dock_tile_battery
        DockCore.Tile.CPU -> R.string.dock_tile_cpu
        DockCore.Tile.RAM -> R.string.dock_tile_memory
        DockCore.Tile.STORAGE -> R.string.dock_tile_storage
        DockCore.Tile.NETWORK -> R.string.dock_tile_network
        DockCore.Tile.UPTIME -> R.string.dock_tile_uptime
        DockCore.Tile.ADDRESS -> R.string.dock_tile_dashboard
        DockCore.Tile.TAILSCALE -> R.string.dock_tile_tailscale
        DockCore.Tile.ALARM -> R.string.dock_tile_alarm
        DockCore.Tile.DATE -> R.string.dock_tile_today
    })
    override fun online() = ctx.getString(R.string.dock_online)
    override fun starting() = ctx.getString(R.string.dock_starting)
    override fun stopped() = ctx.getString(R.string.dock_stopped)
    override fun servicesRunning(running: Int, total: Int) = ctx.getString(R.string.dock_services_running, running, total)
    override fun noServicesOn() = ctx.getString(R.string.dock_no_services_on)
    override fun attention(count: Int) = ctx.resources.getQuantityString(R.plurals.dock_attention, count, count)
    override fun serverStartingDetail() = ctx.getString(R.string.dock_server_starting_detail)
    override fun serverStoppedDetail() = ctx.getString(R.string.dock_server_stopped_detail)
    override fun unavailable() = ctx.getString(R.string.dock_unavailable)
    override fun measuring() = ctx.getString(R.string.dock_measuring)
    override fun batteryFull() = ctx.getString(R.string.dock_battery_full)
    override fun charging() = ctx.getString(R.string.dock_charging)
    override fun onBattery() = ctx.getString(R.string.dock_on_battery)
    override fun withTemperature(text: String, tempC: Int) = ctx.getString(R.string.dock_with_temperature, text, tempC)
    override fun cores(count: Int) = ctx.resources.getQuantityString(R.plurals.dock_cores, count, count)
    override fun memoryDetail(used: String, total: String) = ctx.getString(R.string.dock_memory_detail, used, total)
    override fun storageDetail(total: String) = ctx.getString(R.string.dock_storage_detail, total)
    override fun uptimeDetail() = ctx.getString(R.string.dock_uptime_detail)
    override fun offline() = ctx.getString(R.string.dock_offline)
    override fun noNetwork() = ctx.getString(R.string.dock_no_network)
    override fun port(port: Int) = ctx.getString(R.string.dock_port, port)
    override fun off() = ctx.getString(R.string.dock_off)
    override fun notSetUp() = ctx.getString(R.string.dock_not_set_up)
    override fun connected() = ctx.getString(R.string.dock_connected)
    override fun peersOnline(count: Int) = ctx.resources.getQuantityString(R.plurals.dock_peers_online, count, count)
    override fun signIn() = ctx.getString(R.string.dock_sign_in)
    override fun approvePhone() = ctx.getString(R.string.dock_approve_phone)
    override fun checking() = ctx.getString(R.string.dock_checking)
    override fun serverStopped() = ctx.getString(R.string.dock_server_stopped)
    override fun alarmNone() = ctx.getString(R.string.dock_alarm_none)
    override fun alarmNoneDetail() = ctx.getString(R.string.dock_alarm_none_detail)
    override fun durationDays(days: Long, hours: Long) = ctx.getString(R.string.dock_duration_days, days, hours)
    override fun durationHours(hours: Long, minutes: Long) = ctx.getString(R.string.dock_duration_hours, hours, minutes)
    override fun durationMinutes(minutes: Long) = ctx.getString(R.string.dock_duration_minutes, minutes)
    override fun durationHoursOnly(hours: Long) = ctx.getString(R.string.dock_duration_hours_only, hours)
}

/** Reads the live figures behind the tiles. Slow-ish (files, sockets): call off the main thread. */
object DockData {
    private var tailscaleAt = 0L
    private var tailscale: Pair<String, Int>? = null

    fun host(ctx: Context): String = (Cluster.instance?.name ?: Build.MODEL).lowercase(Locale.ROOT).replace(Regex("[^a-z0-9-]+"), "-").trim('-').ifEmpty { "serverdroid" }

    fun sample(ctx: Context, use24h: Boolean, copy: DockCore.Copy): DockCore.Snapshot {
        val dev = Device(ctx)
        val m = Metrics.sample(ctx)
        val cfg = Config(ctx)
        val daemons = ServerService.supervisor?.daemons.orEmpty()
        val now = System.currentTimeMillis()
        if (cfg.tailscaleEnabled && ServerService.running && now - tailscaleAt > 30_000) {
            tailscaleAt = now
            tailscale = runCatching { Tailscale(Paths(ctx), cfg).status().let { it.optString("state") to it.optInt("peersOnline") } }.getOrNull()
        }
        val alarm = ctx.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime
        val cal = Calendar.getInstance()
        val locale = copy.locale
        var alarmLabel: String? = null; var alarmDetail: String? = null
        if (alarm != null) {
            val a = Calendar.getInstance().apply { timeInMillis = alarm }
            alarmLabel = DockCore.clockLabel(a.get(Calendar.HOUR_OF_DAY) * 60 + a.get(Calendar.MINUTE), use24h)
            val days = a.get(Calendar.DAY_OF_YEAR) - cal.get(Calendar.DAY_OF_YEAR) + if (a.get(Calendar.YEAR) != cal.get(Calendar.YEAR)) cal.getActualMaximum(Calendar.DAY_OF_YEAR) else 0
            val day = when (days) {
                0 -> ctx.getString(R.string.dock_tile_today)
                1 -> ctx.getString(R.string.dock_tomorrow)
                else -> DateFormat.format(DateFormat.getBestDateTimePattern(locale, "EEEE"), a).toString()
            }
            val inMin = ((alarm - now) / 60_000).coerceAtLeast(0)
            // Whole hours once it is an hour away, so the detail stays on one line.
            val away = if (inMin >= 60) copy.durationHoursOnly(inMin / 60) else copy.durationMinutes(inMin)
            alarmDetail = if (inMin < 24 * 60) ctx.getString(R.string.dock_alarm_in, day, away) else day
        }
        return DockCore.Snapshot(
            serverActive = ServerService.active,
            serverRunning = ServerService.running,
            servicesRunning = daemons.count { it.state == Supervisor.State.RUNNING },
            servicesTotal = daemons.size,
            attention = daemons.count { it.state == Supervisor.State.BACKOFF },
            battery = dev.batteryPercent,
            charging = dev.charging,
            batteryTempC = dev.batteryTempC,
            cpuPercent = m.optDouble("cpu", -1.0),
            cores = m.optInt("cores"),
            cpuTempC = m.optDouble("cpuTemp").takeIf { !it.isNaN() },
            ramFreeMb = dev.ramFreeMb, ramTotalMb = dev.ramTotalMb,
            storageFreeMb = dev.storageFreeMb, storageTotalMb = dev.storageTotalMb,
            rxBps = m.optLong("rxBps", -1), txBps = m.optLong("txBps", -1),
            uptimeS = dev.uptimeS,
            ip = dev.ips.firstOrNull(),
            port = cfg.dashboardPort,
            tailscaleEnabled = cfg.tailscaleEnabled,
            tailscaleState = if (!ServerService.running) "Stopped" else tailscale?.first,
            tailscalePeersOnline = tailscale?.second ?: 0,
            alarmLabel = alarmLabel, alarmDetail = alarmDetail,
            dateValue = DateFormat.format(DateFormat.getBestDateTimePattern(locale, "EEEd"), cal).toString(),
            dateDetail = DateFormat.format(DateFormat.getBestDateTimePattern(locale, "MMMMyyyy"), cal).toString(),
        )
    }
}

