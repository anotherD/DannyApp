package com.walkon.app.ui.tournament

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DimenRes
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.walkon.app.R
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.usecase.AdvanceTournamentRoundUseCase
import com.walkon.app.domain.usecase.EntrantGroupDomainData
import com.walkon.app.domain.usecase.EntrantGroupType
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.enums.RoundStatus
import com.walkon.app.ui.model.EntrantGroupInfo
import com.walkon.app.ui.model.MatchUiModel
import com.walkon.app.ui.model.PlayerUiInfo
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/**
 * UI helper class for [TournamentDetailActivity] to render open draw entrants,
 * manage qualifier boards, filter matches, and handle horizontal swipe gestures.
 */
object TournamentDetailUiHelper {

    /**
     * Renders open draw entrant groups (UK Open / European Open) into the given container layout.
     */
    fun renderOpenDrawEntrants(
        context: Context,
        container: LinearLayout,
        groups: List<EntrantGroupInfo>,
        isPreliminary: Boolean = false,
        columns: Int = 2,
        @DimenRes groupTitleTextSizeResId: Int? = null,
        @DimenRes playerTextSizeResId: Int? = null,
        onPlayerClick: ((Long) -> Unit)? = null
    ) {
        require(columns in 1..2) { "columns muss 1 oder 2 sein, war: $columns" }
        container.visibility = View.VISIBLE
        container.removeAllViews()
        groups.forEachIndexed { groupIndex, group ->
            val groupView = LayoutInflater.from(context).inflate(R.layout.item_entrant_group, container, false)
            val tvGroupTitle = groupView.findViewById<TextView>(R.id.tvEntrantGroupTitle)
            val divider = groupView.findViewById<View>(R.id.dividerEntrantGroup)

            tvGroupTitle.text = group.title
            if (groupTitleTextSizeResId != null) {
                tvGroupTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, context.resources.getDimension(groupTitleTextSizeResId))
            }
            if (groupIndex == 0) {
                divider.visibility = View.GONE
            } else {
                divider.visibility = View.VISIBLE
            }
            container.addView(groupView)

            group.players.chunked(columns).forEach { rowPlayers ->
                val rowView = LayoutInflater.from(context).inflate(R.layout.item_entrant_row, container, false)
                val tvPlayerLeft = rowView.findViewById<TextView>(R.id.tvEntrantPlayerLeft)
                val tvPlayerRight = rowView.findViewById<TextView>(R.id.tvEntrantPlayerRight)

                if (playerTextSizeResId != null) {
                    val playerTextSizePx = context.resources.getDimension(playerTextSizeResId)
                    tvPlayerLeft.setTextSize(TypedValue.COMPLEX_UNIT_PX, playerTextSizePx)
                    if (columns == 2) {
                        tvPlayerRight.setTextSize(TypedValue.COMPLEX_UNIT_PX, playerTextSizePx)
                    }
                }

                if (columns == 1) {
                    (tvPlayerLeft.layoutParams as? ViewGroup.MarginLayoutParams)?.marginEnd = 0
                    tvPlayerRight.visibility = View.GONE
                    tvPlayerRight.setOnClickListener(null)
                }

                if (rowPlayers.isNotEmpty()) {
                    val leftPlayer = rowPlayers[0]
                    tvPlayerLeft.alpha = if (isPreliminary) 0.72f else 1.0f
                    UIHelper.bindSmartPlayerName(tvPlayerLeft, leftPlayer)
                    if (leftPlayer.id == USER_ID) {
                        tvPlayerLeft.setTextColor(ContextCompat.getColor(context, R.color.rot_sehr_hell))
                        tvPlayerLeft.setTypeface(null, Typeface.BOLD)
                    } else {
                        tvPlayerLeft.setTextColor(
                            MaterialColors.getColor(
                                tvPlayerLeft,
                                com.google.android.material.R.attr.colorOnSurfaceVariant,
                                ContextCompat.getColor(context, R.color.grau_text_gedaempft)
                            )
                        )
                        tvPlayerLeft.setTypeface(null, Typeface.NORMAL)
                    }
                    if (onPlayerClick != null && (leftPlayer.id > 0L || leftPlayer.id == USER_ID)) {
                        tvPlayerLeft.setOnClickListener { onPlayerClick(leftPlayer.id) }
                    } else {
                        tvPlayerLeft.setOnClickListener(null)
                    }
                } else {
                    tvPlayerLeft.setOnClickListener(null)
                }

                if (columns == 2) {
                    if (rowPlayers.size > 1) {
                        val rightPlayer = rowPlayers[1]
                        tvPlayerRight.alpha = if (isPreliminary) 0.72f else 1.0f
                        UIHelper.bindSmartPlayerName(tvPlayerRight, rightPlayer)
                        if (rightPlayer.id == USER_ID) {
                            tvPlayerRight.setTextColor(ContextCompat.getColor(context, R.color.rot_sehr_hell))
                            tvPlayerRight.setTypeface(null, Typeface.BOLD)
                        } else {
                            tvPlayerRight.setTextColor(
                                MaterialColors.getColor(
                                    tvPlayerRight,
                                    com.google.android.material.R.attr.colorOnSurfaceVariant,
                                    ContextCompat.getColor(context, R.color.grau_text_gedaempft)
                                )
                            )
                            tvPlayerRight.setTypeface(null, Typeface.NORMAL)
                        }
                        tvPlayerRight.visibility = View.VISIBLE
                        if (onPlayerClick != null && (rightPlayer.id > 0L || rightPlayer.id == USER_ID)) {
                            tvPlayerRight.setOnClickListener { onPlayerClick(rightPlayer.id) }
                        } else {
                            tvPlayerRight.setOnClickListener(null)
                        }
                    } else {
                        tvPlayerRight.visibility = View.INVISIBLE
                        tvPlayerRight.setOnClickListener(null)
                    }
                }

                container.addView(rowView)
            }
        }
    }

    /**
     * Data class representing the location of a user match within tournament rounds.
     */
    data class UserMatchLocation(
        val roundIndex: Int,
        val groupIndex: Int?,
        val matchIndexInList: Int
    )

    /**
     * Finds the last round and match location where the user participated.
     */
    fun findLastUserMatchLocation(
        availableRounds: List<String>,
        allRoundsMatches: List<List<MatchUiModel>>,
        availableGroups: List<String> = emptyList()
    ): UserMatchLocation? {
        for (roundIndex in allRoundsMatches.indices.reversed()) {
            val roundMatches = allRoundsMatches[roundIndex]
            val userMatch = roundMatches.findLast { it.isUserMatch || it.match.player1Id == USER_ID || it.match.player2Id == USER_ID }
            if (userMatch != null) {
                if (availableRounds.getOrNull(roundIndex) == TournamentRound.GROUP.name && availableGroups.isNotEmpty()) {
                    val groupName = userMatch.match.groupName
                    val groupIndex = availableGroups.indexOf(groupName).takeIf { it >= 0 } ?: 0
                    val groupMatches = roundMatches.filter { it.match.groupName == availableGroups[groupIndex] }
                    val matchIndexInGroup = groupMatches.indexOfFirst { it.match.id == userMatch.match.id }.coerceAtLeast(0)
                    return UserMatchLocation(roundIndex, groupIndex, matchIndexInGroup)
                } else {
                    val matchIndexInRound = roundMatches.indexOfFirst { it.match.id == userMatch.match.id }.coerceAtLeast(0)
                    return UserMatchLocation(roundIndex, null, matchIndexInRound)
                }
            }
        }
        return null
    }

    /**
     * Returns the number of qualifier boards for the given tournament event.
     */
    fun getQualifierBoardCount(event: TournamentEvent): Int {
        if (!event.isQualifier) return 0
        return when (event) {
            TournamentEvent.QUALIFIER_ET -> 10
            TournamentEvent.QUALIFIER_GRAND_SLAM, TournamentEvent.QUALIFIER_WORLD_MASTERS -> 8
            TournamentEvent.QUALIFIER_WM -> 2
            else -> 8
        }
    }

    fun getQualifierBoardCountFromMatches(event: TournamentEvent, allMatches: List<TournamentMatch>): Int {
        val qualFinal = allMatches.filter { it.round == TournamentRound.QUAL_FINAL.name }
        if (qualFinal.isNotEmpty()) return qualFinal.size
        return getQualifierBoardCount(event)
    }

    fun getQualifierBoardCountFromRounds(event: TournamentEvent, allRoundsMatches: List<List<MatchUiModel>>): Int {
        val matches = allRoundsMatches.flatten().map { it.match }
        return getQualifierBoardCountFromMatches(event, matches)
    }

    /**
     * Determines the default board index for the user's match, or -1 if none found.
     */
    fun findDefaultBoardIndex(allRoundsMatches: List<List<MatchUiModel>>, boardCount: Int): Int {
        val userMatch = allRoundsMatches.flatten().find { it.isUserMatch }
        if (userMatch != null) {
            val roundKey = userMatch.match.round
            val mIdx = userMatch.match.matchIndex
            val qualR1Models = allRoundsMatches.firstOrNull { list ->
                list.firstOrNull()?.match?.round == TournamentRound.QUAL_R1.name
            } ?: emptyList()
            val qualR1Matches = qualR1Models.map { it.match }
            require(qualR1Matches.isNotEmpty() && boardCount > 0) {
                "Qualifier R1 matches must not be empty and boardCount must be > 0"
            }
            val r1MatchesPerBoard = qualR1Matches.size / boardCount
            val boardIdx = when {
                roundKey == TournamentRound.QUAL_FINAL.name -> mIdx
                else -> {
                    val roundNumber = TournamentRound.parseQualifierRoundNumber(roundKey) ?: return -1
                    val divisor = 1 shl (roundNumber - 1)
                    val matchesPerBoard = (r1MatchesPerBoard / divisor).coerceAtLeast(1)
                    mIdx / matchesPerBoard
                }
            }
            return if (boardIdx in 0 until boardCount) boardIdx else -1
        }
        return -1
    }

    /**
     * Filters all tournament rounds matches for the selected board index.
     */
    fun filterMatchesForBoard(
        allRoundsMatches: List<List<MatchUiModel>>,
        boardIndex: Int,
        boardCount: Int
    ): List<List<MatchUiModel>> {
        if (boardIndex !in 0 until boardCount) {
            return allRoundsMatches
        }

        val qualR1Models = allRoundsMatches.firstOrNull { list ->
            list.firstOrNull()?.match?.round == TournamentRound.QUAL_R1.name
        } ?: emptyList()
        val qualR1Matches = qualR1Models.map { it.match }
        require(qualR1Matches.isNotEmpty() && boardCount > 0) {
            "Qualifier R1 matches must not be empty and boardCount must be > 0"
        }
        val r1MatchesPerBoard = qualR1Matches.size / boardCount

        return allRoundsMatches.map { roundMatches ->
            if (roundMatches.isEmpty()) return@map emptyList()
            val roundKey = roundMatches.first().match.round
            when {
                roundKey == TournamentRound.QUAL_FINAL.name -> {
                    roundMatches.filter { it.match.matchIndex == boardIndex }
                }
                TournamentRound.parseQualifierRoundNumber(roundKey) != null -> {
                    val roundNumber = TournamentRound.parseQualifierRoundNumber(roundKey)!!
                    val divisor = 1 shl (roundNumber - 1)
                    val matchesPerBoard = (r1MatchesPerBoard / divisor).coerceAtLeast(1)
                    val startIdx = matchesPerBoard * boardIndex
                    val endIdx = startIdx + matchesPerBoard - 1
                    roundMatches.filter { it.match.matchIndex in startIdx..endIdx }
                }
                else -> roundMatches
            }
        }
    }

    /**
     * Resolves the target match index in round [roundIndex] + 1 for match [matchIndex] in round [roundIndex].
     *
     * @param roundsMatches Full list of round match UI models.
     * @param roundIndex Current round index.
     * @param matchIndex Current match index within round [roundIndex].
     * @return Target match index in round [roundIndex] + 1.
     */
    fun resolveBracketTargetMatchIndex(roundsMatches: List<List<MatchUiModel>>, roundIndex: Int, matchIndex: Int): Int {
        val roundMatchesR = roundsMatches.getOrNull(roundIndex) ?: return matchIndex
        val roundMatchesNext = roundsMatches.getOrNull(roundIndex + 1) ?: return matchIndex
        val sizeCurr = roundMatchesR.size
        val sizeNext = roundMatchesNext.size
        val matchItem = roundMatchesR.getOrNull(matchIndex)

        val roundKey = matchItem?.match?.round ?: roundMatchesR.firstOrNull()?.match?.round
        val isOpenDrawRound = roundKey == TournamentRound.R1_160.name ||
            roundKey == TournamentRound.R2_128.name ||
            roundKey == TournamentRound.R3_96.name

        if (isOpenDrawRound && roundMatchesNext.isEmpty()) {
            return -1
        }

        return when {
            sizeCurr == sizeNext * 2 -> matchIndex / 2
            sizeCurr == sizeNext -> {
                if (isOpenDrawRound) {
                    val winnerId = matchItem?.winnerId
                    if (winnerId != null && (winnerId > 0L || winnerId == USER_ID)) {
                        val idx = roundMatchesNext.indexOfFirst {
                            it.player1.id == winnerId || it.player2.id == winnerId ||
                                it.match.player1Id == winnerId || it.match.player2Id == winnerId
                        }
                        if (idx >= 0) return idx
                    }
                    -1
                } else {
                    if (matchItem?.isCompleted == true && (matchItem.winnerId ?: 0L) > 0L) {
                        val idx = roundMatchesNext.indexOfFirst { it.player1.id == matchItem.winnerId || it.player2.id == matchItem.winnerId }
                        if (idx >= 0) {
                            return idx
                        }
                    }
                    val isL48Round = matchItem?.match?.round == TournamentRound.L48.name || roundMatchesR.firstOrNull()?.match?.round == TournamentRound.L48.name
                    if (isL48Round) {
                        val targetIdx = AdvanceTournamentRoundUseCase.resolveNextRoundSlot(TournamentEvent.EUROPEAN_TOUR, TournamentRound.L48, matchIndex).first
                        if (targetIdx >= 0) targetIdx else matchIndex
                    } else {
                        matchIndex
                    }
                }
            }
            else -> matchIndex / 2
        }
    }

    /**
     * Dynamically builds round filter [Chip] views into [chipGroup] and smooth-scrolls [scrollContainer]
     * to keep the selected chip centered.
     *
     * @param chipGroup The container layout for the round chips.
     * @param scrollContainer The parent [HorizontalScrollView] containing the chip group.
     * @param roundDisplayNames List of display names for each round.
     * @param roundStatuses Optional list of [RoundStatus] per round index (defaults to [RoundStatus.COMPLETED]).
     * @param selectedIndex Currently selected round index.
     * @param onRoundSelected Callback invoked when a round chip is clicked.
     */
    fun bindRoundChips(
        chipGroup: ChipGroup,
        scrollContainer: HorizontalScrollView,
        roundDisplayNames: List<String>,
        roundStatuses: List<RoundStatus>? = null,
        selectedIndex: Int,
        onRoundSelected: (Int) -> Unit
    ) {
        val context = chipGroup.context
        val inflater = LayoutInflater.from(context)
        chipGroup.removeAllViews()
        var selectedChip: Chip? = null

        roundDisplayNames.forEachIndexed { index, displayName ->
            val status = roundStatuses?.getOrNull(index) ?: RoundStatus.COMPLETED
            val chip = (inflater.inflate(R.layout.item_control_chip, chipGroup, false) as Chip).apply {
                text = displayName
                isCheckable = true
                isChecked = (index == selectedIndex)

                UIHelper.styleSelectionChip(this, isChecked, status)

                setOnClickListener {
                    onRoundSelected(index)
                }
            }
            chipGroup.addView(chip)
            if (index == selectedIndex) {
                selectedChip = chip
            }
        }

        selectedChip?.let { chip ->
            chip.post {
                val scrollX = chip.left - (scrollContainer.width - chip.width) / 2
                scrollContainer.smoothScrollTo(scrollX.coerceAtLeast(0), 0)
            }
        }
    }

    /**
     * Dynamically builds group filter [Chip] views into [chipGroup] and smooth-scrolls [scrollContainer]
     * to keep the selected chip centered.
     *
     * @param chipGroup The container layout for the group chips.
     * @param scrollContainer The parent [HorizontalScrollView] containing the chip group.
     * @param availableGroups List of available group letters.
     * @param selectedIndex Currently selected group index.
     * @param onGroupSelected Callback invoked when a group chip is clicked.
     */
    fun bindGroupChips(
        chipGroup: ChipGroup,
        scrollContainer: HorizontalScrollView,
        availableGroups: List<String>,
        selectedIndex: Int,
        onGroupSelected: (Int) -> Unit
    ) {
        val context = chipGroup.context
        val inflater = LayoutInflater.from(context)
        chipGroup.removeAllViews()
        var selectedChip: Chip? = null

        availableGroups.forEachIndexed { index, groupLetter ->
            val isSelected = (index == selectedIndex)
            val chip = (inflater.inflate(R.layout.item_control_chip, chipGroup, false) as Chip).apply {
                text = context.getString(R.string.group_label_nav, groupLetter)
                isCheckable = true
                isChecked = isSelected
                UIHelper.styleSelectionChip(this, isSelected)
                setOnClickListener {
                    onGroupSelected(index)
                }
            }
            chipGroup.addView(chip)
            if (isSelected) {
                selectedChip = chip
            }
        }

        selectedChip?.let { chip ->
            UIHelper.centerViewInHorizontalScroll(scrollContainer, chip)
        }
    }

    /**
     * Smoothly scrolls a [RecyclerView] to center the match item at [position].
     *
     * @param recyclerView Target RecyclerView.
     * @param position Zero-based adapter position of the target item.
     */
    fun scrollToMatchCentered(recyclerView: RecyclerView, position: Int) {
        if (position < 0) return
        val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
        val smoothScroller = object : LinearSmoothScroller(recyclerView.context) {
            override fun calculateDtToFit(
                viewStart: Int,
                viewEnd: Int,
                boxStart: Int,
                boxEnd: Int,
                snapPreference: Int
            ): Int {
                return (boxStart + (boxEnd - boxStart) / 2) - (viewStart + (viewEnd - viewStart) / 2)
            }
        }
        smoothScroller.targetPosition = position
        layoutManager.startSmoothScroll(smoothScroller)
    }

    /**
     * Maps domain entrant groups to UI entrant group information.
     */
    fun mapEntrantGroupsToUi(context: Context, domainGroups: List<EntrantGroupDomainData>): List<EntrantGroupInfo> {
        return domainGroups.map { domainGroup ->
            val title = when (domainGroup.groupType) {
                EntrantGroupType.OOM_65_96 -> context.getString(R.string.entrant_reason_oom_65_96)
                EntrantGroupType.OOM_33_64 -> context.getString(R.string.entrant_reason_oom_33_64)
                EntrantGroupType.OOM_TOP_32 -> context.getString(R.string.entrant_reason_oom_top_32)
                EntrantGroupType.ROUND_WINNERS -> {
                    val prevRoundDisplayName = TournamentUiHelper.getDisplayRoundName(
                        domainGroup.prevRoundName ?: "",
                        context
                    )
                    context.getString(R.string.entrant_reason_round_winners, prevRoundDisplayName)
                }
            }
            val players = domainGroup.players.map { player ->
                PlayerUiInfo(
                    id = player.id,
                    name = player.name,
                    countryCode = player.countryCode,
                    seed = player.seed,
                    skill = player.skill
                )
            }
            EntrantGroupInfo(title = title, players = players)
        }
    }
}
