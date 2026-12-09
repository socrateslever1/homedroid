package dev.homedroid

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.TextView

/** The phone's own updater works even when the web dashboard is stopped. */
class NativeUpdateActivity : MobileActivity() {
    private lateinit var status: TextView
    private lateinit var notes: TextView
    private lateinit var install: UiButton
    private lateinit var check: UiButton
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = design.page(title = getString(R.string.settings_updates), back = true)
        val card = design.card()
        val installed = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        card.addView(design.text(getString(R.string.release_history_installed), TypeStyle.BodySmall))
        card.addView(design.text(installed, TypeStyle.TitleLarge), design.lp(top = Space.XS))
        status = design.text("", TypeStyle.BodyMedium)
        card.addView(status, design.lp(top = Space.MD))
        notes = design.text("", TypeStyle.BodyMedium, design.p.onSurfaceVariant).apply {
            setTextIsSelectable(true)
        }
        card.addView(notes, design.lp(top = Space.SM))
        check = design.button(getString(R.string.update_check), icon = Icon.Refresh) {
            Updater.checkAvailabilityAsync(this, force = true)
            render()
        }
        install = design.button(getString(R.string.update_install), icon = Icon.Download) {
            val problem = Updater.installLatest(applicationContext)
            if (problem != null) design.snackbar(getString(R.string.update_start_failed))
            render()
        }
        card.addView(check, design.lp(top = Space.MD))
        card.addView(install, design.lp(top = Space.SM))
        page.addView(card)
        page.addView(design.button(getString(R.string.release_history_title), icon = Icon.Logs) {
            startActivity(Intent(this, ReleaseHistoryActivity::class.java))
        }, design.lp(top = Space.SM))
        render()
        if (savedInstanceState == null) design.enter(page)
    }

    override fun onResumeUnlocked() {
        Updater.checkAvailabilityAsync(this)
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    private fun render() {
        val data = Updater.snapshot(this)
        val latest = data.optJSONObject("latest")
        val available = data.optBoolean("available") && latest != null
        val checking = data.optBoolean("checking")
        val state = data.optString("state")
        val busy = state in setOf("downloading", "installing", "confirm")
        val message = when {
            state == "downloading" -> {
                val total = data.optLong("total")
                val percent = if (total > 0) (100.0 * data.optLong("done") / total).toInt().coerceIn(0, 100) else 0
                if (total > 0) getString(R.string.update_downloading_percent, percent) else getString(R.string.update_downloading)
            }
            state == "installing" -> getString(R.string.update_installing)
            state == "confirm" -> getString(R.string.update_confirm)
            state == "failed" -> getString(R.string.update_failed) + "\n" + data.optString("error", "")
            checking -> getString(R.string.update_checking)
            !data.isNull("checkError") -> getString(R.string.update_check_failed)
            available && data.optBoolean("downloaded") -> getString(R.string.update_downloaded_body, latest!!.optString("version"))
            available -> getString(R.string.update_available_body, latest!!.optString("version"))
            data.optLong("checkedAt") > 0 -> getString(R.string.update_up_to_date)
            else -> getString(R.string.update_checking)
        }
        if (status.text.toString() != message) status.text = message
        val body = if (available) latest!!.optString("notes").take(24000) else ""
        if (notes.text.toString() != body) notes.text = body
        check.isEnabled = !checking && !busy
        install.text = getString(if (data.optBoolean("downloaded")) R.string.update_install_downloaded else R.string.update_install)
        install.isEnabled = available && !busy && !checking && data.isNull("checkError")
    }
}
