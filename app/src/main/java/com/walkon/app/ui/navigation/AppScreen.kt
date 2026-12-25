package com.walkon.app.ui.navigation

import android.app.Activity
import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import androidx.core.content.ContextCompat
import com.walkon.app.R
import com.walkon.app.ui.MainActivity
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.career.CareerDetailActivity
import com.walkon.app.ui.career.CareersActivity
import com.walkon.app.ui.career.QSchoolWinnersActivity
import com.walkon.app.ui.career.SeasonSummaryActivity
import com.walkon.app.ui.match.LiveMatchActivity
import com.walkon.app.ui.oom.OrderOfMeritActivity
import com.walkon.app.ui.profile.ProfilesActivity
import com.walkon.app.ui.settings.SettingsActivity
import com.walkon.app.ui.settings.SettingsPlayersActivity
import com.walkon.app.ui.stats.CareerStatsActivity
import com.walkon.app.ui.tournament.SeasonCalendarActivity
import com.walkon.app.ui.tournament.TournamentDetailActivity

enum class AppScreen(
    val activityClass: Class<out Activity>,
    val parent: AppScreen?,
    val titleResId: Int,
    val includeInBreadcrumb: Boolean = true,
    val showSettingsMenu: Boolean = true,
    val showBack: Boolean = true,
    val breadcrumbIconResId: Int? = null,
) {
    HOME(MainActivity::class.java, parent = null, titleResId = R.string.app_title, includeInBreadcrumb = false, showBack = false),
    SETTINGS(SettingsActivity::class.java, parent = null, titleResId = R.string.config_title, showSettingsMenu = false),
    SETTINGS_PLAYERS(SettingsPlayersActivity::class.java, parent = SETTINGS, titleResId = R.string.config_players, showSettingsMenu = false),
    PROFILES(ProfilesActivity::class.java, parent = SETTINGS, titleResId = R.string.profiles, showSettingsMenu = false),
    CAREERS(CareersActivity::class.java, parent = HOME, titleResId = R.string.careers),
    CAREER_OVERVIEW(CareerDetailActivity::class.java, parent = CAREERS, titleResId = R.string.career_overview_header),
    CAREER_STATS(CareerStatsActivity::class.java, parent = CAREER_OVERVIEW, titleResId = R.string.stats_title),
    SEASON_SUMMARY(SeasonSummaryActivity::class.java, parent = CAREER_OVERVIEW, titleResId = R.string.season_summary_title, includeInBreadcrumb = false),
    Q_SCHOOL_WINNERS(QSchoolWinnersActivity::class.java, parent = CAREERS, titleResId = R.string.qschool_winners_dialog_title, includeInBreadcrumb = false, showBack = false),
    SEASON_CALENDAR(SeasonCalendarActivity::class.java, parent = CAREER_OVERVIEW, titleResId = R.string.nav_calendar, breadcrumbIconResId = R.drawable.ic_calendar),
    ORDER_OF_MERIT(OrderOfMeritActivity::class.java, parent = CAREER_OVERVIEW, titleResId = R.string.nav_oom),
    TOURNAMENT_DETAIL(TournamentDetailActivity::class.java, parent = SEASON_CALENDAR, titleResId = R.string.tournament_detail),
    LIVE_MATCH(LiveMatchActivity::class.java, parent = TOURNAMENT_DETAIL, titleResId = R.string.live_match_title);

    fun buildBreadcrumb(context: Context, dynamicLabels: Map<AppScreen, String> = emptyMap()): CharSequence? {
        val ancestors = mutableListOf<AppScreen>()
        var current = this.parent
        while (current != null) {
            if (current.includeInBreadcrumb) {
                ancestors.add(current)
            }
            current = current.parent
        }
        if (ancestors.isEmpty()) return null
        ancestors.reverse()

        val builder = SpannableStringBuilder()
        val sizePx = context.resources.getDimensionPixelSize(R.dimen.toolbar_breadcrumb_icon_size)
        val tintColor = ContextCompat.getColor(context, R.color.text_secondary)

        for ((index, screen) in ancestors.withIndex()) {
            if (index > 0) {
                builder.append(" > ")
            }
            if (screen.breadcrumbIconResId != null) {
                val start = builder.length
                builder.append(" ")
                val end = builder.length
                val drawable = ContextCompat.getDrawable(context, screen.breadcrumbIconResId)?.mutate()
                drawable?.setTint(tintColor)
                drawable?.setBounds(0, 0, sizePx, sizePx)
                if (drawable != null) {
                    val span = UIHelper.VerticalCenteredImageSpan(drawable)
                    builder.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            } else {
                val label = dynamicLabels[screen] ?: context.getString(screen.titleResId)
                builder.append(label)
            }
        }
        return builder
    }

    companion object {
        fun fromActivity(activity: Activity): AppScreen? =
            entries.find { it.activityClass == activity::class.java }
    }
}
