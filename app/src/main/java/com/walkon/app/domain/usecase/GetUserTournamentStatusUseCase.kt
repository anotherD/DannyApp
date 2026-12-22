package com.walkon.app.domain.usecase

import com.walkon.app.data.db.Tournament
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.model.TournamentProgressState
import com.walkon.app.domain.model.UserTournamentStatus

class GetUserTournamentStatusUseCase(
    private val tournamentQualificationUseCase: TournamentQualificationUseCase,
    private val calculateGroupStandingsUseCase: CalculateGroupStandingsUseCase
) {
    suspend operator fun invoke(
        careerId: Long,
        tournament: Tournament,
        tournamentMatches: List<TournamentMatch>,
        seasonTournaments: List<Tournament>,
        progressState: TournamentProgressState?
    ): UserTournamentStatus {
        val event = TournamentEvent.valueOf(tournament.type)
        val roundKeySequence = QualificationHelper.getRoundSequenceKeys(event, tournamentMatches)

        val preferredMatch = progressState?.nextPlayableUserMatchId?.let { matchId ->
            tournamentMatches.find { it.id == matchId }
        }
        val nextMatchEntity = preferredMatch ?: findFirstOpenFixedUserMatch(
            matches = tournamentMatches,
            roundKeySequence = roundKeySequence
        )

        if (nextMatchEntity != null) {
            return UserTournamentStatus.NextFixedMatch(nextMatchEntity)
        }

        val userMatches = tournamentMatches
            .filter { it.player1Id == USER_ID || it.player2Id == USER_ID }
            .sortedWith(
                compareBy<TournamentMatch> { match ->
                    roundKeySequence.indexOf(match.round).takeIf { it >= 0 } ?: Int.MAX_VALUE
                }.thenBy { it.matchIndex }
            )

        if (userMatches.isNotEmpty()) {
            val koLossMatch = userMatches.lastOrNull { match ->
                match.round != TournamentRound.GROUP.name &&
                    match.isCompleted &&
                    match.winnerId != null &&
                    match.winnerId != USER_ID
            }
            if (koLossMatch != null) {
                return UserTournamentStatus.Eliminated(koLossMatch.round)
            }

            if (event == TournamentEvent.GRAND_SLAM_OF_DARTS &&
                userMatches.all { it.round == TournamentRound.GROUP.name }
            ) {
                val hasOpenGroupMatch = userMatches.any { !it.isCompleted }
                if (hasOpenGroupMatch) {
                    return UserTournamentStatus.NextRound(TournamentRound.GROUP.name)
                }

                val userGroupName = userMatches.firstNotNullOfOrNull { it.groupName }
                if (userGroupName != null) {
                    val groupMatches = tournamentMatches.filter {
                        it.round == TournamentRound.GROUP.name && it.groupName == userGroupName
                    }
                    if (groupMatches.size == 3 && groupMatches.all { it.isCompleted }) {
                        val standingsByGroup = calculateGroupStandingsUseCase(groupMatches)
                        val userRank = standingsByGroup[userGroupName]
                            ?.find { it.playerId == USER_ID }
                            ?.rank
                        if (userRank == 2 || userRank == 3) {
                            return UserTournamentStatus.Eliminated(TournamentRound.GROUP.name)
                        }
                        if (userRank == 1) {
                            val nextRoundKey = roundKeySequence.getOrNull(
                                roundKeySequence.indexOf(TournamentRound.GROUP.name) + 1
                            ) ?: TournamentRound.L16.name
                            return UserTournamentStatus.NextRound(nextRoundKey)
                        }
                    }
                }
                return UserTournamentStatus.NextRound(TournamentRound.GROUP.name)
            }

            val openPlaceholderMatch = userMatches.firstOrNull { !it.isCompleted }
            if (openPlaceholderMatch != null) {
                return UserTournamentStatus.NextRound(openPlaceholderMatch.round)
            }

            val lastWonMatch = userMatches.lastOrNull { it.isCompleted && it.winnerId == USER_ID }
            if (lastWonMatch != null) {
                val lastWonIdx = roundKeySequence.indexOf(lastWonMatch.round)
                val nextRoundKey = if (lastWonIdx >= 0) roundKeySequence.getOrNull(lastWonIdx + 1) else null
                if (nextRoundKey != null) {
                    return UserTournamentStatus.NextRound(nextRoundKey)
                }
                return if (event.isQualifier) {
                    UserTournamentStatus.AlreadyQualified
                } else {
                    UserTournamentStatus.Winner
                }
            }
        }

        val previewParticipants = tournamentQualificationUseCase.getPreviewParticipants(
            tournament = tournament,
            seasonId = tournament.seasonId,
            careerId = careerId
        ).participants
        val userParticipant = previewParticipants.find { it.playerId == USER_ID }
        if (userParticipant != null) {
            val resolvedEntryRound = event.resolveInitialPlacement(userParticipant.qualificationType).first
            val entryRound = if (resolvedEntryRound == TournamentRound.GROUP_3RD) {
                TournamentRound.GROUP
            } else {
                resolvedEntryRound
            }
            return UserTournamentStatus.NextRound(entryRound.name)
        }

        if (event.isQualifier) {
            val mainTournament = tournamentQualificationUseCase.preQualifyMainTournamentUseCase
                .findMainTournamentForQualifier(tournament, seasonTournaments)
            val mainParticipants = tournamentQualificationUseCase.getPreviewParticipants(
                tournament = mainTournament,
                seasonId = tournament.seasonId,
                careerId = careerId
            ).participants
            if (mainParticipants.any { it.playerId == USER_ID }) {
                return UserTournamentStatus.AlreadyQualified
            }
        }

        return UserTournamentStatus.NotQualified
    }

    private fun findFirstOpenFixedUserMatch(
        matches: List<TournamentMatch>,
        roundKeySequence: List<String>
    ): TournamentMatch? {
        return matches
            .asSequence()
            .filter { match ->
                !match.isCompleted &&
                    (match.player1Id == USER_ID || match.player2Id == USER_ID) &&
                    (match.player1Id == USER_ID || match.player1Id > 0L) &&
                    (match.player2Id == USER_ID || match.player2Id > 0L)
            }
            .sortedWith(
                compareBy<TournamentMatch> { match ->
                    roundKeySequence.indexOf(match.round).takeIf { it >= 0 } ?: Int.MAX_VALUE
                }.thenBy { it.matchIndex }
            )
            .firstOrNull()
    }
}
