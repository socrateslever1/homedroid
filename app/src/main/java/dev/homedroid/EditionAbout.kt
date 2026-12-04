package dev.homedroid

import android.widget.LinearLayout

/** Shared, offline attribution and overview for both Settings and release history. */
object EditionAbout {
    fun addCredits(design: MobileUi, page: LinearLayout) {
        val context = page.context
        val card = design.card()
        card.addView(design.text(context.getString(R.string.brand_edition), TypeStyle.TitleLarge).apply { isAccessibilityHeading = true })
        card.addView(design.text(context.getString(R.string.brand_tribute), TypeStyle.BodySmall, design.p.onSurfaceVariant), design.lp(top = Space.XS, bottom = Space.MD))
        card.addView(design.text(context.getString(R.string.edition_credits), TypeStyle.TitleMedium).apply { isAccessibilityHeading = true })
        card.addView(design.text(context.getString(R.string.edition_original_label), TypeStyle.BodySmall, design.p.onSurfaceVariant), design.lp(top = Space.MD))
        card.addView(design.text(context.getString(R.string.edition_original_name), TypeStyle.BodyLarge))
        card.addView(design.text(context.getString(R.string.edition_maintainer_label), TypeStyle.BodySmall, design.p.onSurfaceVariant), design.lp(top = Space.MD))
        card.addView(design.text("Sócrates Lever", TypeStyle.TitleMedium))
        card.addView(design.text(context.getString(R.string.edition_license), TypeStyle.BodySmall, design.p.onSurfaceVariant), design.lp(top = Space.MD))
        page.addView(card)
    }

    fun addImprovements(design: MobileUi, page: LinearLayout) {
        val context = page.context
        page.addView(design.header(context.getString(R.string.edition_improvements), context.getString(R.string.edition_improvements_subtitle)))
        val categories = listOf(
            Triple(Icon.Phone, R.string.edition_compatibility, R.string.edition_compatibility_body),
            Triple(Icon.Globe, R.string.edition_language, R.string.edition_language_body),
            Triple(Icon.Apps, R.string.edition_store, R.string.edition_store_body),
            Triple(Icon.Download, R.string.edition_updates, R.string.edition_updates_body),
            Triple(Icon.Shield, R.string.edition_integrity, R.string.edition_integrity_body),
            Triple(Icon.Logs, R.string.edition_history, R.string.edition_history_body),
            Triple(Icon.Server, R.string.edition_finance, R.string.edition_finance_body)
        )
        for ((icon, title, body) in categories) {
            val card = design.card()
            val head = design.row()
            head.addView(design.iconBadge(icon, sizeDp = 36), design.lp(design.dp(36), design.dp(36), end = Space.MD))
            head.addView(design.text(context.getString(title), TypeStyle.TitleMedium).apply { isAccessibilityHeading = true }, design.lp(0, -2, 1f))
            card.addView(head)
            card.addView(design.text(context.getString(body), TypeStyle.BodyMedium, design.p.onSurfaceVariant), design.lp(top = Space.SM))
            page.addView(card)
        }
        page.addView(design.text(context.getString(R.string.edition_limitations), TypeStyle.BodySmall, design.p.onSurfaceVariant), design.lp(top = Space.SM))
    }
}
