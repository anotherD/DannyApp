package com.walkon.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.walkon.app.appContainer
import com.walkon.app.data.ScoliaEvent
import kotlinx.coroutines.flow.SharedFlow

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val scoliaRepository = application.appContainer.scoliaRepository
    val scoliaEvents: SharedFlow<ScoliaEvent> = scoliaRepository.scoliaEvents
}
