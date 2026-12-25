package dev.homedroid

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/**
 * The first-run setup assistant: welcome, server name, put it online, choose
 * services, permissions and a summary. Skippable at any point and resumable
 * where it was left ([OnboardingCore] decides whether it may appear at all;
 * existing users never see it unless they reopen it from Settings).
 */
class OnboardingActivity : MobileActivity() {
    private lateinit var cfg: Config
    private val p get() = design.p
    private val ui = Handler(Looper.getMainLooper())
    private val pt get() = resources.configuration.locales[0].language == "pt"

    private var redo = false
    private var step = OnboardingCore.Step.WELCOME

    private lateinit var stepLabel: TextView
    private lateinit var progress: LinearProgress
    private lateinit var content: LinearLayout
    private lateinit var skipButton: UiButton
    private lateinit var backButton: UiButton
    private lateinit var continueButton: UiButton

    // Choices, kept across step rebuilds and (where noted) across process death.
    private var typedName: String? = null
    private var typedKey: String? = null
    private var publishMode = OnlineSetupCore.ServeMode.TAILNET
    private var connectedThisSession = false
    private val selected = mutableSetOf<String>()
    private var candidates: List<OnboardingCore.Candidate> = emptyList()
    private var freeMiB = 0L
    private var catalog: List<AppDef> = emptyList()
    private var installingNames: List<String> = emptyList()

    // Live bits of the current step, refreshed without rebuilding it.
    private var onlineStatus: TextView? = null
    private var onlineLogin: UiButton? = null
    private var onlineLoginUrl: String? = null
    private var awaitingConnect = false
    private var doneOnline: TextView? = null
    private val permissionButtons = mutableMapOf<String, UiButton>()
    private var doneAddress: TextView? = null

    private val onlinePoll = object : Runnable {
        override fun run() {
            if (step != OnboardingCore.Step.ONLINE) return
            refreshOnlineStatus()
            ui.postDelayed(this, 4000)
        }
    }

