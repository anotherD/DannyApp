package com.walkon.app.ui.stats

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.StateFlow

class CareerStatsViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {
    val selectedTab: StateFlow<Int> = savedStateHandle.getStateFlow("state_selected_tab", 0)

    fun selectTab(tabIndex: Int) {
        savedStateHandle["state_selected_tab"] = tabIndex
    }
}
