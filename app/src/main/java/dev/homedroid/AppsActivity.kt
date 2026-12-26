package dev.homedroid

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File

/** The app library: install, open, update and remove apps that run inside Alpine. */
class AppsActivity : MobileActivity() {
    private lateinit var apps: Apps
    private lateinit var alpine: Alpine
    private lateinit var cfg: Config
    private val p get() = design.p

    // A location picked before storage access was granted, applied once it is.
    private var pending: Pair<AppDef, File>? = null
    private val cards = mutableListOf<Card>()
    private var filter = 0
    private var query = ""
    private val pt get() = resources.configuration.locales[0].language == "pt"
    private fun tr(br: String, en: String) = if (pt) br else en
    private var subtitle: TextView? = null
    private lateinit var job: MobileUi.Banner
    private lateinit var jobProgress: LinearProgress
    private lateinit var updateAllBanner: MobileUi.Banner
    private lateinit var emptyInstalled: View
    private var errorSeen: String? = null

    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { refresh(); ui.postDelayed(this, 1000) }
    }

    companion object {
        private const val CLEAR_TEXT =
            "Its settings, accounts and database are deleted and it starts like a fresh install."
        private val ERROR = Regex("error|exception|fatal|failed|insufficient|denied", RegexOption.IGNORE_CASE)
    }

    private class Card(
        val app: AppDef,
        val view: LinearLayout,
        val pill: MobileUi.Pill,
        val updated: MobileUi.Pill,
        val notice: TextView,
        val progress: LinearProgress,
        val storageRow: View?,
        val storage: TextView?,
        val install: UiButton,
        val open: UiButton,
        val turnOn: UiButton,
        val update: UiButton,
        val manage: UiButton,
        var updateVisualKey: String = "",
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val paths = Paths(this)
        apps = Apps(this, paths)
        alpine = Alpine(this, paths)
        cfg = Config(this)

        val page = design.page(AppsActivity::class.java, getString(R.string.store_title), " ")
        subtitle = page.findViewWithTag("subtitle")
        design.topAction(Icon.Refresh, tr("Verificar atualizações", "Check for updates")) { checkUpdates() }
        design.topAction(Icon.Logs, tr("Histórico de operações", "Installation activity")) { activitySheet() }

        job = design.banner(Tone.Primary, Icon.Download, "", "", tr("Ver atividade", "View activity")) {
            val failedApp = if (!Jobs.running && Jobs.error != null)
                apps.catalog.firstOrNull { Jobs.title?.endsWith(it.name) == true && apps.isInstalled(it) } else null
            if (failedApp != null) {
                // Visible retry: a failed update is one tap from trying again,
                // never a reason to uninstall.
                errorSeen = Jobs.error
                ServerService.update(this, failedApp)
                design.snackbar(tr("Atualizando ${failedApp.name}…", "Updating ${failedApp.name}…"))
                refresh()
            } else { errorSeen = Jobs.error; activitySheet() }
        }
        jobProgress = LinearProgress(this, p.alpha(p.onPrimaryContainer, 0.2f), p.onPrimaryContainer)
        job.view.addView(jobProgress, 1, design.lp(top = Space.MD, bottom = Space.XS))
        job.view.visibility = View.GONE
        page.addView(job.view)

        updateAllBanner = design.banner(Tone.Primary, Icon.Download, "", "", tr("Atualizar todos", "Update all")) { confirmUpdateAll() }
        updateAllBanner.view.visibility = View.GONE
        page.addView(updateAllBanner.view)

        val modules = design.group(page)
        modules.item(design.listRow(Icon.Tune, tr("Módulos e conexões", "Modules & connections"), tr("SSH, hospedagem, túneis, câmera e IA", "SSH, web hosting, tunnels, camera and AI")) {
            DashboardActivity.open(this, "modules")
        }.view)

        val search = design.field(page, tr("Pesquisar serviços", "Search services"), "", hint = tr("Nome ou categoria", "Name or category"))
        search.edit.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { query = s?.toString().orEmpty(); refresh() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        val seg = design.segmented(if (pt) listOf("Todos", "Instalados", "Disponíveis") else listOf("All", "Installed", "Available"), 0) { filter = it; refresh() }
        page.addView(seg.view, design.lp(bottom = Space.MD))
        emptyInstalled = design.state(Icon.Apps, tr("Nenhum app instalado", "No apps installed yet"), tr("Escolha um serviço na loja.", "Choose a service in the store."),
            tr("Mostrar todos", "Show all apps")) { seg.select(0, notify = true) }
        page.addView(emptyInstalled)
        apps.catalog.forEachIndexed { i, app -> page.addView(card(app, i)) }
        if (savedInstanceState == null) design.enter(page)
    }

    override fun onResumeUnlocked() {
        applyPendingIfAllowed()
        AppUpdates.maybeCheckAsync(this, force = false)
        ui.removeCallbacks(tick); ui.post(tick)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        if (requestCode == Storage.REQUEST_CODE) applyPendingIfAllowed()
    }

    override fun onPause() {
        ui.removeCallbacks(tick)
        super.onPause()
    }

    private fun card(app: AppDef, index: Int): View {
        val box = design.card(padding = Space.MD)
        val head = design.row().apply { gravity = Gravity.TOP }
        val (bg, fg) = when (index % 3) {
            0 -> p.primaryContainer to p.onPrimaryContainer
            1 -> p.secondaryContainer to p.onSecondaryContainer
            else -> p.tertiaryContainer to p.onTertiaryContainer
        }
        head.addView(FrameLayout(this).apply {
            background = design.shape(bg, Shape.MD + 2)
            addView(design.text(app.name.take(1).uppercase(), TypeStyle.TitleLarge, fg).apply { gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(-1, -1))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, design.lp(design.dp(40), design.dp(40), end = Space.SM))
        val words = design.column()
        words.addView(design.text(app.name, TypeStyle.TitleMedium).apply { isAccessibilityHeading = true })
        val category = StoreCore.entry(app.id)?.category(pt)
        words.addView(design.text(listOfNotNull(category, app.size).joinToString(" · "),
            TypeStyle.BodySmall, p.onSurfaceVariant), design.lp(top = 2))
        head.addView(words, design.lp(0, -2, 1f))
        val pill = design.pill()
        val updated = design.pill().apply { set(tr("Atualizado", "Up to date"), Tone.Success) }
        updated.view.visibility = View.GONE
        val pills = design.column().apply { gravity = Gravity.END }
        pills.addView(pill.view)
        pills.addView(updated.view, design.lp(-2, -2, top = Space.XS))
        head.addView(pills, design.lp(-2, -2, start = Space.SM))
        box.addView(head)

        val entry = StoreCore.entry(app.id)
        val description = entry?.description(pt) ?: app.description
        box.addView(design.text(StoreCore.firstSentence(description), TypeStyle.BodyMedium, p.onSurfaceVariant),
            design.lp(top = Space.SM))
        ModuleResources.of(this, app.id)?.let { resources ->
            box.addView(design.text(resources.localizedSummary(pt), TypeStyle.BodySmall, p.onSurfaceVariant),
                design.lp(top = Space.XS))
        }
        val notice = design.text("", TypeStyle.BodySmall).apply {
            setPadding(design.dp(Space.MD), design.dp(Space.SM + 2), design.dp(Space.MD), design.dp(Space.SM + 2)); visibility = View.GONE
            setTextIsSelectable(true)
        }
        box.addView(notice, design.lp(top = Space.MD))
        val progress = LinearProgress(this, p.secondaryContainer, p.primary).apply { visibility = View.GONE }
        box.addView(progress, design.lp(top = Space.MD))

        var storageRow: View? = null
        var storage: TextView? = null
        if (app.storagePath != null) {
            val r = design.row().apply { minimumHeight = design.dp(48) }
            r.addView(design.icon(Icon.Folder, p.onSurfaceVariant, 18), design.lp(design.dp(18), design.dp(18), end = Space.SM))
            storage = design.text("", TypeStyle.BodySmall, p.onSurfaceVariant).also { r.addView(it, design.lp(0, -2, 1f)) }
            r.addView(design.button(tr("Alterar", "Change"), ButtonKind.Text) { chooseStorage(app) }.apply { contentDescription = tr("Alterar armazenamento de ${app.name}", "Change storage for ${app.name}") })
            storageRow = r
            box.addView(r, design.lp(top = Space.XS))
        }

        val actions = design.row()
        val install = design.button(tr("Instalar", "Install"), ButtonKind.Filled, compact = true) {
            design.haptic(box, Haptic.Confirm)
            ServerService.install(this, app)
            design.snackbar(tr("Instalando ${app.name}. Você pode sair desta tela.", "Installing ${app.name}. You can leave this screen."))
        }
        val open = design.button(tr("Abrir", "Open"), ButtonKind.Filled, compact = true) {
            if (app.id == "stalwart" && StoreHealth.needsSetup(app, alpine)) {
                DashboardActivity.open(this, "mail")
                return@button
            }
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:${app.port}"))) }
                .onFailure { design.snackbar(tr("Instale um navegador para abrir ${app.name}", "Install a browser to open ${app.name}")) }
        }
        val turnOn = design.button(tr("Ativar", "Turn on"), ButtonKind.Filled, compact = true) { setDisabled(app, false) }
        val update = design.button(tr("Atualizar", "Update"), ButtonKind.Tonal, compact = true) { confirmUpdate(app) }
        val manage = design.button(tr("Gerenciar", "Manage"), ButtonKind.Outlined, compact = true) { manageSheet(app) }
        for (b in listOf(install, open, turnOn, update, manage)) {
            actions.addView(b, design.lp(0, -2, 1f, start = Space.XXS, end = Space.XXS))
        }
        box.addView(actions, design.lp(top = Space.SM))
        cards += Card(app, box, pill, updated, notice, progress, storageRow, storage, install, open, turnOn, update, manage)
        return box
    }

    private fun refresh() {
        val busy = Jobs.running
        val owner = ServerService.supervisor
        val running = owner?.daemons.orEmpty().associateBy { it.spec.name }
        val paths = Paths(this)
        val arch = runCatching { Oci.archFor(paths.libDir) }.getOrNull()
        val freeMiB = paths.root.usableSpace / (1024L * 1024L)
        var installedCount = 0
        val eligible = mutableListOf<AppDef>()
        for (c in cards) {
            val app = c.app
            val installed = apps.isInstalled(app)
            if (installed) installedCount++
            val off = cfg.isDisabled(app.id)
            val ready = StoreHealth.ready(owner, app)
            val needsSetup = installed && StoreHealth.needsSetup(app, alpine)
            val check = StoreCore.check(arch, app.arches, app.size, freeMiB)
            val blocked = if (installed) null else check.message(pt)
            // A multi-service app is as healthy as its least healthy process.
            val d = app.serviceNames.mapNotNull { running[it] }.maxByOrNull { it.state.severity() }
                ?.takeIf { app.serviceNames.all { n -> running.containsKey(n) } }
            val mine = busy && Jobs.title?.endsWith(app.name) == true
            val upd = if (installed) AppUpdates.statusFor(this, apps, alpine, app) else null
            if (installed && upd?.eligible == true) eligible += app
            when {
                mine -> c.pill.set(StoreCore.jobPhase(Jobs.title, pt), Tone.Primary)
                blocked != null -> c.pill.set(tr("Indisponível", "Unavailable"), Tone.Warning)
                !installed -> c.pill.set(tr("Disponível", "Available"), Tone.Neutral)
                off -> c.pill.set(tr("Desativado", "Off"), Tone.Neutral)
                needsSetup -> c.pill.set(tr("Configurar", "Setup required"), Tone.Warning)
                d == null -> c.pill.set(tr("Instalado", "Installed"), Tone.Neutral)
                d.state == Supervisor.State.RUNNING && ready == true -> c.pill.set(tr("Respondendo", "Responding"), Tone.Success)
                d.state == Supervisor.State.RUNNING && ready == false -> c.pill.set(tr("Sem resposta", "Not responding"), Tone.Warning)
                d.state == Supervisor.State.RUNNING -> c.pill.set(tr("Verificando", "Checking"), Tone.Primary)
                d.state == Supervisor.State.STARTING -> c.pill.set(tr("Iniciando", "Starting"), Tone.Primary)
                d.state == Supervisor.State.STOPPED -> c.pill.set(tr("Parado", "Stopped"), Tone.Neutral)
                else -> c.pill.set(tr("Requer atenção", "Needs attention"), Tone.Error)
            }
            c.progress.setVisibleIfChanged(mine)
            if (mine) c.progress.fraction = Jobs.fraction
            // A crash loop is useless without its reason; some apps print something worth showing (a first password).
            val problem = if (installed && !off && d?.state == Supervisor.State.BACKOFF) lastError(d) else ""
            val updateWarn = if (installed && upd?.error != null &&
                upd.status != AppUpdatesCore.STATUS_CURRENT) {
                updateWarning(app, upd.error)
            } else ""
            val note = if (installed && d != null) notice(app, d) else ""
            // One line on the card; the full steps live under "How to set up" in Manage.
            val setup = if (installed && app.id != CapitalFlowUpdates.ID) StoreCore.entry(app.id)?.setup(pt)?.let(StoreCore::firstSentence).orEmpty() else ""
            val initialLogin = if (installed) StoreHealth.initialLogin(app, alpine, pt).orEmpty() else ""
            val message = listOf(blocked.orEmpty(), problem, updateWarn, note, setup, initialLogin).filter { it.isNotEmpty() }.joinToString("\n")
            c.notice.setVisibleIfChanged(message.isNotEmpty())
            if (message.isNotEmpty()) {
                c.notice.setTextIfChanged(message)
                val tone = when {
                    problem.isNotEmpty() -> Tone.Error
                    blocked != null || updateWarn.isNotEmpty() -> Tone.Warning
                    else -> Tone.Primary
                }
                if (c.notice.tag != tone) {
                    c.notice.tag = tone
                    c.notice.background = design.shape(design.containerOf(tone), Shape.MD)
                    c.notice.setTextColor(design.onContainerOf(tone))
                }
            }
            c.storageRow?.setVisibleIfChanged(installed)
            c.storage?.setTextIfChanged("${app.storageLabel}: " + (cfg.storageDir(app) ?: tr("no aplicativo", "inside the app")))

            c.install.setVisibleIfChanged(!installed)
            c.open.setTextIfChanged(if (needsSetup) tr("Configurar", "Set up") else tr("Abrir", "Open"))
            c.open.setVisibleIfChanged(installed && !mine && !off && (needsSetup || (d?.state == Supervisor.State.RUNNING && ready == true && app.openable)))
            c.turnOn.setVisibleIfChanged(installed && off)
            c.update.setVisibleIfChanged(installed && upd?.status != AppUpdatesCore.STATUS_CURRENT)
            c.updated.view.setVisibleIfChanged(installed && upd?.status == AppUpdatesCore.STATUS_CURRENT)
            c.manage.setVisibleIfChanged(installed)
            if (installed) applyUpdateButton(c, app, upd, busy)
            c.install.isEnabled = !busy && blocked == null
            for (b in listOf(c.turnOn, c.manage)) if (b.isEnabled == busy) b.isEnabled = !busy
            val entry = StoreCore.entry(app.id)
            c.view.setVisibleIfChanged((when (filter) { 1 -> installed; 2 -> !installed; else -> true }) &&
                StoreCore.matches(query, app.name, app.description, entry?.pt.orEmpty(), entry?.en.orEmpty(), entry?.category.orEmpty(), entry?.categoryEn.orEmpty()))
        }
        emptyInstalled.setVisibleIfChanged(filter == 1 && installedCount == 0)
        val checkingSuffix = if (AppUpdates.checking) tr(" · Verificando atualizações…", " · Checking for updates…") else ""
        subtitle?.setTextIfChanged(tr("$installedCount instalados · ${cards.size} na loja$checkingSuffix", "$installedCount installed · ${cards.size} in the library$checkingSuffix"))

        if (!busy && eligible.isNotEmpty()) {
            updateAllBanner.set(
                Tone.Primary,
                Icon.Download,
                tr("${eligible.size} atualização(ões) disponível(is)", "${eligible.size} app update${if (eligible.size == 1) "" else "s"} available"),
                eligible.joinToString { it.name },
            )
            updateAllBanner.view.setVisibleIfChanged(true)
        } else {
            updateAllBanner.view.setVisibleIfChanged(false)
        }

        // The current (or last failed) job.
        val title = Jobs.title
        val error = Jobs.error
        val last = Jobs.log.tail(1).firstOrNull()?.takeUnless { it.startsWith("──") }
        when {
            busy && title != null -> {
                val phaseLabel = Jobs.phase?.let { StoreUpdateCore.label(it, pt) }
                val elapsed = StoreUpdateCore.elapsed(Jobs.startedAtMs, System.currentTimeMillis())
                val detail = listOfNotNull(phaseLabel, last?.takeUnless { it == phaseLabel })
                    .joinToString(" · ").ifEmpty { tr("Iniciando…", "Starting…") }
                job.set(Tone.Primary, Icon.Download,
                    tr("Operação em andamento · $elapsed", "$title… · $elapsed"), detail)
                job.setActionLabel(tr("Ver atividade", "View activity"))
                jobProgress.fraction = Jobs.fraction
                jobProgress.setVisibleIfChanged(true)
                job.view.setVisibleIfChanged(true)
            }
            !busy && error != null && error != errorSeen && title != null -> {
                job.set(Tone.Error, Icon.Alert, tr("Falha na operação", "$title didn't finish"), error)
                job.setActionLabel(tr("Tentar de novo", "Try again"))
                jobProgress.setVisibleIfChanged(false)
                job.view.setVisibleIfChanged(true)
            }
            else -> job.view.setVisibleIfChanged(false)
        }
    }

    private fun setDisabled(app: AppDef, off: Boolean) {
        cfg.setDisabled(app.id, off)
        if (ServerService.running) ServerService.restart(this)
        design.snackbar(if (off) tr("${app.name} desativado.", "${app.name} is off.") else tr("Ativando ${app.name}…", "Turning ${app.name} on…"))
        refresh()
    }

    private fun updateWarning(app: AppDef, error: String?): String = when {
        app.id == CapitalFlowUpdates.ID && error == "capitalflow_channel_unavailable" ->
            tr("Canal de atualização indisponível. A versão instalada foi mantida.", "Update channel unavailable. Installed version kept.")
        app.id == CapitalFlowUpdates.ID && error == "capitalflow_production_unavailable" ->
            tr("Não foi possível consultar a versão oficial.", "Could not check the official version.")
        !error.isNullOrBlank() && error.contains("tentar de novo", ignoreCase = true) -> error
        !error.isNullOrBlank() && error.contains("try again", ignoreCase = true) -> error
        else -> tr("Não foi possível verificar atualizações. Toque em Atualizar para tentar de novo.",
            "Could not check for updates. Tap Update to try again.")
    }

    private fun applyUpdateButton(c: Card, app: AppDef, upd: AppUpdatesCore.UpdateInfo?, busy: Boolean) {
        val status = upd?.status ?: AppUpdatesCore.STATUS_UNKNOWN
        if (c.updateVisualKey != status) {
            c.updateVisualKey = status
            when (status) {
                AppUpdatesCore.STATUS_OUTDATED -> {
                    c.update.setTextIfChanged(tr("Atualizar", "Update"))
                    c.update.icon = Icon.Refresh
                    c.update.paint(p.primaryContainer, p.onPrimaryContainer)
                }
                AppUpdatesCore.STATUS_CURRENT -> {
                    c.update.setTextIfChanged(tr("Atualizado", "Up to date"))
                    c.update.icon = Icon.Check
                    c.update.paint(ButtonKind.Outlined)
                }
                AppUpdatesCore.STATUS_CHECKING -> {
                    c.update.setTextIfChanged(tr("Verificando…", "Checking…"))
                    c.update.icon = null
                    c.update.paint(ButtonKind.Outlined)
                }
                AppUpdatesCore.STATUS_ERROR -> {
                    c.update.setTextIfChanged(tr("Tentar de novo", "Try again"))
                    c.update.icon = Icon.Warning
                    c.update.paint(p.warningContainer, p.onWarningContainer)
                }
                else -> {
                    c.update.setTextIfChanged(tr("Atualizar", "Update"))
                    c.update.icon = null
                    c.update.paint(ButtonKind.Tonal)
                }
            }
        }
        val enabled = !busy && status !in setOf(AppUpdatesCore.STATUS_CURRENT, AppUpdatesCore.STATUS_CHECKING)
        if (c.update.isEnabled != enabled) c.update.isEnabled = enabled
        val tip = when (status) {
            AppUpdatesCore.STATUS_OUTDATED -> listOfNotNull(upd?.installedVersion, upd?.availableVersion)
                .joinToString(" → ").ifEmpty { tr("Atualização disponível", "Update available") }
            AppUpdatesCore.STATUS_CURRENT -> upd?.installedVersion?.let { tr("Atualizado ($it)", "Up to date ($it)") } ?: tr("Atualizado", "Up to date")
            AppUpdatesCore.STATUS_CHECKING -> tr("Verificando atualizações", "Checking for updates")
            AppUpdatesCore.STATUS_ERROR -> updateWarning(app, upd?.error)
            else -> tr("Atualizar ${app.name}", "Update ${app.name}")
        }
        if (c.update.tooltipText != tip) c.update.tooltipText = tip
        if (c.update.contentDescription != tip) c.update.contentDescription = tip
    }

    private fun checkUpdates() {
        if (Jobs.running) {
            design.snackbar(tr("Aguarde a operação atual.", "Wait for the current job to finish"))
            return
        }
        val capitalFlowStarted = apps.installed().any { it.id == CapitalFlowUpdates.ID } && ServerService.checkCapitalFlow()
        val signedStarted = apps.installed().any { it.update.kind == "signed" } && ServerService.checkSignedWeb()
        val started = AppUpdates.maybeCheckAsync(this, force = true) || capitalFlowStarted || signedStarted
        design.snackbar(if (started) tr("Verificando atualizações…", "Checking for updates…") else tr("Nenhum app para verificar.", "No apps to check."))
        refresh()
    }

    private fun confirmUpdateAll() {
        if (Jobs.running) return
        val eligible = AppUpdates.eligibleApps(this, apps, alpine)
        if (eligible.isEmpty()) return
        design.confirm(
            tr("Atualizar ${eligible.size} app(s)?", "Update ${eligible.size} app${if (eligible.size == 1) "" else "s"}?"),
            tr("Atualização sequencial; os dados serão mantidos. Os apps reiniciam ao concluir.", "Updates one by one. Settings and data are kept; apps restart when done."),
            tr("Atualizar todos", "Update all"),
        ) {
            ServerService.updateAll(this, eligible.map { it.id })
            design.snackbar(tr("Atualizando ${eligible.size} app(s)…", "Updating ${eligible.size} app${if (eligible.size == 1) "" else "s"}…"))
            refresh()
        }
    }

    private fun confirmUpdate(app: AppDef) {
        if (app.update.kind == "signed") {
            val info = SignedWebUpdates.status(alpine, app)
            val nowSec = System.currentTimeMillis() / 1000
            if (!StoreUpdateCore.canAttemptUpdate(info.status, info.checkedAt, nowSec)) {
                // Verified current, or a fresh check is genuinely running.
                val started = if (app.id == CapitalFlowUpdates.ID) ServerService.checkCapitalFlow()
                    else ServerService.checkSignedWeb()
                design.snackbar(when {
                    info.status == AppUpdatesCore.STATUS_CHECKING ->
                        tr("Verificação em andamento…", "Check already running…")
                    started -> tr("Verificando atualizações…", "Checking for updates…")
                    else -> tr("Inicie o servidor para verificar.", "Start the server to check.")
                })
                refresh()
                return
            }
            // Outdated, error, unknown or stale-checking: attempt the update
            // itself (it re-checks the signed channel first). No verify loop.
        }
        val message = if (app.update.kind == "signed") tr("Baixa e confere a versão assinada ao lado da atual, para o serviço por instantes, troca e religa. Se algo falhar, volta para a versão anterior. Os dados são mantidos; não precisa desinstalar.", "Downloads and verifies the signed version beside the current one, pauses the service briefly, switches and restarts it. If anything fails it returns to the previous version. Data is kept; no uninstall needed.") else tr("Instala a nova versão e preserva os dados.", "Installs the newest version and keeps your data.")
        design.confirm(tr("Atualizar ${app.name}?", "Update ${app.name}?"), message,
            tr("Atualizar", "Update")) {
            ServerService.update(this, app)
            design.snackbar(tr("Atualizando ${app.name}…", "Updating ${app.name}…"))
        }
    }

    /** Less frequent and destructive actions for an installed app. */
    private fun manageSheet(app: AppDef) {
        val s = design.sheet(app.name, tr("Porta ${app.port} · ${app.size}", "Port ${app.port} · ${app.size}"))
        ModuleResources.of(this, app.id)?.let { resources ->
            s.body.addView(design.text(resources.localizedSummary(pt), TypeStyle.BodyMedium, p.onSurfaceVariant), design.lp(bottom = Space.XS))
            if (resources.note.isNotBlank()) s.body.addView(design.text(resources.note, TypeStyle.BodySmall, p.onSurfaceVariant),
                design.lp(bottom = Space.MD))
        }
        val busy = Jobs.running
        StoreCore.entry(app.id)?.setup(pt)?.let(StoreCore::plain)?.takeIf { it.isNotBlank() }?.let { steps ->
            s.body.addView(design.text(getString(R.string.store_setup_title), TypeStyle.LabelLarge, p.onSurfaceVariant), design.lp(top = Space.XS))
            s.body.addView(design.text(steps, TypeStyle.BodyMedium, p.onSurfaceVariant).apply { setTextIsSelectable(true) }, design.lp(top = Space.XS, bottom = Space.MD))
        }
        val g = design.group(s.body)
        StoreCore.sources[app.id]?.let { url ->
            g.item(design.listRow(Icon.OpenExternal, tr("Projeto original gratuito", "Free upstream project"), url) {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }.view)
        }
        val run = design.switchRow(Icon.Power, tr("Ativar app", "Run this app"), tr("Desativar não desinstala.", "Disabling does not uninstall."), !cfg.isDisabled(app.id)) { on ->
            setDisabled(app, !on)
        }
        g.item(run.view)
        if (app.id == CapitalFlowUpdates.ID) {
            val remote = runCatching { Tailscale(Paths(this), cfg).capitalFlowUrl() }.getOrNull()
            if (remote != null) g.item(design.listRow(Icon.OpenExternal, tr("Acesso privado HTTPS", "Private HTTPS access"), remote) {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(remote))) }
            }.view)
            g.item(design.switchRow(Icon.Refresh,
                tr("Atualização automática", "Automatic updates"),
                tr("Atualiza sem novo APK.", "Updates without a new APK."),
                cfg.capitalFlowAutoUpdate) { on ->
                cfg.capitalFlowAutoUpdate = on
                if (on) ServerService.checkCapitalFlow()
            }.view)
        }
        val upd = AppUpdates.statusFor(this, apps, alpine, app)
        val (updTitle, updSub, updEnabled) = when (upd?.status) {
            AppUpdatesCore.STATUS_OUTDATED -> Triple(
                tr("Atualizar", "Update"),
                listOfNotNull(upd.installedVersion, upd.availableVersion).joinToString(" → ")
                    .ifEmpty { tr("Nova versão disponível.", "Newer version available.") },
                !busy,
            )
            AppUpdatesCore.STATUS_CURRENT -> Triple(
                tr("Atualizado", "Up to date"),
                upd.installedVersion?.let { tr("Versão $it", "Version $it") } ?: tr("Última versão instalada.", "Already on the newest version"),
                false,
            )
            AppUpdatesCore.STATUS_CHECKING -> Triple(tr("Verificando…", "Checking…"), tr("Buscando nova versão.", "Checking for a new version."), false)
            AppUpdatesCore.STATUS_ERROR -> Triple(
                tr("Atualizar", "Update"),
                tr("Falha ao verificar. Tente atualizar.", "Check failed. Try updating."),
                !busy,
            )
            else -> Triple(tr("Atualizar", "Update"), tr("Os dados serão mantidos.", "Data is kept."), !busy)
        }
        g.item(design.listRow(Icon.Refresh, updTitle, updSub) { s.close(); confirmUpdate(app) }.also { it.setEnabled(updEnabled) }.view)
        if (app.storagePath != null) g.item(design.listRow(Icon.Folder, tr("Local de armazenamento", "${app.storageLabel} location"), cfg.storageDir(app) ?: tr("No aplicativo", "Inside the app")) {
            s.close(); chooseStorage(app)
        }.view)
        val danger = design.group(s.body)
        (danger.layoutParams as? LinearLayout.LayoutParams)?.topMargin = design.dp(Space.MD)
        danger.item(design.listRow(Icon.Trash, tr("Limpar dados", "Clear data"), tr("Restaurar instalação inicial.", "Start over like a fresh install"), Trailing.None) { s.close(); confirmClear(app) }.also { it.setEnabled(!busy) }.view)
        danger.item(design.listRow(Icon.Close, tr("Remover", "Remove"), tr("Desinstalar ${app.name}", "Uninstall ${app.name}"), Trailing.None) { s.close(); confirmRemove(app) }.also {
            it.title.setTextColor(p.error); it.setEnabled(!busy)
        }.view)
        s.done()
        s.show()
    }

    private fun activitySheet() {
        val s = design.sheet(tr("Histórico de operações", "Installation activity"), Jobs.title?.let { if (Jobs.running) "$it…" else it })
        val output = Jobs.log.tail(80).joinToString("\n").ifEmpty { tr("Nenhuma operação registrada.", "No installation activity yet.") }
        s.body.addView(design.text(output, TypeStyle.BodySmall, p.onSurfaceVariant).apply {
            typeface = Typeface.MONOSPACE; textSize = 11.5f; setTextIsSelectable(true)
            background = design.shape(p.surfaceHighest, Shape.MD)
            setPadding(design.dp(Space.MD), design.dp(Space.MD), design.dp(Space.MD), design.dp(Space.MD))
        }, design.lp(top = Space.SM))
        val r = design.row()
        r.addView(design.button(tr("Copiar", "Copy"), ButtonKind.Tonal, Icon.Copy) { design.copy(tr("Histórico de operações", "Installation activity"), output, host = s.frame) })
        s.body.addView(r, design.lp(top = Space.MD))
        s.done(); s.show()
    }

    private fun chooseStorage(app: AppDef) {
        val volumes = Storage.volumes(this)
        val current = cfg.storageDir(app)
        val options = listOf<Pair<String, String?>>(tr("No aplicativo", "Inside the app") to tr("Padrão · sem permissão adicional", "Default · no permission needed")) +
            volumes.map { it.label to tr("${formatSize(it.free)} livres", "${formatSize(it.free)} free") + if (it.appDirOnly) tr(" · excluído ao desinstalar", " · deleted if ServerDroid is uninstalled") else "" }
        val selected = if (current == null) 0 else volumes.indexOfFirst { Storage.folderOn(it, app).path == current }.let { if (it < 0) -1 else it + 1 }
        design.choose(tr("Local de armazenamento", "${app.storageLabel} location"), options, selected, tr("Os arquivos existentes não serão movidos.", "Existing files are not moved.")) { i ->
            if (i == 0) { setStorage(app, null); return@choose }
            val volume = volumes[i - 1]
            val dir = Storage.folderOn(volume, app)
            if (!Storage.needsAccess(volume) || Storage.hasAccess(this)) {
                setStorage(app, dir)
            } else {
                pending = app to dir
                design.snackbar(tr("Permita acesso aos arquivos para usar $dir.", "Allow file access so ${app.name} can use $dir"), long = true)
                Storage.requestAccess(this)
            }
        }
    }

    private fun applyPendingIfAllowed() {
        val (app, dir) = pending ?: return
        if (!Storage.hasAccess(this)) return
        pending = null
        setStorage(app, dir)
    }

    private fun setStorage(app: AppDef, dir: File?) {
        if (dir != null && !dir.isDirectory && !dir.mkdirs()) {
            design.snackbar(tr("Não foi possível criar $dir.", "Could not create $dir"), long = true)
            return
        }
        cfg.setStorageDir(app, dir?.path)
        if (ServerService.running) ServerService.restart(this)
        val sharing = apps.catalog.filter { it.storageKey == app.storageKey && it != app }.joinToString { it.name }
        design.snackbar(tr("${app.name}${if (sharing.isEmpty()) "" else " e $sharing"} agora usa ${dir ?: "o armazenamento do aplicativo"}. Os arquivos existentes não foram movidos.",
            "${app.name}${if (sharing.isEmpty()) "" else " and $sharing"} now use ${dir ?: "app storage"}. Existing files were not moved."), long = true)
    }

    private fun confirmRemove(app: AppDef) {
        val checks = listOf(tr("Excluir também configurações e banco de dados", "Also delete its settings and database")) + listOfNotNull(libraryOption(app))
        design.confirm(tr("Remover ${app.name}?", "Remove ${app.name}?"), tr("Mantenha os dados para reinstalar depois.", "Keep its settings to pick up where you left off if you install it again."), tr("Remover", "Remove"),
            destructive = true, checks = checks) { checked ->
            val library = checked.getOrElse(1) { false }
            val go = {
                ServerService.uninstall(this, app, deleteData = checked[0] || library, deleteLibrary = library)
                design.snackbar(tr("Removendo ${app.name}…", "Removing ${app.name}…"))
            }
            if (library) confirmLibraryDelete(app, tr("Remover e excluir", "Remove and delete"), go) else go()
        }
    }

    /** Resets an app to a fresh install, like Android's "Clear storage". */
    private fun confirmClear(app: AppDef) {
        design.confirm(tr("Limpar dados de ${app.name}?", "Clear ${app.name}'s data?"), tr("Configurações, contas e banco de dados serão excluídos.", CLEAR_TEXT), tr("Limpar dados", "Clear data"), destructive = true,
            checks = listOfNotNull(libraryOption(app))) { checked ->
            val library = checked.getOrElse(0) { false }
            val go = {
                ServerService.clearData(this, app, library)
                design.snackbar(tr("Limpando dados de ${app.name}…", "Clearing ${app.name}'s data…"))
            }
            if (library) confirmLibraryDelete(app, tr("Limpar e excluir", "Clear and delete"), go) else go()
        }
    }

    /**
     * Second step before an app's library is deleted: it may hold hundreds of gigabytes and be
     * shared by other apps, so the user types [LibraryDeleteCore.PHRASE] to go ahead.
     */
    private fun confirmLibraryDelete(app: AppDef, confirmLabel: String, go: () -> Unit) {
        val label = app.storageLabel ?: "Library"
        val s = design.sheet(tr("Excluir biblioteca?", "Delete the ${label.lowercase()}?"))
        s.body.addView(design.text(LibraryDeleteCore.warning(label, cfg.storageDir(app), apps.sharing(app).map { it.name }),
            TypeStyle.BodyLarge, p.onSurfaceVariant), design.lp(top = Space.XS))
        val field = design.field(s.body, tr("Digite \"${LibraryDeleteCore.PHRASE}\" para confirmar", "Type \"${LibraryDeleteCore.PHRASE}\" to confirm"), "", hint = LibraryDeleteCore.PHRASE)
        s.actions(confirmLabel, ButtonKind.Danger) {
            if (!LibraryDeleteCore.confirmed(field.value)) { field.error(tr("Digite \"${LibraryDeleteCore.PHRASE}\" ou cancele.", "Type \"${LibraryDeleteCore.PHRASE}\", or cancel to keep the files")); false }
            else { go(); true }
        }
        s.show()
    }

    /** The checkbox label for deleting [app]'s library, naming apps that share it; null if it has none. */
    private fun libraryOption(app: AppDef): String? {
        val label = app.storageLabel?.lowercase() ?: return null
        val sharing = apps.sharing(app).joinToString { it.name }
        return tr("Excluir todos os arquivos da biblioteca", "Also delete everything in the $label") + if (sharing.isEmpty()) "" else tr(" (também usada por $sharing)", " (also used by $sharing)")
    }

    private fun Supervisor.State.severity() = when (this) {
        Supervisor.State.RUNNING -> 0
        Supervisor.State.STARTING -> 1
        Supervisor.State.STOPPED -> 2
        Supervisor.State.BACKOFF -> 3
    }

    /** The app's notice (see [AppDef.noticePattern]) from its recent output, if any. */
    private fun notice(app: AppDef, d: Supervisor.Daemon): String {
        val pattern = app.noticePattern ?: return ""
        val match = d.log.tail(400).asReversed().firstNotNullOfOrNull { pattern.find(it) } ?: return ""
        return app.noticeText.orEmpty().replace("$1", match.groupValues.getOrElse(1) { "" })
    }

    /** The most telling recent log line of a crash-looping daemon. */
    private fun lastError(d: Supervisor.Daemon): String {
        val lines = d.log.tail(40).filterNot { it.startsWith("! ") || it.startsWith("proot ") || it.startsWith("   at ") }
        return lines.lastOrNull { ERROR.containsMatchIn(it) } ?: lines.lastOrNull().orEmpty()
    }

    private fun formatSize(bytes: Long) =
        if (bytes >= 1L shl 30) "%.1f GB".format(bytes / (1L shl 30).toDouble()) else "${bytes shr 20} MB"
}
