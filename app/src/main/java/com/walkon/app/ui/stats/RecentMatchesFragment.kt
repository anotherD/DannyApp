package com.walkon.app.ui.stats

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.walkon.app.R
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.match.MatchStatsDialog
import com.walkon.app.ui.tournament.TournamentDetailUiEvent
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class RecentMatchesFragment : Fragment(R.layout.fragment_recent_matches) {

    private lateinit var viewModel: CareerStatsViewModel
    private lateinit var adapter: RecentMatchesAdapter
    private lateinit var rvRecentMatches: RecyclerView
    private lateinit var tvEmptyState: TextView
    private lateinit var layoutRecentMatchesLoadingOverlay: View

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewModel = ViewModelProvider(requireActivity())[CareerStatsViewModel::class.java]

        rvRecentMatches = view.findViewById(R.id.rvRecentMatches)
        tvEmptyState = view.findViewById(R.id.tvRecentMatchesEmpty)
        layoutRecentMatchesLoadingOverlay = view.findViewById(R.id.layoutRecentMatchesLoadingOverlay)

        rvRecentMatches.layoutManager = LinearLayoutManager(requireContext())
        adapter = RecentMatchesAdapter { item ->
            viewModel.onMatchClicked(item)
        }
        rvRecentMatches.adapter = adapter
        UIHelper.attachVerticalEdgeFade(rvRecentMatches)

        observeData()
    }

    override fun onResume() {
        super.onResume()
        if (::adapter.isInitialized && adapter.itemCount > 0) {
            adapter.notifyItemRangeChanged(0, adapter.itemCount)
        }
    }

    private fun observeData() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.recentMatches.combine(viewModel.isLoading) { matches, isLoading ->
                        matches to isLoading
                    }.collect { (matches, isLoading) ->
                        if (isLoading && matches.isEmpty()) {
                            UIHelper.bindLoadingOverlay(layoutRecentMatchesLoadingOverlay, isVisible = true, message = getString(R.string.loading))
                            tvEmptyState.visibility = View.GONE
                            rvRecentMatches.visibility = View.GONE
                        } else {
                            UIHelper.bindLoadingOverlay(layoutRecentMatchesLoadingOverlay, isVisible = false)
                            if (matches.isEmpty()) {
                                tvEmptyState.visibility = View.VISIBLE
                                rvRecentMatches.visibility = View.GONE
                            } else {
                                tvEmptyState.visibility = View.GONE
                                rvRecentMatches.visibility = View.VISIBLE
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

    companion object {
        fun newInstance(): RecentMatchesFragment {
            return RecentMatchesFragment()
        }
    }
}
