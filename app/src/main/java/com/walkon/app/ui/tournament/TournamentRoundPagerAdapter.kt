package com.walkon.app.ui.tournament

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.walkon.app.R
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.EntrantGroupInfo
import com.walkon.app.ui.model.GrandSlamGroupItem
import com.walkon.app.ui.model.MatchUiModel
import com.google.android.material.chip.ChipGroup

/**
 * ViewPager2 adapter displaying tournament round pages (matches list, Grand Slam group standings,
 * or open draw entrant information).
 */
class TournamentRoundPagerAdapter(
    private val onMatchClick: (MatchUiModel) -> Unit,
    private val onGroupSelected: (Int) -> Unit
) : RecyclerView.Adapter<TournamentRoundPagerAdapter.RoundPageViewHolder>() {

    private var availableRounds: List<String> = emptyList()
    private var allRoundsMatches: List<List<MatchUiModel>> = emptyList()
    private var availableGroups: List<String> = emptyList()
    private var selectedGroupIndex: Int = 0
    private var grandSlamGroupStandings: Map<String, List<GrandSlamGroupItem>> = emptyMap()
    private var openDrawInfoMap: Map<Int, Pair<String, List<EntrantGroupInfo>>> = emptyMap()
    private var qualifierBoardCount: Int = 1

    private var attachedRecyclerView: RecyclerView? = null
    private var styleVersion: Int = 0
    private var pendingScrollTarget: Pair<Int, Int>? = null

    class RoundPageViewHolder(
        itemView: View,
        onMatchClick: (MatchUiModel) -> Unit
    ) : RecyclerView.ViewHolder(itemView) {
        val scrollGroupChips: HorizontalScrollView = itemView.findViewById(R.id.scrollGroupChips)
        val chipGroupGroups: ChipGroup = itemView.findViewById(R.id.chipGroupGroups)
        val containerGroupTable: FrameLayout = itemView.findViewById(R.id.containerGroupTable)
        val rvMatches: RecyclerView = itemView.findViewById(R.id.rvMatches)
        val layoutOpenDrawInfo: View = itemView.findViewById(R.id.layoutOpenDrawInfo)
        val tvDrawAfterRoundInfo: TextView = itemView.findViewById(R.id.tvDrawAfterRoundInfo)
        val scrollOpenDrawEntrants: ScrollView = itemView.findViewById(R.id.scrollOpenDrawEntrants)
        val layoutEntrantsContainer: LinearLayout = itemView.findViewById(R.id.layoutEntrantsContainer)
        val matchesAdapter: TournamentMatchAdapter = TournamentMatchAdapter(onMatchClick)
        var lastBoundStyleVersion: Int = 0

        init {
            rvMatches.layoutManager = LinearLayoutManager(itemView.context)
            rvMatches.adapter = matchesAdapter
            UIHelper.attachVerticalEdgeFade(rvMatches)
            UIHelper.attachVerticalEdgeFade(scrollOpenDrawEntrants, R.color.anthrazit_flaeche)
        }
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        attachedRecyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        if (attachedRecyclerView === recyclerView) {
            attachedRecyclerView = null
        }
        super.onDetachedFromRecyclerView(recyclerView)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RoundPageViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_tournament_round_page, parent, false)
        return RoundPageViewHolder(view, onMatchClick)
    }

    override fun getItemCount(): Int = availableRounds.size

    override fun onBindViewHolder(holder: RoundPageViewHolder, position: Int) {
        bindRound(holder, position)
    }

    override fun onBindViewHolder(
        holder: RoundPageViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        bindRound(holder, position)
    }

    private fun bindRound(holder: RoundPageViewHolder, roundIndex: Int) {
        val context = holder.itemView.context
        val openDrawInfo = openDrawInfoMap[roundIndex]

        if (openDrawInfo != null) {
            val (prevRoundDisplayName, openEntrantsGroups) = openDrawInfo
            holder.scrollGroupChips.visibility = View.GONE
            holder.containerGroupTable.visibility = View.GONE
            holder.containerGroupTable.removeAllViews()
            holder.rvMatches.visibility = View.GONE
            holder.layoutOpenDrawInfo.visibility = View.VISIBLE
            holder.tvDrawAfterRoundInfo.text = context.getString(R.string.draw_after_round_info, prevRoundDisplayName)
            if (openEntrantsGroups.isNotEmpty()) {
                TournamentDetailUiHelper.renderOpenDrawEntrants(context, holder.layoutEntrantsContainer, openEntrantsGroups)
            } else {
                holder.layoutEntrantsContainer.visibility = View.GONE
            }
            return
        }

        holder.layoutOpenDrawInfo.visibility = View.GONE
        holder.rvMatches.visibility = View.VISIBLE

        val roundMatches = allRoundsMatches.getOrElse(roundIndex) { emptyList() }
        val isGrandSlamGroup = availableRounds.getOrNull(roundIndex) == TournamentRound.GROUP.name

        val displayMatches = if (isGrandSlamGroup) {
            require(availableGroups.isNotEmpty()) { "availableGroups darf in der Gruppenphase nicht leer sein" }
            val groupLetter = requireNotNull(availableGroups.getOrNull(selectedGroupIndex)) { "Ungültiger selectedGroupIndex=$selectedGroupIndex" }

            holder.scrollGroupChips.visibility = View.VISIBLE
            TournamentDetailUiHelper.bindGroupChips(
                chipGroup = holder.chipGroupGroups,
                scrollContainer = holder.scrollGroupChips,
                availableGroups = availableGroups,
                selectedIndex = selectedGroupIndex,
                onGroupSelected = onGroupSelected
            )

            holder.containerGroupTable.visibility = View.VISIBLE
            holder.containerGroupTable.removeAllViews()
            val standings = grandSlamGroupStandings[groupLetter] ?: emptyList()
            val groupCard = TournamentBracketCardBuilder.createGroupCardView(
                context = context,
                density = context.resources.displayMetrics.density,
                groupLetter = groupLetter,
                standings = standings,
                isLargeLayout = true,
                parent = holder.containerGroupTable
            )
            holder.containerGroupTable.addView(groupCard)
            roundMatches.filter { it.match.groupName == groupLetter }
        } else {
            holder.scrollGroupChips.visibility = View.GONE
            holder.containerGroupTable.visibility = View.GONE
            holder.containerGroupTable.removeAllViews()
            roundMatches
        }

        holder.matchesAdapter.qualifierBoardCount = qualifierBoardCount
        holder.matchesAdapter.submitList(displayMatches)

        val pending = pendingScrollTarget
        if (pending != null && pending.first == roundIndex) {
            pendingScrollTarget = null
            holder.rvMatches.post {
                TournamentDetailUiHelper.scrollToMatchCentered(holder.rvMatches, pending.second)
            }
        }

        if (holder.lastBoundStyleVersion != styleVersion) {
            holder.lastBoundStyleVersion = styleVersion
            holder.matchesAdapter.notifyItemRangeChanged(0, holder.matchesAdapter.itemCount)
        }
    }

    fun submitData(
        availableRounds: List<String>,
        allRoundsMatches: List<List<MatchUiModel>>,
        availableGroups: List<String>,
        selectedGroupIndex: Int,
        grandSlamGroupStandings: Map<String, List<GrandSlamGroupItem>>,
        openDrawInfoMap: Map<Int, Pair<String, List<EntrantGroupInfo>>>,
        qualifierBoardCount: Int
    ) {
        val oldCount = this.availableRounds.size
        this.availableRounds = availableRounds
        this.allRoundsMatches = allRoundsMatches
        this.availableGroups = availableGroups
        this.selectedGroupIndex = selectedGroupIndex
        this.grandSlamGroupStandings = grandSlamGroupStandings
        this.openDrawInfoMap = openDrawInfoMap
        this.qualifierBoardCount = qualifierBoardCount

        if (oldCount == availableRounds.size) {
            if (availableRounds.isNotEmpty()) {
                notifyItemRangeChanged(0, itemCount, PAYLOAD_UPDATE)
            }
        } else {
            notifyDataSetChanged()
        }
    }

    fun refreshStyles() {
        styleVersion++
        if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount, PAYLOAD_UPDATE)
        }
    }

    fun scrollToMatchInRound(roundIndex: Int, position: Int) {
        val holder = attachedRecyclerView?.findViewHolderForAdapterPosition(roundIndex) as? RoundPageViewHolder
        if (holder != null) {
            holder.rvMatches.post {
                TournamentDetailUiHelper.scrollToMatchCentered(holder.rvMatches, position)
            }
            pendingScrollTarget = null
        } else {
            pendingScrollTarget = roundIndex to position
        }
    }

    companion object {
        private const val PAYLOAD_UPDATE = "payload_update"
    }
}
