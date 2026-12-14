package com.walkon.app.ui.oom

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.walkon.app.appContainer
import com.walkon.app.domain.enums.OrderOfMeritType
import com.walkon.app.domain.model.OrderOfMeritEntry
import com.walkon.app.domain.model.OrderOfMeritPlayerBreakdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OrderOfMeritViewModel(application: Application) : AndroidViewModel(application) {

    private val getOrderOfMeritUseCase = application.appContainer.getOrderOfMeritUseCase

    private val _oomEntries = MutableStateFlow<List<OrderOfMeritEntry>>(emptyList())
    val oomEntries: StateFlow<List<OrderOfMeritEntry>> = _oomEntries.asStateFlow()

    private val _ptOomEntries = MutableStateFlow<List<OrderOfMeritEntry>>(emptyList())
    val ptOomEntries: StateFlow<List<OrderOfMeritEntry>> = _ptOomEntries.asStateFlow()

    private val _pcOomEntries = MutableStateFlow<List<OrderOfMeritEntry>>(emptyList())
    val pcOomEntries: StateFlow<List<OrderOfMeritEntry>> = _pcOomEntries.asStateFlow()

    private val _etOomEntries = MutableStateFlow<List<OrderOfMeritEntry>>(emptyList())
    val etOomEntries: StateFlow<List<OrderOfMeritEntry>> = _etOomEntries.asStateFlow()

    private val _selectedOomType = MutableStateFlow(OrderOfMeritType.OOM)
    val selectedOomType: StateFlow<OrderOfMeritType> = _selectedOomType.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    fun selectOomType(type: OrderOfMeritType) {
        _selectedOomType.value = type
    }

    private var currentCareerId: Long = -1L
    private var loadJob: Job? = null

    suspend fun loadPlayerBreakdown(playerId: Long, type: OrderOfMeritType): OrderOfMeritPlayerBreakdown? = withContext(Dispatchers.IO) {
        try {
            require(currentCareerId > 0L) { "Ungültige Karriere-ID: $currentCareerId" }
            getOrderOfMeritUseCase.getPlayerBreakdown(currentCareerId, playerId, type)
        } catch (e: Exception) {
            getApplication<Application>().appContainer.reportError("Spieler-Details laden", e)
            null
        }
    }

    fun loadOrderOfMerit(careerId: Long) {
        if (careerId <= 0L) return
        this.currentCareerId = careerId

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _isLoading.value = true
            try {
                _oomEntries.value = getOrderOfMeritUseCase(careerId, OrderOfMeritType.OOM)
                _ptOomEntries.value = getOrderOfMeritUseCase(careerId, OrderOfMeritType.PT_OOM)
                _pcOomEntries.value = getOrderOfMeritUseCase(careerId, OrderOfMeritType.PC_OOM)
                _etOomEntries.value = getOrderOfMeritUseCase(careerId, OrderOfMeritType.ET_OOM)
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Rangliste laden", e)
            } finally {
                _isLoading.value = false
            }

            launch {
                try {
                    getOrderOfMeritUseCase.observeOrderOfMerit(careerId, OrderOfMeritType.OOM)
                        .collect { _oomEntries.value = it }
                } catch (e: Exception) {
                    getApplication<Application>().appContainer.reportError("Rangliste laden", e)
                }
            }
            launch {
                try {
                    getOrderOfMeritUseCase.observeOrderOfMerit(careerId, OrderOfMeritType.PT_OOM)
                        .collect { _ptOomEntries.value = it }
                } catch (e: Exception) {
                    getApplication<Application>().appContainer.reportError("Rangliste laden", e)
                }
            }
            launch {
                try {
                    getOrderOfMeritUseCase.observeOrderOfMerit(careerId, OrderOfMeritType.PC_OOM)
                        .collect { _pcOomEntries.value = it }
                } catch (e: Exception) {
                    getApplication<Application>().appContainer.reportError("Rangliste laden", e)
                }
            }
            launch {
                try {
                    getOrderOfMeritUseCase.observeOrderOfMerit(careerId, OrderOfMeritType.ET_OOM)
                        .collect { _etOomEntries.value = it }
                } catch (e: Exception) {
                    getApplication<Application>().appContainer.reportError("Rangliste laden", e)
                }
            }
        }
    }
}
