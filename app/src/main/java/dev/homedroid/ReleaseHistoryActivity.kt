package dev.homedroid

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/** Native offline release history, using the same locale, theme and lock as Settings. */
class ReleaseHistoryActivity : MobileActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = design.page(title = getString(R.string.release_history_title),
            subtitle = getString(R.string.release_history_subtitle), back = true)
        val installed = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        val summary = design.card()
        summary.addView(design.text(getString(R.string.release_history_installed), TypeStyle.BodySmall, design.p.onSurfaceVariant))
        summary.addView(design.text(installed, TypeStyle.TitleLarge), design.lp(top = Space.XS))
        page.addView(summary)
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
        page.addView(design.button(getString(R.string.release_history_online), icon = Icon.Globe) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/socrateslever1/homedroid/releases")))
            } catch (_: ActivityNotFoundException) {
                design.snackbar(getString(R.string.release_history_no_browser))
            }
        }.view, design.lp(top = Space.SM))
        if (savedInstanceState == null) design.enter(page)
    }
}
