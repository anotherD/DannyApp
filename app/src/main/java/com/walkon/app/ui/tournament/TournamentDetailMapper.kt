package com.walkon.app.ui.tournament

import android.content.Context
import com.walkon.app.R
import com.walkon.app.data.db.CareerWithProfile
import com.walkon.app.data.db.PLACEHOLDER_GROUP_WINNER_BASE_ID
import com.walkon.app.data.db.PLACEHOLDER_GROUP_WINNER_MIN_ID
import com.walkon.app.data.db.PLACEHOLDER_OPEN_DRAW_ID
import com.walkon.app.data.db.PLACEHOLDER_PREVIOUS_WINNER_ID
import com.walkon.app.data.db.Player
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.config.TournamentConfigLoader
import com.walkon.app.domain.enums.MatchDistancePreset
import com.walkon.app.domain.enums.MatchFormatType
import com.walkon.app.domain.enums.SkillLevel
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.model.GroupStandingEntry
import com.walkon.app.domain.model.MatchDistance
import com.walkon.app.domain.usecase.BracketGenerator
import com.walkon.app.domain.usecase.ParticipantPreviewResult
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.EntrantGroupInfo
import com.walkon.app.ui.model.GrandSlamGroupItem
import com.walkon.app.ui.model.MatchUiModel
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.model.PrizeMoneyItem
import java.util.Locale

/**
 * UI-Datenmodell für die Teilnehmer-Vorschau eines Turniers.
 */
data class ParticipantPreviewUiData(
    val participantGroups: List<EntrantGroupInfo>,
    val isParticipantsFrozen: Boolean,
    val openQualifierSlotsText: String?
)

/**
 * Mapper helper providing stateless mapping, formatting and placeholder resolution methods
 * for tournament details UI.
 */
object TournamentDetailMapper {

    /**
     * Resolves placeholder player names for TBD open draws or previous round winners.
     */
    fun resolvePlaceholderPlayerName(
        context: Context,
        playerId: Long,
        matchIndex: Int,
        isPlayer1: Boolean,
        event: TournamentEvent,
        roundKey: String
    ): String? {
        return when {
            playerId == PLACEHOLDER_OPEN_DRAW_ID -> {
                if (event.isQualifier) {
                    context.getString(R.string.match_bye)
                } else {
                    context.getString(R.string.match_tbd_open_draw)
                }
            }
            playerId == PLACEHOLDER_PREVIOUS_WINNER_ID -> {
                if (event == TournamentEvent.GRAND_SLAM_OF_DARTS && roundKey == TournamentRound.GROUP.name) {
                    context.getString(R.string.match_tbd_open_draw)
                } else if (event == TournamentEvent.EUROPEAN_TOUR && roundKey == TournamentRound.L32.name) {
                    if (isPlayer1) {
                        val seedOrder = BracketGenerator.BRACKET_SEED_ORDER_16
                        val seedRank = seedOrder[matchIndex] + 1
                        context.getString(R.string.tournament_placeholder_top16_seed, seedRank)
                    } else {
                        val seedOrder = BracketGenerator.BRACKET_SEED_ORDER_16
                        val seedIndex = seedOrder[matchIndex]
                        val sourceLabel = "${TournamentUiHelper.getRoundPrefix(TournamentRound.L48.name)}-${16 - seedIndex}"
                        context.getString(R.string.tournament_placeholder_winner, sourceLabel)
                    }
                } else {
                    val sequence = event.getRoundSequence()
                    val currentIndex = sequence.indexOfFirst { round -> round.name == roundKey }
                    val prevRoundKey = if (currentIndex > 0) sequence[currentIndex - 1].name else roundKey
                    val sourceLabel = "${TournamentUiHelper.getRoundPrefix(prevRoundKey)}-${2 * matchIndex + if (isPlayer1) 1 else 2}"
                    context.getString(R.string.tournament_placeholder_winner, sourceLabel)
                }
            }
            playerId <= PLACEHOLDER_GROUP_WINNER_BASE_ID && playerId > PLACEHOLDER_GROUP_WINNER_MIN_ID -> {
                val groupIndex = (PLACEHOLDER_GROUP_WINNER_BASE_ID - playerId).toInt()
                val groupLetter = ('A' + groupIndex).toString()
                context.getString(R.string.grand_slam_group_winner_format, groupLetter)
            }
            playerId < 0L && playerId != USER_ID -> {
                context.getString(R.string.match_tbd_open_draw)
            }
            else -> null
        }
    }

