package com.danny.dannyapp.ui.settings

import android.os.Bundle
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.danny.dannyapp.R
import com.danny.dannyapp.domain.usecase.GetPlayersUseCase
import com.danny.dannyapp.ui.BaseActivity
import com.danny.dannyapp.ui.UIHelper
import com.danny.dannyapp.ui.navigation.AppScreen
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Activity for configuring and viewing players in settings, supporting sorting.
 */
class SettingsPlayersActivity : BaseActivity() {

    private lateinit var getPlayersUseCase: GetPlayersUseCase
    private lateinit var playerAdapter: SettingsPlayerAdapter
    private lateinit var rvPlayers: RecyclerView
    private lateinit var tvEmptyPlayers: TextView
    private lateinit var chipGroupSort: ChipGroup
    private lateinit var chipSortSkill: Chip
    private lateinit var chipSortName: Chip

    private var observePlayersJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_config_players)
        setupNavigationToolbar(AppScreen.SETTINGS_PLAYERS, rootViewId = R.id.playersMain)

        getPlayersUseCase = appContainer.getPlayersUseCase

        rvPlayers = findViewById(R.id.rvPlayers)
        tvEmptyPlayers = findViewById(R.id.tvEmptyPlayers)
        chipGroupSort = findViewById(R.id.chipGroupSort)
        chipSortSkill = findViewById(R.id.chipSortSkill)
        chipSortName = findViewById(R.id.chipSortName)

        rvPlayers.layoutManager = LinearLayoutManager(this)
        playerAdapter = SettingsPlayerAdapter()
        rvPlayers.adapter = playerAdapter

        updateSortChipStyles(chipGroupSort.checkedChipId)

        chipGroupSort.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            updateSortChipStyles(checkedId)
            observePlayers(sortBySkill = checkedId == R.id.chipSortSkill)
        }

        observePlayers(sortBySkill = true)
    }

    private fun updateSortChipStyles(selectedChipId: Int) {
        UIHelper.styleSelectionChip(chipSortSkill, selectedChipId == R.id.chipSortSkill)
        UIHelper.styleSelectionChip(chipSortName, selectedChipId == R.id.chipSortName)
    }

    private fun observePlayers(sortBySkill: Boolean) {
        observePlayersJob?.cancel()
        observePlayersJob = lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val playerFlow = if (sortBySkill) {
                    getPlayersUseCase.observePlayersSortedBySkill()
                } else {
                    getPlayersUseCase.observePlayersSortedByName()
                }
                playerFlow.collect { players ->
                    playerAdapter.submitList(players)
                    if (players.isEmpty()) {
                        rvPlayers.visibility = RecyclerView.GONE
                        tvEmptyPlayers.visibility = TextView.VISIBLE
                    } else {
                        rvPlayers.visibility = RecyclerView.VISIBLE
                        tvEmptyPlayers.visibility = TextView.GONE
                    }
                }
            }
        }
    }
}
