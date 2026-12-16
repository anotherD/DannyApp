package com.walkon.app.ui.stats

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.HorizontalScrollView
import androidx.activity.viewModels
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.walkon.app.R
import com.walkon.app.domain.usecase.StatsPeriodGranularity
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.career.CareerDetailActivity
import com.walkon.app.ui.career.CareerDetailState
import com.walkon.app.ui.career.CareerDetailViewModel
import com.walkon.app.ui.navigation.AppScreen
import kotlinx.coroutines.launch

class CareerStatsActivity : BaseActivity() {

    private val careerViewModel: CareerDetailViewModel by viewModels()
    private val statsViewModel: CareerStatsViewModel by viewModels()

    private lateinit var chipGroupStatsTabs: ChipGroup
    private lateinit var scrollStatsChips: HorizontalScrollView
    private lateinit var viewPagerStats: ViewPager2

    private var careerId: Long = -1L
    private var careerName: String = ""
    private var isInitialSelection = true

    override fun buildUpNavigationExtras(parentScreen: AppScreen, intent: Intent) {
        if (parentScreen == AppScreen.CAREER_OVERVIEW) {
            intent.putExtra(CareerDetailActivity.EXTRA_CAREER_ID, careerId)
            intent.putExtra(CareerDetailActivity.EXTRA_CAREER_NAME, careerName)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_career_stats)

        careerId = intent.getLongExtra(EXTRA_CAREER_ID, -1L)
        careerName = intent.getStringExtra(EXTRA_CAREER_NAME) ?: ""

        setupCareerNavigationToolbar(AppScreen.CAREER_STATS, careerName, rootViewId = R.id.careerStatsMain)

        chipGroupStatsTabs = findViewById(R.id.chipGroupStatsTabs)
        scrollStatsChips = findViewById(R.id.scrollStatsChips)
        viewPagerStats = findViewById(R.id.viewPagerStats)

        updateChipStyles(chipGroupStatsTabs.checkedChipId)

        viewPagerStats.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount(): Int = 4

            override fun createFragment(position: Int): Fragment {
                return when (position) {
                    0 -> RecentMatchesFragment.newInstance()
                    1 -> PeriodStatsFragment.newInstance(StatsPeriodGranularity.DAY)
                    2 -> PeriodStatsFragment.newInstance(StatsPeriodGranularity.MONTH)
                    3 -> PeriodStatsFragment.newInstance(StatsPeriodGranularity.YEAR)
                    else -> error("Ungültige Tab-Position: $position")
                }
            }
        }

        viewPagerStats.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                if (statsViewModel.selectedTab.value != position) {
                    statsViewModel.selectTab(position)
                }
            }
        })

        chipGroupStatsTabs.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val tabIndex = when (checkedId) {
                R.id.chipStatsRecentMatches -> 0
                R.id.chipStatsDay -> 1
                R.id.chipStatsMonth -> 2
                R.id.chipStatsYear -> 3
                else -> 0
            }
            if (statsViewModel.selectedTab.value != tabIndex) {
                statsViewModel.selectTab(tabIndex)
            }
        }

        careerViewModel.loadCareer(careerId)
        if (careerId > 0L) {
            statsViewModel.loadStats(careerId)
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                careerViewModel.careerState.collect { state ->
                    when (state) {
                        is CareerDetailState.Success -> {
                            val career = state.careerWithProfile.career
                            careerName = career.name
                            setupCareerNavigationToolbar(AppScreen.CAREER_STATS, careerName, career.season, rootViewId = R.id.careerStatsMain)
                        }
                        else -> {}
                    }
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                statsViewModel.selectedTab.collect { tabIndex ->
                    val chipId = when (tabIndex) {
                        0 -> R.id.chipStatsRecentMatches
                        1 -> R.id.chipStatsDay
                        2 -> R.id.chipStatsMonth
                        3 -> R.id.chipStatsYear
                        else -> R.id.chipStatsRecentMatches
                    }
                    if (chipGroupStatsTabs.checkedChipId != chipId) {
                        chipGroupStatsTabs.check(chipId)
                    }
                    updateChipStyles(chipId)
                    if (viewPagerStats.currentItem != tabIndex) {
                        viewPagerStats.setCurrentItem(tabIndex, !isInitialSelection)
                    }
                    isInitialSelection = false

                    val selectedChip = chipGroupStatsTabs.findViewById<View>(chipId)
                    selectedChip?.let {
                        UIHelper.centerViewInHorizontalScroll(scrollStatsChips, it)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (careerId > 0L) {
            careerViewModel.loadCareer(careerId)
            statsViewModel.loadStats(careerId)
        }
    }

    private fun updateChipStyles(selectedChipId: Int) {
        for (i in 0 until chipGroupStatsTabs.childCount) {
            val chip = chipGroupStatsTabs.getChildAt(i) as? Chip ?: continue
            UIHelper.styleSelectionChip(chip, chip.id == selectedChipId)
        }
    }

    companion object {
        const val EXTRA_CAREER_ID = "extra_career_id"
        const val EXTRA_CAREER_NAME = "extra_career_name"
    }
}