    /**
     * Creates a [MatchUiModel] from a [TournamentMatch] entity.
     */
    fun createMatchUiModel(
        context: Context,
        match: TournamentMatch,
        careerWithProfile: CareerWithProfile,
        allPlayersMap: Map<Long, Player>,
        roundKey: String,
        event: TournamentEvent,
        seededPlayerMap: Map<Long, Int> = emptyMap()
    ): MatchUiModel {
        val isP1User = (match.player1Id == USER_ID)
        val isP2User = (match.player2Id == USER_ID)
        val isUserMatch = isP1User || isP2User

        val p1Placeholder = resolvePlaceholderPlayerName(context, match.player1Id, match.matchIndex, true, event, roundKey)
        val p1Seed = if (match.player1Id > 0L || match.player1Id == USER_ID) {
            seededPlayerMap[match.player1Id]
        } else {
            null
        }
        val player1 = if (p1Placeholder != null) {
            PlayerUiInfo(
                id = match.player1Id,
                name = p1Placeholder,
                seed = p1Seed,
                skill = SkillLevel.DEFAULT.value
            )
        } else {
            UIHelper.resolvePlayerUiInfo(match.player1Id, allPlayersMap[match.player1Id], careerWithProfile, p1Seed)
        }

        val p2Placeholder = resolvePlaceholderPlayerName(context, match.player2Id, match.matchIndex, false, event, roundKey)
        val p2Seed = if (match.player2Id > 0L || match.player2Id == USER_ID) {
            seededPlayerMap[match.player2Id]
        } else {
            null
        }
        val player2 = if (p2Placeholder != null) {
            PlayerUiInfo(
                id = match.player2Id,
                name = p2Placeholder,
                seed = p2Seed,
                skill = SkillLevel.DEFAULT.value
            )
        } else {
            UIHelper.resolvePlayerUiInfo(match.player2Id, allPlayersMap[match.player2Id], careerWithProfile, p2Seed)
        }

        val scoreText = if (match.isCompleted) "${match.player1Score} : ${match.player2Score}" else "- : -"
        val roundDisplayName = TournamentUiHelper.getDisplayRoundName(roundKey, context)

        return MatchUiModel(
            match = match,
            player1 = player1,
            player2 = player2,
            isUserMatch = isUserMatch,
            isCompleted = match.isCompleted,
            winnerId = match.winnerId,
            scoreText = scoreText,
            roundDisplayName = roundDisplayName
        )
    }

    /**
     * Formats the match distance for display.
     */
    fun formatMatchDistance(context: Context, dist: MatchDistance): String {
        val formatText = when (dist.format) {
            MatchFormatType.LEGS -> context.getString(R.string.match_format_legs)
            MatchFormatType.SETS_BEST_OF_5_LEGS -> context.getString(R.string.match_format_sets_5legs)
            MatchFormatType.SETS_BEST_OF_3_LEGS -> context.getString(R.string.match_format_sets_3legs)
            MatchFormatType.SETS_DOUBLE_IN_OUT -> context.getString(R.string.match_format_sets_double_in_out)
        }
        val clearText = if (dist.twoClearLegsRule) context.getString(R.string.match_format_two_clear_legs) else ""
        return context.getString(R.string.match_format_best_of, dist.bestOf, formatText, clearText)
    }

