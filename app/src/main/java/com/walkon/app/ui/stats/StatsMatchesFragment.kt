package com.walkon.app.ui.stats

import android.os.Bundle
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.walkon.app.R
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.match.MatchStatsDialog
import com.walkon.app.ui.tournament.TournamentDetailUiEvent
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class StatsMatchesFragment : Fragment(R.layout.fragment_stats_matches) {

    private lateinit var viewModel: CareerStatsViewModel
    private lateinit var adapter: StatsMatchesAdapter
    private lateinit var scrollStatsMatchesSort: HorizontalScrollView
    private lateinit var chipGroupStatsMatchesSort: ChipGroup
    private lateinit var rvStatsMatches: RecyclerView
    private lateinit var tvEmptyState: TextView
    private lateinit var layoutStatsMatchesLoadingOverlay: View

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewModel = ViewModelProvider(requireActivity())[CareerStatsViewModel::class.java]

        scrollStatsMatchesSort = view.findViewById(R.id.scrollStatsMatchesSort)
        chipGroupStatsMatchesSort = view.findViewById(R.id.chipGroupStatsMatchesSort)
        rvStatsMatches = view.findViewById(R.id.rvStatsMatches)
        tvEmptyState = view.findViewById(R.id.tvStatsMatchesEmpty)
        layoutStatsMatchesLoadingOverlay = view.findViewById(R.id.layoutStatsMatchesLoadingOverlay)

        chipGroupStatsMatchesSort.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val option = when (checkedId) {
                R.id.chipSortStatsDate -> StatsMatchesSortOption.DATE
                R.id.chipSortStatsDuration -> StatsMatchesSortOption.DURATION
                R.id.chipSortStatsAvg -> StatsMatchesSortOption.AVERAGE
                R.id.chipSortStatsCheckout -> StatsMatchesSortOption.CHECKOUT
                else -> StatsMatchesSortOption.DATE
            }
            viewModel.selectStatsMatchesSort(option)
        }

        rvStatsMatches.layoutManager = LinearLayoutManager(requireContext())
        adapter = StatsMatchesAdapter { item ->
            viewModel.onMatchClicked(item)
        }
        rvStatsMatches.adapter = adapter
        UIHelper.attachVerticalEdgeFade(rvStatsMatches)

        observeData()
    }

    private fun observeData() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.statsMatchesSort.collect { sortOption ->
                        val targetChipId = when (sortOption) {
                            StatsMatchesSortOption.DATE -> R.id.chipSortStatsDate
                            StatsMatchesSortOption.DURATION -> R.id.chipSortStatsDuration
                            StatsMatchesSortOption.AVERAGE -> R.id.chipSortStatsAvg
                            StatsMatchesSortOption.CHECKOUT -> R.id.chipSortStatsCheckout
                        }
                        if (chipGroupStatsMatchesSort.checkedChipId != targetChipId) {
                            chipGroupStatsMatchesSort.check(targetChipId)
                        }
                        updateSortChipStyles(targetChipId)
                        val selectedChip = chipGroupStatsMatchesSort.findViewById<View>(targetChipId)
                        selectedChip?.let {
                            UIHelper.centerViewInHorizontalScroll(scrollStatsMatchesSort, it)
                        }
                    }
                }

                launch {
                    viewModel.statsMatches.combine(viewModel.isLoading) { matches, isLoading ->
                        matches to isLoading
                    }.collect { (matches, isLoading) ->
                        if (isLoading && matches.isEmpty()) {
                            UIHelper.bindLoadingOverlay(layoutStatsMatchesLoadingOverlay, isVisible = true, message = getString(R.string.loading))
                            tvEmptyState.visibility = View.GONE
                            rvStatsMatches.visibility = View.GONE
                        } else {
                            UIHelper.bindLoadingOverlay(layoutStatsMatchesLoadingOverlay, isVisible = false)
                            if (matches.isEmpty()) {
                                tvEmptyState.visibility = View.VISIBLE
                                rvStatsMatches.visibility = View.GONE
                            } else {
                                tvEmptyState.visibility = View.GONE
                                rvStatsMatches.visibility = View.VISIBLE
                            }
                        }
                        adapter.submitList(matches)
                    }
                }

                launch {
                    viewModel.uiEvent.collect { event ->
                        when (event) {
                            is TournamentDetailUiEvent.ShowMatchStatsDialog -> {
                                if (isAdded) {
                                    MatchStatsDialog.show(
                                        context = requireContext(),
                                        player1Stats = event.player1Stats,
                                        player2Stats = event.player2Stats,
                                        player1Ui = event.player1Ui,
                                        player2Ui = event.player2Ui,
                                        winnerId = event.winnerId,
                                        isSetFormat = event.isSetFormat,
                                        tournamentName = event.tournamentName,
                                        roundDisplayName = event.roundDisplayName,
                                        durationMillis = event.durationMillis,
                                        titleResId = R.string.match_stats_dialog_title
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun updateSortChipStyles(selectedChipId: Int) {
        for (i in 0 until chipGroupStatsMatchesSort.childCount) {
            val chip = chipGroupStatsMatchesSort.getChildAt(i) as? Chip ?: continue
            UIHelper.styleSelectionChip(chip, chip.id == selectedChipId)
        }
    }

    companion object {
        fun newInstance(): StatsMatchesFragment {
            return StatsMatchesFragment()
        }
    }
}
