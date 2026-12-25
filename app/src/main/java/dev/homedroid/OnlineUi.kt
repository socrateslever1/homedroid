package dev.homedroid

import android.widget.LinearLayout

/** Pieces of the online-access UI shared by Settings and the first-run assistant. */
object OnlineUi {
    private val modes = listOf(
        OnlineSetupCore.ServeMode.OFF,
        OnlineSetupCore.ServeMode.TAILNET,
        OnlineSetupCore.ServeMode.FUNNEL,
    )

    /**
     * The short Off / Private / Public choice with one explaining line below it
     * (red for Public). [changed] gets every pick; any confirmation is the caller's.
     */
    fun serveChooser(
        design: MobileUi,
        parent: LinearLayout,
        initial: OnlineSetupCore.ServeMode,
        changed: (OnlineSetupCore.ServeMode) -> Unit,
    ) {
        val a = design.activity
        val explain = design.text("", TypeStyle.BodyMedium, design.p.onSurfaceVariant)
        fun show(mode: OnlineSetupCore.ServeMode) {
            explain.setTextColor(if (mode == OnlineSetupCore.ServeMode.FUNNEL) design.p.error else design.p.onSurfaceVariant)
            explain.text = a.getString(when (mode) {
                OnlineSetupCore.ServeMode.OFF -> R.string.online_serve_off_body
                OnlineSetupCore.ServeMode.TAILNET -> R.string.online_serve_tailnet_body
                OnlineSetupCore.ServeMode.FUNNEL -> R.string.online_funnel_warn
            })
        }
        val segmented = design.segmented(
            listOf(a.getString(R.string.online_serve_off), a.getString(R.string.online_serve_tailnet),
                a.getString(R.string.online_serve_funnel)),
            modes.indexOf(initial).coerceAtLeast(0)) { i ->
            show(modes[i]); changed(modes[i])
        }
        parent.addView(segmented.view, design.lp(top = Space.MD))
        show(initial)
        parent.addView(explain, design.lp(top = Space.SM))
    }

    /** "Key saved" help when a key is already stored, otherwise the optional-key help. */
    fun keySupport(design: MobileUi, saved: String): String =
        design.activity.getString(if (saved.isNotBlank()) R.string.online_key_saved else R.string.online_key_support)
}