    /**
     * Builds prize money and match distance items for the tournament info dialog.
     */
    fun buildPrizeMoneyItems(
        context: Context,
        event: TournamentEvent,
        sequence: List<TournamentRound>,
        preset: MatchDistancePreset = MatchDistancePreset.DEFAULT,
        eventRulesOverride: Map<TournamentEvent, TournamentConfigLoader.EventRuleConfig>? = null
    ): List<PrizeMoneyItem> {
        val reversedSequence = sequence.reversed()
        val roundItems = reversedSequence.flatMap { round ->
            if (event == TournamentEvent.GRAND_SLAM_OF_DARTS && round == TournamentRound.GROUP) {
                val groupDistanceText = formatMatchDistance(context, event.getMatchDistance(TournamentRound.GROUP, preset, eventRulesOverride = eventRulesOverride))
                listOf(TournamentRound.GROUP_2ND, TournamentRound.GROUP_3RD).map { groupPlacementRound ->
                    val prize = event.getRankingPrizeMoney(groupPlacementRound, eventRulesOverride = eventRulesOverride)
                    val prizeText = if (prize > 0) "£%,d".format(Locale.US, prize.toLong()) else "£0"
                    PrizeMoneyItem(
                        roundName = TournamentUiHelper.getDisplayRoundName(groupPlacementRound.name, context),
                        matchDistanceText = groupDistanceText,
                        prizeMoneyText = prizeText
                    )
                }
            } else {
                val prize = event.getRankingPrizeMoney(round, eventRulesOverride = eventRulesOverride)
                val prizeText = if (prize > 0) "£%,d".format(Locale.US, prize.toLong()) else "£0"
                val distance = event.getMatchDistance(round, preset, eventRulesOverride = eventRulesOverride)
                listOf(
                    PrizeMoneyItem(
                        roundName = TournamentUiHelper.getDisplayRoundName(round.name, context),
                        matchDistanceText = formatMatchDistance(context, distance),
                        prizeMoneyText = prizeText
                    )
                )
            }
        }
        if (event.isQualifier) {
            return roundItems
        }

        val winnerPrize = event.getRankingPrizeMoney(TournamentRound.WINNER, eventRulesOverride = eventRulesOverride)
        val winnerPrizeText = if (winnerPrize > 0) "£%,d".format(Locale.US, winnerPrize.toLong()) else "£0"
        val winnerDistance = event.getMatchDistance(TournamentRound.F, preset, eventRulesOverride = eventRulesOverride)
        val winnerItem = PrizeMoneyItem(
            roundName = TournamentUiHelper.getDisplayRoundName(TournamentRound.WINNER.name, context),
            matchDistanceText = formatMatchDistance(context, winnerDistance),
            prizeMoneyText = winnerPrizeText
        )
        return listOf(winnerItem) + roundItems
    }

    /**
     * Maps domain group standings to [GrandSlamGroupItem] UI models.
     */
    fun mapGrandSlamGroupStandings(
        standingsByGroup: Map<String, List<GroupStandingEntry>>,
        careerWithProfile: CareerWithProfile,
        allPlayersMap: Map<Long, Player>,
        seededPlayerMap: Map<Long, Int>
    ): Map<String, List<GrandSlamGroupItem>> {
        return ('A'..'P').mapNotNull { groupChar ->
            val groupLetter = groupChar.toString()
            val entries = standingsByGroup[groupLetter] ?: return@mapNotNull null
            val items = entries.map { entry ->
                require(entry.playerId > 0L || entry.playerId == USER_ID) {
                    "Ungültige Spieler-ID ${entry.playerId} in Grand-Slam-Gruppentabelle (Gruppe $groupLetter)"
                }
                val playerSeed = seededPlayerMap[entry.playerId]
                val playerUiInfo = UIHelper.resolvePlayerUiInfo(
                    playerId = entry.playerId,
                    player = allPlayersMap[entry.playerId],
                    careerWithProfile = careerWithProfile,
                    seed = playerSeed
                )
                GrandSlamGroupItem(
                    rank = entry.rank,
                    player = playerUiInfo,
                    played = entry.played,
                    legDiff = entry.legDiff,
                    points = entry.points
                )
            }
            groupLetter to items
        }.toMap()
    }

