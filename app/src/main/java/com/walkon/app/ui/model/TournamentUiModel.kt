package com.walkon.app.ui.model

import com.walkon.app.data.db.Tournament
import com.walkon.app.domain.model.TournamentAdvanceAction
import com.walkon.app.ui.enums.TournamentStatus

data class TournamentUiModel(
    val tournament: Tournament,
    val status: TournamentStatus,
    val isNextPlanned: Boolean,
    val winnerName: String?,
    val qualifierWinners: List<PlayerUiInfo>?,
    val userReachedRound: String?,
    val activeRoundName: String?,
    val nextUserMatch: MatchUiModel? = null,
    val advanceAction: TournamentAdvanceAction? = null,
    val userTournamentStatusText: String? = null
)