    private val donePoll = object : Runnable {
        override fun run() {
            if (step != OnboardingCore.Step.DONE) return
            refreshDoneOnline()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Config(this)
        redo = intent.getBooleanExtra(EXTRA_REDO, false)
        step = if (redo) OnboardingCore.Step.WELCOME else OnboardingCore.restore(cfg.onboardingStep)
        // Reflect the real publish state: a redo on a connected phone starts
        // at OFF/TAILNET/FUNNEL as stored, so Continue alone changes nothing.
        // The tailnet-only default is only for a phone that never connected.
        publishMode = OnboardingCore.initialPublishMode(
            cfg.tailscaleEnabled, OnlineSetupCore.serveMode(cfg.tailscaleServe))
        loadCandidates()
        selected += if (cfg.onboardingServicesChosen) cfg.onboardingServices
            else OnboardingCore.preselected(candidates)
        // Rotation/recreation: restore where the user was and what they had
        // typed/chosen but not applied yet (a redo has no persisted step).
        savedInstanceState?.let { saved ->
            saved.getString(STATE_STEP)?.let { step = OnboardingCore.restore(it) }
            typedName = saved.getString(STATE_NAME)
            typedKey = saved.getString(STATE_KEY)
            saved.getString(STATE_PUBLISH)?.let { publishMode = OnlineSetupCore.serveMode(it) }
            if (saved.containsKey(STATE_SELECTED)) {
                selected.clear()
                selected += saved.getStringArrayList(STATE_SELECTED).orEmpty()
            }
            installingNames = saved.getStringArrayList(STATE_INSTALLING).orEmpty()
            connectedThisSession = saved.getBoolean(STATE_CONNECTED)
        }
        buildShell()
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { goBack() }
        }
        showStep(step)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_STEP, OnboardingCore.store(step))
        outState.putString(STATE_NAME, typedName)
        outState.putString(STATE_KEY, typedKey)
        outState.putString(STATE_PUBLISH, OnlineSetupCore.serveValue(publishMode))
        outState.putStringArrayList(STATE_SELECTED, ArrayList(selected))
        outState.putStringArrayList(STATE_INSTALLING, ArrayList(installingNames))
        outState.putBoolean(STATE_CONNECTED, connectedThisSession)
    }

    private fun loadCandidates() {
        val paths = Paths(this)
        val apps = Apps(this, paths)
        catalog = apps.catalog
        val arch = runCatching { Oci.archFor(paths.libDir) }.getOrNull()
        freeMiB = paths.root.usableSpace / (1024L * 1024L)
        candidates = catalog.map { app ->
            OnboardingCore.Candidate(
                id = app.id,
                size = app.size,
                installed = apps.isInstalled(app),
                compatible = StoreCore.check(arch, app.arches, app.size, freeMiB).block == null,
            )
        }
    }

    // ---- Shell ------------------------------------------------------------------------------

    private fun buildShell() {
        design.applyWindow()
        val shell = design.column().apply { setBackgroundColor(p.background) }

        val header = design.row().apply {
            setPadding(design.dp(Space.GUTTER), design.dp(Space.SM), design.dp(Space.SM), 0)
        }
        stepLabel = design.text("", TypeStyle.LabelLarge, p.onSurfaceVariant)
        header.addView(stepLabel, design.lp(0, -2, 1f))
        skipButton = design.button(getString(R.string.onboarding_skip), ButtonKind.Text) { confirmSkip() }
        header.addView(skipButton)
        shell.addView(header)
        progress = LinearProgress(this, p.surfaceHighest, p.primary)
        shell.addView(progress, design.lp(top = Space.XS, start = Space.GUTTER, end = Space.GUTTER))

        content = design.column().apply {
            setPadding(design.dp(Space.GUTTER), design.dp(Space.LG), design.dp(Space.GUTTER), design.dp(Space.XL))
        }
        val canvas = object : FrameLayout(this) {
            override fun onMeasure(widthSpec: Int, heightSpec: Int) {
                content.layoutParams.width = minOf(View.MeasureSpec.getSize(widthSpec), design.dp(640))
                super.onMeasure(widthSpec, heightSpec)
            }
        }.apply { addView(content, FrameLayout.LayoutParams(-1, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)) }
        val scroll = ScrollView(this).apply { isFillViewport = true; clipToPadding = false; addView(canvas) }
        shell.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val footer = design.row().apply {
            setPadding(design.dp(Space.GUTTER), design.dp(Space.SM), design.dp(Space.GUTTER), design.dp(Space.MD))
        }
        backButton = design.button(getString(R.string.common_back), ButtonKind.Text) { goBack() }
        footer.addView(backButton, design.lp(-2, -2, end = Space.SM))
        continueButton = design.button(getString(R.string.onboarding_continue), ButtonKind.Filled, large = true) { advance() }
        footer.addView(continueButton, design.lp(0, -2, 1f))
        shell.addView(footer)

        @Suppress("DEPRECATION")
        shell.setOnApplyWindowInsetsListener { v, insets ->
            val top: Int; val bottom: Int; val left: Int; val right: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout())
                val ime = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
                top = bars.top; left = bars.left; right = bars.right
                bottom = maxOf(bars.bottom, ime)
            } else {
                top = insets.systemWindowInsetTop; left = insets.systemWindowInsetLeft
                right = insets.systemWindowInsetRight; bottom = insets.systemWindowInsetBottom
            }
            v.setPadding(left, top, right, bottom)
            insets
        }
        setContentView(shell)
        shell.requestApplyInsets()
    }

    private fun showStep(next: OnboardingCore.Step) {
        step = next
        if (!redo) cfg.onboardingStep = OnboardingCore.store(step)
        ui.removeCallbacks(onlinePoll); ui.removeCallbacks(donePoll)
        onlineStatus = null; onlineLogin = null; doneAddress = null; doneOnline = null
        awaitingConnect = false
        continueButton.isEnabled = true
        permissionButtons.clear()
        stepLabel.text = getString(R.string.onboarding_step_of,
            OnboardingCore.position(step), OnboardingCore.STEPS.size)
        progress.fraction = OnboardingCore.position(step).toFloat() / OnboardingCore.STEPS.size
        backButton.visibility = if (step == OnboardingCore.Step.WELCOME) View.INVISIBLE else View.VISIBLE
        skipButton.visibility = if (step == OnboardingCore.Step.DONE) View.INVISIBLE else View.VISIBLE
        continueButton.text = getString(
            if (step == OnboardingCore.Step.DONE) R.string.onboarding_start else R.string.onboarding_continue)
        content.removeAllViews()
        when (step) {
            OnboardingCore.Step.WELCOME -> welcomeStep()
            OnboardingCore.Step.NAME -> nameStep()
            OnboardingCore.Step.ONLINE -> onlineStep()
            OnboardingCore.Step.SERVICES -> servicesStep()
            OnboardingCore.Step.PERMISSIONS -> permissionsStep()
            OnboardingCore.Step.DONE -> doneStep()
        }
        if (Motion.enabled()) design.enter(content)
    }

    private fun title(text: String) =
        design.text(text, TypeStyle.HeadlineMedium).apply { isAccessibilityHeading = true }

    private fun body(text: String) =
        design.text(text, TypeStyle.BodyLarge, p.onSurfaceVariant)

    // ---- Steps ------------------------------------------------------------------------------

    private fun welcomeStep() {
        val hero = design.column().apply {
            background = design.shape(Brand.NAVY, Shape.XL - 4)
            setPadding(design.dp(Space.XL), design.dp(Space.XXL), design.dp(Space.XL), design.dp(Space.XL))
        }
        hero.addView(design.iconBadge(Icon.Server, Brand.LIME, Brand.ON_LIME, 56, Shape.LG))
        hero.addView(design.text(getString(R.string.onboarding_welcome_title), TypeStyle.HeadlineMedium, Brand.ON_NAVY)
            .apply { isAccessibilityHeading = true }, design.lp(top = Space.LG))
        hero.addView(design.text(getString(R.string.brand_edition), TypeStyle.LabelLarge, Brand.LIME),
            design.lp(top = Space.XS))
        hero.addView(design.text(getString(R.string.onboarding_welcome_body), TypeStyle.BodyLarge, Brand.ON_NAVY_MUTED),
            design.lp(top = Space.MD))
        content.addView(hero)

        val points = listOf(
            Icon.Apps to R.string.onboarding_welcome_point_services,
            Icon.Globe to R.string.onboarding_welcome_point_online,
            Icon.Settings to R.string.onboarding_welcome_point_change,
        )
        val group = design.group(content)
        (group.layoutParams as LinearLayout.LayoutParams).topMargin = design.dp(Space.MD)
        for ((icon, label) in points)
            group.item(design.listRow(icon, getString(label), null, Trailing.None).view)
    }

    private var nameField: MobileUi.Field? = null

    private fun nameStep() {
        content.addView(title(getString(R.string.onboarding_name_title)))
        content.addView(body(getString(R.string.onboarding_name_body)), design.lp(top = Space.SM))
        val field = design.field(content, getString(R.string.settings_device_name),
            typedName ?: cfg.tailscaleHostname, supporting = getString(R.string.onboarding_name_support))
        nameField = field
        field.edit.addTextChangedListener(watcher { typedName = it; field.error(null) })
    }

    private fun onlineStep() {
        content.addView(title(getString(R.string.onboarding_online_title)))
        content.addView(body(getString(R.string.onboarding_online_body)), design.lp(top = Space.SM))
        if (cfg.tailscaleEnabled)
            content.addView(design.banner(Tone.Success, Icon.Check,
                getString(R.string.onboarding_online_connected), null).view, design.lp(top = Space.MD))

        val key = design.field(content, getString(R.string.settings_auth_key),
            typedKey ?: cfg.tailscaleAuthKey, secret = true,
            supporting = OnlineUi.keySupport(design, typedKey ?: cfg.tailscaleAuthKey))
        key.edit.addTextChangedListener(watcher { typedKey = it })
        val keyRow = design.row()
        keyRow.addView(design.button(getString(R.string.online_get_key), ButtonKind.Outlined, Icon.Key) {
            openUrl(OnlineSetupCore.CONSOLE_KEYS)
        })
        content.addView(keyRow, design.lp(top = Space.MD))

        if (OnboardingCore.showTriState(redo, publishMode)) {
            // Redo (or Funnel already chosen): the full OFF/TAILNET/FUNNEL
            // state, starting at the real one — Funnel is never switched off
            // or downgraded unless the user picks something else here.
            content.addView(design.text(getString(R.string.onboarding_online_publish_title),
                TypeStyle.TitleMedium), design.lp(top = Space.LG))
            content.addView(body(getString(R.string.online_step2_body)), design.lp(top = Space.XS))
            OnlineUi.serveChooser(design, content, publishMode) { publishMode = it }
        } else {
            val publish = design.group(content)
            (publish.layoutParams as LinearLayout.LayoutParams).topMargin = design.dp(Space.LG)
            publish.item(design.switchRow(Icon.Shield, getString(R.string.onboarding_online_publish),
                getString(R.string.onboarding_online_publish_body),
                publishMode == OnlineSetupCore.ServeMode.TAILNET) {
                publishMode = if (it) OnlineSetupCore.ServeMode.TAILNET
                    else OnlineSetupCore.ServeMode.OFF
            }.view)
        }

        content.addView(design.button(getString(R.string.online_connect), ButtonKind.Tonal, Icon.Nodes) {
            requestConnect()
        }, design.lp(top = Space.LG))
        onlineStatus = design.text("", TypeStyle.BodyMedium, p.onSurfaceVariant)
            .apply { visibility = View.GONE }
        content.addView(onlineStatus, design.lp(top = Space.MD))
        onlineLogin = design.button(getString(R.string.online_login_link), ButtonKind.Text, Icon.OpenExternal) {
            onlineLoginUrl?.let { openUrl(it) }
        }.apply { visibility = View.GONE }
        content.addView(onlineLogin, design.lp(top = Space.SM))
        if (cfg.tailscaleEnabled) ui.post(onlinePoll)
    }

    /** Public exposure (Funnel) is explicit: confirm before applying it, then connect. */
    private fun requestConnect() {
        if (OnlineSetupCore.needsFunnelConfirm(publishMode, OnlineSetupCore.serveMode(cfg.tailscaleServe))) {
            design.confirm(getString(R.string.online_funnel_confirm_title), getString(R.string.online_funnel_confirm_body),
                getString(R.string.online_funnel_confirm_action), destructive = true) { connectOnline() }
        } else connectOnline()
    }

    /** Re-enables Continue once tailscaled answered (or after a wait), so the result was visible first. */
    private fun settleConnect() {
        if (!awaitingConnect) return
        awaitingConnect = false
        continueButton.isEnabled = true
    }

    /** Applies name/key/publish choices and brings Tailscale up, like Settings → Put it online. */
    private fun connectOnline() {
        cfg.tailscaleAuthKey = (typedKey ?: cfg.tailscaleAuthKey).trim()
        cfg.tailscaleEnabled = true
        cfg.tailscaleServe = OnlineSetupCore.serveValue(publishMode)
        if (ServerService.active) ServerService.restart(this) else ServerService.start(this)
        connectedThisSession = true
        awaitingConnect = true
        continueButton.isEnabled = false
        onlineStatus?.apply {
            text = getString(R.string.onboarding_connecting); visibility = View.VISIBLE
        }
        ui.removeCallbacks(onlinePoll); ui.postDelayed(onlinePoll, 1500)
        ui.postDelayed({ settleConnect() }, CONNECT_WAIT_MS)
    }

    private fun refreshOnlineStatus() {
        if (!cfg.tailscaleEnabled) return
        Thread({
            val status = runCatching { Tailscale(Paths(applicationContext), cfg).status() }.getOrNull()
            ui.post {
                val label = onlineStatus ?: return@post
                if (status == null) {
                    label.text = getString(if (awaitingConnect) R.string.onboarding_connecting else R.string.online_status_waiting)
                    label.visibility = View.VISIBLE
                    return@post
                }
                val state = status.optString("state")
                if (awaitingConnect && OnboardingCore.onlineSettled(true, state)) settleConnect()
                val running = state == "Running"
                val dns = status.optString("dnsName")
                val ips = status.optJSONArray("ips")
                    ?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }.orEmpty()
                val addresses = OnlineSetupCore.addresses(
                    dns, ips, OnlineSetupCore.serveMode(cfg.tailscaleServe), running)
                onlineLoginUrl = status.optString("authUrl").ifEmpty { null }
                label.text = when {
                    running -> getString(R.string.online_status_connected,
                        dns.ifEmpty { cfg.tailscaleHostname }, status.optInt("peersOnline")) +
                        addresses.firstOrNull()?.let { "\n$it" }.orEmpty()
                    OnlineSetupCore.needsLogin(state) -> getString(R.string.online_status_login)
                    else -> getString(if (awaitingConnect) R.string.onboarding_connecting else R.string.online_status_waiting)
                }
                label.visibility = View.VISIBLE
                onlineLogin?.visibility =
                    if (onlineLoginUrl != null && !running) View.VISIBLE else View.GONE
            }
        }, "onboarding-tailscale").start()
    }

    private fun servicesStep() {
        content.addView(title(getString(R.string.onboarding_services_title)))
        content.addView(body(getString(R.string.onboarding_services_body)), design.lp(top = Space.SM))
        val total = design.text("", TypeStyle.LabelLarge, p.primary)
        content.addView(total, design.lp(top = Space.MD, start = 4))
        val spaceWarn = design.text("", TypeStyle.BodyMedium, p.error)
            .apply { visibility = View.GONE }
        content.addView(spaceWarn, design.lp(top = Space.XS, start = 4))
        fun refreshTotal() {
            total.text = if (selected.isEmpty()) getString(R.string.onboarding_services_none)
                else getString(R.string.onboarding_services_total, selected.size.toString(),
                    OnboardingCore.totalMiB(selected, candidates).toInt())
            // Each service fits on its own; the selection together may not.
            val exceeds = OnboardingCore.exceedsFreeSpace(selected, candidates, freeMiB)
            spaceWarn.visibility = if (exceeds) View.VISIBLE else View.GONE
            if (exceeds) spaceWarn.text = getString(R.string.onboarding_services_space_warn,
                OnboardingCore.installMiB(selected, candidates).toInt(), freeMiB.toInt())
        }
        val group = design.group(content)
        (group.layoutParams as LinearLayout.LayoutParams).topMargin = design.dp(Space.SM)
        val byId = catalog.associateBy { it.id }
        for (candidate in OnboardingCore.ordered(candidates)) {
            val app = byId[candidate.id] ?: continue
            group.item(serviceRow(app, candidate) { refreshTotal() })
        }
        refreshTotal()
    }

    private fun serviceRow(app: AppDef, candidate: OnboardingCore.Candidate, changed: () -> Unit): View {
        val entry = StoreCore.entry(app.id)
        val description = StoreCore.firstSentence(entry?.description(pt) ?: app.description)
        val meta = listOfNotNull(
            entry?.category(pt),
            when {
                candidate.installed -> getString(R.string.onboarding_services_installed)
                !candidate.compatible -> getString(R.string.onboarding_services_unavailable)
                OnboardingCore.isHeavy(app.size) -> getString(R.string.onboarding_services_heavy, app.size)
                else -> app.size
            },
        ).joinToString(" · ")

        val row = design.row().apply {
            gravity = Gravity.TOP
            setPadding(design.dp(Space.MD), design.dp(Space.MD), design.dp(Space.MD), design.dp(Space.MD))
        }
        val check = CheckBox(this).apply {
            isChecked = candidate.id in selected
            isEnabled = !candidate.installed && candidate.compatible
            buttonTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(p.primary, p.onSurfaceVariant))
            contentDescription = app.name
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(check, design.lp(-2, -2, end = Space.SM))
        val words = design.column()
        val head = design.row()
        head.addView(design.text(app.name, TypeStyle.TitleSmall), design.lp(0, -2, 1f))
        if (OnboardingCore.isSuggested(app.id) && !candidate.installed) {
            val badge = design.text(getString(R.string.onboarding_services_suggested),
                TypeStyle.LabelSmall, Brand.ON_LIME).apply {
                background = design.shape(Brand.LIME, Shape.FULL)
                setPadding(design.dp(Space.SM), design.dp(2), design.dp(Space.SM), design.dp(2))
            }
            head.addView(badge, design.lp(-2, -2, start = Space.SM))
        }
        words.addView(head)
        words.addView(design.text(description, TypeStyle.BodyMedium, p.onSurfaceVariant), design.lp(top = 2))
        words.addView(design.text(meta, TypeStyle.BodySmall,
            if (OnboardingCore.isHeavy(app.size) && !candidate.installed) p.warning else p.onSurfaceVariant),
            design.lp(top = 2))
        row.addView(words, design.lp(0, -2, 1f))
        if (candidate.installed || !candidate.compatible) row.alpha = 0.55f
        else {
            row.isClickable = true; row.isFocusable = true
            design.role(row, "android.widget.CheckBox", check.isChecked)
            row.setOnClickListener {
                check.isChecked = !check.isChecked
                if (check.isChecked) selected += candidate.id else selected -= candidate.id
                cfg.onboardingServices = selected
                row.setTag(R.id.checked_state, check.isChecked)
                design.haptic(row, if (check.isChecked) Haptic.ToggleOn else Haptic.ToggleOff)
                changed()
            }
        }
        return row
    }

    private fun permissionsStep() {
        // Notifications are explained here; the main screen only asks when
        // the user skipped before ever reaching this step.
        cfg.onboardingPermissionsSeen = true
        content.addView(title(getString(R.string.onboarding_permissions_title)))
        content.addView(body(getString(R.string.onboarding_permissions_body)), design.lp(top = Space.SM))
        val group = design.group(content)
        (group.layoutParams as LinearLayout.LayoutParams).topMargin = design.dp(Space.MD)
        group.item(permissionRow("notifications", Icon.Bell,
            R.string.onboarding_perm_notifications, R.string.onboarding_perm_notifications_body) {
            if (Build.VERSION.SDK_INT >= 33)
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        })
        group.item(permissionRow("battery", Icon.Bolt,
            R.string.onboarding_perm_battery, R.string.onboarding_perm_battery_body) {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName"))
            try { startActivity(intent) } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        })
        // Shared storage only when a chosen/installed service keeps bulk files.
        val needsStorage = catalog.any { app ->
            app.storagePath != null && (app.id in selected ||
                candidates.firstOrNull { it.id == app.id }?.installed == true)
        }
        if (needsStorage) group.item(permissionRow("storage", Icon.Folder,
            R.string.onboarding_perm_storage, R.string.onboarding_perm_storage_body) {
            Storage.requestAccess(this)
        })
        refreshPermissions()
    }

    private fun permissionRow(id: String, icon: Icon, titleRes: Int, bodyRes: Int, action: () -> Unit): View {
        val row = design.listRow(icon, getString(titleRes), getString(bodyRes), Trailing.None)
        val button = design.button(getString(R.string.onboarding_perm_allow), ButtonKind.Tonal, compact = true) { action() }
        permissionButtons[id] = button
        row.end.addView(button, design.lp(-2, -2, start = Space.SM))
        return row.view
    }

    private fun permissionAllowed(id: String): Boolean = when (id) {
        "notifications" -> Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        "battery" -> getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        "storage" -> Storage.hasAccess(this)
        else -> false
    }

    private fun refreshPermissions() {
        for ((id, button) in permissionButtons) {
            val allowed = permissionAllowed(id)
            button.text = getString(
                if (allowed) R.string.onboarding_perm_allowed else R.string.onboarding_perm_allow)
            button.isEnabled = !allowed
        }
    }

    private fun doneStep() {
        if (installingNames.isEmpty() &&
            OnboardingCore.toInstall(selected, candidates).isNotEmpty()) startInstalls()
        content.addView(title(getString(R.string.onboarding_done_title)))
        content.addView(body(getString(R.string.onboarding_done_body)), design.lp(top = Space.SM))

        val card = design.card(padding = Space.LG)
        (card.layoutParams as LinearLayout.LayoutParams).topMargin = design.dp(Space.MD)
        card.addView(design.text(getString(R.string.onboarding_done_name), TypeStyle.LabelLarge, p.onSurfaceVariant))
        card.addView(design.text(cfg.tailscaleHostname, TypeStyle.TitleMedium), design.lp(top = 2))
        card.addView(design.text(getString(R.string.onboarding_done_panel), TypeStyle.LabelLarge, p.onSurfaceVariant),
            design.lp(top = Space.LG))
        doneAddress = design.text(panelAddress() ?: getString(R.string.onboarding_done_panel_wifi),
            TypeStyle.BodyLarge).apply { setTextIsSelectable(true) }
        card.addView(doneAddress, design.lp(top = 2))
        content.addView(card)

        doneOnline = body(getString(onlineSummaryRes(OnboardingCore.onlineSummary(
            cfg.tailscaleEnabled, OnlineSetupCore.serveMode(cfg.tailscaleServe)))))
        content.addView(doneOnline, design.lp(top = Space.MD))
        onlineLogin = design.button(getString(R.string.online_login_link), ButtonKind.Tonal, Icon.OpenExternal) {
            onlineLoginUrl?.let { openUrl(it) }
        }.apply { visibility = View.GONE }
        content.addView(onlineLogin, design.lp(top = Space.SM))
        refreshDoneOnline()
        val toInstall = OnboardingCore.toInstall(selected, candidates)
        val names = installingNames.ifEmpty {
            catalog.filter { it.id in toInstall }.map { it.name }
        }
        val chosen = catalog.filter { it.id in selected }.map { it.name }
        content.addView(body(when {
            names.isNotEmpty() -> getString(R.string.onboarding_done_services, names.joinToString())
            chosen.isNotEmpty() -> getString(R.string.onboarding_done_services_ready, chosen.joinToString())
            else -> getString(R.string.onboarding_done_services_none)
        }), design.lp(top = Space.SM))
    }

    private fun onlineSummaryRes(summary: OnboardingCore.OnlineSummary) = when (summary) {
        OnboardingCore.OnlineSummary.OFF -> R.string.onboarding_done_online_off
        OnboardingCore.OnlineSummary.NEEDS_LOGIN -> R.string.onboarding_done_online_login
        OnboardingCore.OnlineSummary.UNPUBLISHED -> R.string.onboarding_done_online_unpublished
        OnboardingCore.OnlineSummary.TAILNET -> R.string.onboarding_done_online_on
        OnboardingCore.OnlineSummary.FUNNEL -> R.string.onboarding_done_online_funnel
    }

    /** The summary claims only what tailscaled reports: a missing login shows up with its link. */
    private fun refreshDoneOnline() {
        if (!cfg.tailscaleEnabled) return
        Thread({
            val status = runCatching { Tailscale(Paths(applicationContext), cfg).status() }.getOrNull()
            ui.post {
                val label = doneOnline ?: return@post
                if (step != OnboardingCore.Step.DONE || status == null) return@post
                val state = status.optString("state")
                onlineLoginUrl = status.optString("authUrl").ifEmpty { null }
                label.text = getString(onlineSummaryRes(OnboardingCore.onlineSummary(
                    true, OnlineSetupCore.serveMode(cfg.tailscaleServe), state)))
                val login = OnlineSetupCore.needsLogin(state)
                onlineLogin?.visibility = if (login && onlineLoginUrl != null) View.VISIBLE else View.GONE
                ui.removeCallbacks(donePoll)
                if (state != "Running") ui.postDelayed(donePoll, 4000)
            }
        }, "onboarding-done-tailscale").start()
    }

    private fun panelAddress(): String? =
        Device.localIps().firstOrNull()?.let { "http://$it:${cfg.dashboardPort}" }

    // ---- Navigation -------------------------------------------------------------------------

    private fun advance() {
        when (step) {
            OnboardingCore.Step.NAME -> {
                val field = nameField
                val name = OnboardingCore.normalizeName(field?.value ?: cfg.tailscaleHostname)
                if (name == null) {
                    field?.error(getString(R.string.settings_hostname_error)); return
                }
                if (name != cfg.tailscaleHostname) {
                    cfg.tailscaleHostname = name
                    if (cfg.tailscaleEnabled && ServerService.active) ServerService.restart(this)
                }
                typedName = name
            }
            OnboardingCore.Step.ONLINE -> {
                if (awaitingConnect) return
                // A pasted key (or a first connect) applies on the way through,
                // so Continue never silently drops what the user typed.
                val keyTyped = (typedKey ?: "").trim().isNotEmpty() &&
                    (typedKey ?: "").trim() != cfg.tailscaleAuthKey
                val publishChanged = OnboardingCore.publishChanged(
                    cfg.tailscaleEnabled, publishMode,
                    OnlineSetupCore.serveMode(cfg.tailscaleServe))
                if (keyTyped || publishChanged) {
                    // Stay on the step: the status and login link must be seen before leaving.
                    requestConnect()
                    return
                }
            }
            OnboardingCore.Step.SERVICES -> startInstalls()
            OnboardingCore.Step.DONE -> { finishAssistant(); return }
            else -> {}
        }
        showStep(OnboardingCore.next(step))
    }

    /** Queues the chosen services on the installer's background queue; never blocks the assistant. */
    private fun startInstalls() {
        cfg.onboardingServices = selected
        val ids = OnboardingCore.toInstall(selected, candidates)
        installingNames = catalog.filter { it.id in ids }.map { it.name }
        for (app in catalog.filter { it.id in ids }) ServerService.install(this, app)
        if (ids.isNotEmpty()) loadCandidates()
    }

    private fun goBack() {
        if (step == OnboardingCore.Step.WELCOME) {
            // Leaving without skipping: a fresh install resumes next launch;
            // a redo just returns to Settings.
            if (redo) cfg.onboardingStep = null
            finish()
            return
        }
        showStep(OnboardingCore.previous(step))
    }

    // API 33+ uses OnBackInvokedDispatcher above; this callback supports older Android.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Deprecated("Legacy back callback for API 28-32")
    override fun onBackPressed() { goBack() }

    private fun confirmSkip() {
        design.confirm(getString(R.string.onboarding_skip_confirm_title), getString(R.string.onboarding_skip_confirm_body),
            getString(R.string.onboarding_skip)) { skip() }
    }

    private fun skip() {
        cfg.onboardingDone = true
        cfg.onboardingStep = null
        leave()
    }

    private fun finishAssistant() {
        cfg.onboardingDone = true
        cfg.onboardingStep = null
        if (!ServerService.active) ServerService.start(this)
        leave()
    }

    private fun leave() {
        if (!redo) startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    override fun onResumeUnlocked() {
        if (step == OnboardingCore.Step.PERMISSIONS) refreshPermissions()
        if (step == OnboardingCore.Step.DONE) {
            doneAddress?.text = panelAddress() ?: getString(R.string.onboarding_done_panel_wifi)
            refreshDoneOnline()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NOTIFICATIONS || requestCode == Storage.REQUEST_CODE)
            refreshPermissions()
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { design.snackbar(url) }
    }

    private fun watcher(changed: (String) -> Unit) = object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { changed(s?.toString().orEmpty()) }
        override fun afterTextChanged(s: android.text.Editable?) {}
    }

    companion object {
        const val EXTRA_REDO = "redo"
        private const val CONNECT_WAIT_MS = 20_000L
        private const val REQUEST_NOTIFICATIONS = 91
        private const val STATE_STEP = "onboarding_state_step"
        private const val STATE_NAME = "onboarding_state_name"
        private const val STATE_KEY = "onboarding_state_key"
        private const val STATE_PUBLISH = "onboarding_state_publish"
        private const val STATE_SELECTED = "onboarding_state_selected"
        private const val STATE_INSTALLING = "onboarding_state_installing"
        private const val STATE_CONNECTED = "onboarding_state_connected"

        /**
         * Whether a launch of the main screen should detour into the assistant.
         * Signals are read without writing, so an existing user simply never
         * matches — nothing is marked on their behalf.
         */
        fun shouldShow(ctx: android.content.Context): Boolean {
            val cfg = Config(ctx)
            val paths = Paths(ctx)
            val info = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull()
            val decision = OnboardingCore.decide(OnboardingCore.Signals(
                done = cfg.onboardingDone,
                savedStep = cfg.onboardingStep,
                updatedOverInstall = info != null && info.firstInstallTime != info.lastUpdateTime,
                hasPriorConfig = cfg.hasPriorConfig(),
                hasInstalledApps = File(paths.root, "apps").listFiles()?.isNotEmpty() == true,
                hasAlpine = File(paths.root, "alpine/etc/alpine-release").exists(),
            ))
            return decision == OnboardingCore.Decision.SHOW ||
                decision == OnboardingCore.Decision.RESUME
        }
    }
}
