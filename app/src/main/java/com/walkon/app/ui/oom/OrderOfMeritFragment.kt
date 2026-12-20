package com.walkon.app.ui.oom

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
import com.google.android.material.card.MaterialCardView
import com.walkon.app.R
import com.walkon.app.domain.enums.OrderOfMeritType
import com.walkon.app.domain.model.OrderOfMeritEntry
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.PlayerUiInfo
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class OrderOfMeritFragment : Fragment(R.layout.fragment_order_of_merit) {

    private lateinit var viewModel: OrderOfMeritViewModel
    private lateinit var adapter: OrderOfMeritAdapter
    private lateinit var rvOom: RecyclerView
    private lateinit var tvEmptyOom: TextView
    private lateinit var layoutOomLoadingOverlay: View

    private lateinit var cardStickyUserTop: MaterialCardView
    private lateinit var tvStickyRankTop: TextView
    private lateinit var tvStickyPlayerNameTop: TextView
    private lateinit var tvStickyPrizeMoneyTop: TextView

    private lateinit var cardStickyUserBottom: MaterialCardView
    private lateinit var tvStickyRankBottom: TextView
    private lateinit var tvStickyPlayerNameBottom: TextView
    private lateinit var tvStickyPrizeMoneyBottom: TextView

    private var oomType: OrderOfMeritType = OrderOfMeritType.OOM

    private var lastBoundStickyTopEntry: OrderOfMeritEntry? = null
    private var lastBoundStickyBottomEntry: OrderOfMeritEntry? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewModel = ViewModelProvider(requireActivity())[OrderOfMeritViewModel::class.java]

        oomType = arguments?.getSerializable(ARG_TYPE, OrderOfMeritType::class.java)
            ?: OrderOfMeritType.OOM

        rvOom = view.findViewById(R.id.rvOrderOfMerit)
        tvEmptyOom = view.findViewById(R.id.tvEmptyOom)
        layoutOomLoadingOverlay = view.findViewById(R.id.layoutOomLoadingOverlay)

        cardStickyUserTop = view.findViewById(R.id.cardStickyUserTop)
        tvStickyRankTop = cardStickyUserTop.findViewById(R.id.tvStickyRank)
        tvStickyPlayerNameTop = cardStickyUserTop.findViewById(R.id.tvStickyPlayerName)
        tvStickyPrizeMoneyTop = cardStickyUserTop.findViewById(R.id.tvStickyPrizeMoney)

        cardStickyUserBottom = view.findViewById(R.id.cardStickyUserBottom)
        tvStickyRankBottom = cardStickyUserBottom.findViewById(R.id.tvStickyRank)
        tvStickyPlayerNameBottom = cardStickyUserBottom.findViewById(R.id.tvStickyPlayerName)
        tvStickyPrizeMoneyBottom = cardStickyUserBottom.findViewById(R.id.tvStickyPrizeMoney)

        val layoutManager = LinearLayoutManager(requireContext())
        rvOom.layoutManager = layoutManager
        adapter = OrderOfMeritAdapter { entry ->
            viewLifecycleOwner.lifecycleScope.launch {
                val breakdown = viewModel.loadPlayerBreakdown(entry.playerId, oomType)
                if (breakdown != null && isAdded) {
                    OomPlayerDetailDialog.show(requireContext(), breakdown)
                }
            }
        }
        rvOom.adapter = adapter
        UIHelper.attachVerticalEdgeFade(rvOom)

        rvOom.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                updateStickyCard()
            }
        })

        rvOom.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            rvOom.post { updateStickyCard() }
        }

        observeData()
    }

    override fun onResume() {
        super.onResume()
        updateStickyCard()
    }

    fun updateStickyCard() {
        if (!isAdded || !::rvOom.isInitialized) return
        val layoutManager = rvOom.layoutManager as? LinearLayoutManager ?: return

        val entries = adapter.currentList
        val userEntry = entries.find { it.isUser }
        if (userEntry == null || entries.isEmpty()) {
            hideAllStickyViews()
            return
        }

        val userIndex = entries.indexOf(userEntry)
        if (userIndex == -1) {
            hideAllStickyViews()
            return
        }

        val firstVisible = layoutManager.findFirstVisibleItemPosition()
        val lastVisible = layoutManager.findLastVisibleItemPosition()

        if (firstVisible == RecyclerView.NO_POSITION || lastVisible == RecyclerView.NO_POSITION) {
            hideAllStickyViews()
            return
        }

        when {
            userIndex < firstVisible -> {
                if (lastBoundStickyTopEntry != userEntry) {
                    val rankText = getString(R.string.rank_format, userEntry.rank)
                    val moneyText = getString(R.string.prize_money_format, userEntry.prizeMoney)

                    tvStickyRankTop.text = rankText
                    UIHelper.bindSmartPlayerName(
                        tvStickyPlayerNameTop,
                        PlayerUiInfo(
                            id = userEntry.playerId,
                            name = userEntry.name,
                            countryCode = userEntry.countryCode
                        )
                    )
                    tvStickyPrizeMoneyTop.text = moneyText
                    lastBoundStickyTopEntry = userEntry
                }

                cardStickyUserTop.visibility = View.VISIBLE
                cardStickyUserTop.setOnClickListener {
                    layoutManager.scrollToPositionWithOffset(userIndex, rvOom.height / 2 - 100)
                }

                cardStickyUserBottom.visibility = View.INVISIBLE
            }
            userIndex > lastVisible -> {
                if (lastBoundStickyBottomEntry != userEntry) {
                    val rankText = getString(R.string.rank_format, userEntry.rank)
                    val moneyText = getString(R.string.prize_money_format, userEntry.prizeMoney)

                    tvStickyRankBottom.text = rankText
                    UIHelper.bindSmartPlayerName(
                        tvStickyPlayerNameBottom,
                        PlayerUiInfo(
                            id = userEntry.playerId,
                            name = userEntry.name,
                            countryCode = userEntry.countryCode
                        )
                    )
                    tvStickyPrizeMoneyBottom.text = moneyText
                    lastBoundStickyBottomEntry = userEntry
                }

                cardStickyUserBottom.visibility = View.VISIBLE
                cardStickyUserBottom.setOnClickListener {
                    layoutManager.scrollToPositionWithOffset(userIndex, rvOom.height / 2 - 100)
                }

                cardStickyUserTop.visibility = View.INVISIBLE
            }
            else -> {
                hideAllStickyViews()
            }
        }
    }

    private fun hideAllStickyViews() {
        cardStickyUserTop.visibility = View.INVISIBLE
        cardStickyUserBottom.visibility = View.INVISIBLE
    }

    private fun observeData() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val flow = when (oomType) {
                    OrderOfMeritType.OOM -> viewModel.oomEntries
                    OrderOfMeritType.PT_OOM -> viewModel.ptOomEntries
                    OrderOfMeritType.PC_OOM -> viewModel.pcOomEntries
                    OrderOfMeritType.ET_OOM -> viewModel.etOomEntries
                }

                flow.combine(viewModel.isLoading) { entries, isLoading ->
                    entries to isLoading
                }.collect { (entries, isLoading) ->
                    val showLoading = isLoading && entries.isEmpty()
                    UIHelper.bindLoadingOverlay(
                        layoutOomLoadingOverlay,
                        isVisible = showLoading,
                        message = getString(R.string.loading)
                    )
                    if (showLoading) {
                        tvEmptyOom.visibility = View.GONE
                        rvOom.visibility = View.GONE
                        hideAllStickyViews()
                    } else if (entries.isEmpty()) {
                        tvEmptyOom.visibility = TextView.VISIBLE
                        rvOom.visibility = RecyclerView.GONE
                        hideAllStickyViews()
                    } else {
                        tvEmptyOom.visibility = TextView.GONE
                        rvOom.visibility = RecyclerView.VISIBLE
                    }
                    lastBoundStickyTopEntry = null
                    lastBoundStickyBottomEntry = null
                    adapter.submitList(entries) {
                        if (isAdded) {
                            rvOom.post { updateStickyCard() }
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val ARG_TYPE = "arg_type"

        fun newInstance(type: OrderOfMeritType): OrderOfMeritFragment {
            return OrderOfMeritFragment().apply {
                arguments = Bundle().apply {
                    putSerializable(ARG_TYPE, type)
                }
            }
        }
    }
}