    /**
     * Liefert den angezeigten Titel für den Qualifikationstyp.
     */
    fun getQualificationGroupTitle(context: Context, qualificationType: String): String {
        val resId = when (qualificationType) {
            "OOM" -> R.string.qualification_group_oom
            "PT_OOM" -> R.string.qualification_group_pt_oom
            "PC_OOM" -> R.string.qualification_group_pc_oom
            "ET_OOM" -> R.string.qualification_group_et_oom
            "HOST_NATION" -> R.string.qualification_group_host_nation
            "QUALIFIER" -> R.string.qualification_group_qualifier
            "TOUR_CARD" -> R.string.qualification_group_tour_card
            "OOM_TOP_32" -> R.string.qualification_group_oom_top_32
            "OOM_33_64" -> R.string.qualification_group_oom_33_64
            "OOM_65_96" -> R.string.qualification_group_oom_65_96
            "OOM_97_128" -> R.string.qualification_group_oom_97_128
            "MAJOR" -> R.string.qualification_group_major
            "ADDITIONAL" -> R.string.qualification_group_additional
            "PRO_TOUR_WINNER" -> R.string.qualification_group_pro_tour_winner
            else -> R.string.qualification_group_qualifier
        }
        return context.getString(resId)
    }

    /**
     * Baut die Teilnehmer-Preview-Daten für ein Turnier auf.
     */
    fun buildParticipantPreviewUiData(
        context: Context,
        event: TournamentEvent,
        previewResult: ParticipantPreviewResult,
        allPlayersMap: Map<Long, Player>,
        careerWithProfile: CareerWithProfile
    ): ParticipantPreviewUiData {
        val groupedParticipants = previewResult.participants.groupBy { it.qualificationType }
        val participantGroups = groupedParticipants.map { (qualType, participants) ->
            val title = getQualificationGroupTitle(context, qualType)
            val playerUiInfos = participants.map { participant ->
                UIHelper.resolvePlayerUiInfo(
                    playerId = participant.playerId,
                    player = allPlayersMap[participant.playerId],
                    careerWithProfile = careerWithProfile,
                    seed = participant.seedNumber
                )
            }.sortedWith(compareBy<PlayerUiInfo> { it.seed ?: Int.MAX_VALUE }.thenBy { it.name })

            EntrantGroupInfo(title = title, players = playerUiInfos)
        }

        val targetCount = event.targetParticipantCount
        val missingSlots = targetCount - previewResult.participants.size
        val openQualifierSlotsText = if (missingSlots > 0) {
            if (event == TournamentEvent.GRAND_SLAM_OF_DARTS && !previewResult.isFrozen) {
                context.getString(R.string.tournament_info_open_grand_slam_slots, missingSlots)
            } else if (event.qualifierEventForMain != null) {
                val qualifierName = when (event.qualifierEventForMain) {
                    TournamentEvent.QUALIFIER_ET -> context.getString(R.string.qualifier_name_et)
                    TournamentEvent.QUALIFIER_GRAND_SLAM -> context.getString(R.string.qualifier_name_grand_slam)
                    TournamentEvent.QUALIFIER_WM -> context.getString(R.string.qualifier_name_wm)
                    TournamentEvent.QUALIFIER_WORLD_MASTERS -> context.getString(R.string.qualifier_name_world_masters)
                    else -> null
                }
                if (qualifierName != null) {
                    if (missingSlots == 1) {
                        context.getString(R.string.tournament_info_open_qualifier_slot_single, qualifierName)
                    } else {
                        context.getString(R.string.tournament_info_open_qualifier_slots, missingSlots, qualifierName)
                    }
                } else null
            } else null
        } else null

        return ParticipantPreviewUiData(
            participantGroups = participantGroups,
            isParticipantsFrozen = previewResult.isFrozen,
            openQualifierSlotsText = openQualifierSlotsText
        )
    }

