package dev.homedroid

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/** Native offline release history, using the same locale, theme and lock as Settings. */
class ReleaseHistoryActivity : MobileActivity() {
    companion object { const val EXTRA_IMPROVEMENTS = "show_improvements" }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val improvements = intent.getBooleanExtra(EXTRA_IMPROVEMENTS, false)
        val page = design.page(title = getString(if (improvements) R.string.edition_improvements else R.string.release_history_title),
            subtitle = getString(R.string.release_history_subtitle), back = true)
        val installed = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        val summary = design.card()
        summary.addView(design.text(getString(R.string.release_history_installed), TypeStyle.BodySmall, design.p.onSurfaceVariant))
        summary.addView(design.text(getString(R.string.brand_edition), TypeStyle.TitleLarge), design.lp(top = Space.XS))
        summary.addView(design.text(installed, TypeStyle.BodySmall, design.p.onSurfaceVariant), design.lp(top = Space.XS))
        page.addView(summary)
        if (improvements) {
            EditionAbout.addImprovements(design, page)
            EditionAbout.addCredits(design, page)
            if (savedInstanceState == null) design.enter(page)
            return
        }
        val portuguese = resources.configuration.locales[0].language == "pt"
        val releases = runCatching {
            assets.open("release-history.json").bufferedReader(Charsets.UTF_8).use {
                ReleaseHistory.parse(it.readText(), portuguese)
            }
        }.getOrNull()
        if (releases == null) {
            page.addView(design.text(getString(R.string.release_history_unavailable), TypeStyle.BodyMedium))
        } else {
            for (release in releases) {
                val card = design.card()
                card.addView(design.text(release.version, TypeStyle.TitleLarge).apply { isAccessibilityHeading = true })
                if (release.version == installed) {
                    card.addView(design.text(getString(R.string.release_history_current), TypeStyle.LabelMedium, design.p.primary), design.lp(top = Space.XS))
                }
                card.addView(design.text(release.title, TypeStyle.TitleSmall), design.lp(top = Space.SM))
                for (note in release.notes) {
                    card.addView(design.text("•  $note", TypeStyle.BodyMedium, design.p.onSurfaceVariant), design.lp(top = Space.SM))
                }
                page.addView(card)
            }
        }
        EditionAbout.addCredits(design, page)
        page.addView(design.button(getString(R.string.release_history_online), icon = Icon.Globe) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/socrateslever1/homedroid/releases")))
            } catch (_: ActivityNotFoundException) {
                design.snackbar(getString(R.string.release_history_no_browser))
            }
        }, design.lp(top = Space.SM))
        if (savedInstanceState == null) design.enter(page)
    }
}