    /**
     * Wandelt die Datenbank-Matches einer Runde in UI-Modelle um.
     */
    fun buildRoundMatchUiModels(
        context: Context,
        matches: List<TournamentMatch>,
        roundKey: String,
        event: TournamentEvent,
        careerWithProfile: CareerWithProfile,
        allPlayersMap: Map<Long, Player>,
        seededPlayerMap: Map<Long, Int>
    ): List<MatchUiModel> {
        return matches.map { match ->
            createMatchUiModel(
                context = context,
                match = match,
                careerWithProfile = careerWithProfile,
                allPlayersMap = allPlayersMap,
                roundKey = roundKey,
                event = event,
                seededPlayerMap = seededPlayerMap
            )
        }
    }

    /**
     * Erzeugt die komplette Runden-Matrix für den Turnierbaum (Bracket).
     */
    fun buildAllRoundsMatches(
        context: Context,
        availableRounds: List<String>,
        allMatches: List<TournamentMatch>,
        event: TournamentEvent,
        careerWithProfile: CareerWithProfile,
        allPlayersMap: Map<Long, Player>,
        seededPlayerMap: Map<Long, Int>
    ): List<List<MatchUiModel>> {
        return availableRounds.map { roundKey ->
            buildRoundMatchUiModels(
                context = context,
                matches = allMatches.filter { it.round == roundKey },
                roundKey = roundKey,
                event = event,
                careerWithProfile = careerWithProfile,
                allPlayersMap = allPlayersMap,
                seededPlayerMap = seededPlayerMap
            )
        }
    }

    /**
     * Sortiert bei Turnieren mit offener Auslosung (UK_OPEN, EUROPEAN_OPEN) die Rundenmatches
     * für die Turnierbaum-Ansicht (Bracket), sodass jedes Match direkt neben seinem ausgelosten
     * Ziel-Match in der Folgerunde steht und die Verbindungslinien kreuzungsfrei verlaufen.
     */
    fun orderOpenDrawRoundsForBracket(
        event: TournamentEvent,
        allRoundsMatches: List<List<MatchUiModel>>
    ): List<List<MatchUiModel>> {
        if (event != TournamentEvent.UK_OPEN && event != TournamentEvent.EUROPEAN_OPEN) {
            return allRoundsMatches
        }

        val result = allRoundsMatches.map { it.toList() }.toMutableList()

        for (roundIdx in result.lastIndex - 1 downTo 0) {
            val currentList = result[roundIdx]
            val nextList = result[roundIdx + 1]
            if (currentList.isEmpty() || nextList.isEmpty()) {
                continue
            }

            val byWinnerId = currentList.mapNotNull { model ->
                model.winnerId?.takeIf { it > 0L || it == USER_ID }?.let { it to model }
            }.toMap()

            val orderedCurrent = mutableListOf<MatchUiModel>()
            for (nextMatch in nextList) {
                val p1Match = byWinnerId[nextMatch.match.player1Id]
                if (p1Match != null && p1Match !in orderedCurrent) {
                    orderedCurrent.add(p1Match)
                }
                val p2Match = byWinnerId[nextMatch.match.player2Id]
                if (p2Match != null && p2Match !in orderedCurrent) {
                    orderedCurrent.add(p2Match)
                }
            }

            for (matchModel in currentList) {
                if (matchModel !in orderedCurrent) {
                    orderedCurrent.add(matchModel)
                }
            }

            result[roundIdx] = orderedCurrent
        }

        return result
    }
}
