package com.walkon.app.ui.stats

import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.walkon.app.R
import com.walkon.app.domain.usecase.StatsPeriodGranularity
import com.walkon.app.ui.UIHelper
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.abs

class PeriodStatsFragment : Fragment(R.layout.fragment_period_stats) {

    private lateinit var granularity: StatsPeriodGranularity
    private lateinit var viewModel: CareerStatsViewModel

    private lateinit var tvEmpty: TextView
    private lateinit var containerTable: LinearLayout
    private lateinit var rvHeader: RecyclerView
    private lateinit var rvColumns: RecyclerView
    private lateinit var scrollVertical: ScrollView
    private lateinit var layoutPeriodStatsLoadingOverlay: View

    private lateinit var headerAdapter: PeriodStatsHeaderAdapter
    private lateinit var columnAdapter: PeriodStatsColumnAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val granName = arguments?.getString(ARG_GRANULARITY)
        granularity = if (granName != null) {
            StatsPeriodGranularity.valueOf(granName)
        } else {
            StatsPeriodGranularity.DAY
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewModel = ViewModelProvider(requireActivity())[CareerStatsViewModel::class.java]

        tvEmpty = view.findViewById(R.id.tvPeriodStatsEmpty)
        containerTable = view.findViewById(R.id.containerPeriodStatsTable)
        rvHeader = view.findViewById(R.id.rvPeriodStatsHeader)
        rvColumns = view.findViewById(R.id.rvPeriodStatsColumns)
        scrollVertical = view.findViewById(R.id.scrollPeriodStatsVertical)
        layoutPeriodStatsLoadingOverlay = view.findViewById(R.id.layoutPeriodStatsLoadingOverlay)

        setupTable()
        observeData()
    }

    private fun setupTable() {
        val headerLayoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        val columnsLayoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)

        rvHeader.layoutManager = headerLayoutManager
        rvColumns.layoutManager = columnsLayoutManager

        headerAdapter = PeriodStatsHeaderAdapter(granularity)
        columnAdapter = PeriodStatsColumnAdapter()

        rvHeader.adapter = headerAdapter
        rvColumns.adapter = columnAdapter

        var isHeaderScrolling = false
        var isColumnsScrolling = false

        rvHeader.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!isColumnsScrolling) {
                    isHeaderScrolling = true
                    rvColumns.scrollBy(dx, dy)
                    isHeaderScrolling = false
                }
            }
        })

        rvColumns.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!isHeaderScrolling) {
                    isColumnsScrolling = true
                    rvHeader.scrollBy(dx, dy)
                    isColumnsScrolling = false
                }
            }
        })

        val touchListener = object : RecyclerView.OnItemTouchListener {
            private var startX = 0f
            private var startY = 0f

            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = e.x
                        startY = e.y
                        if (rv.canScrollHorizontally(-1) || rv.canScrollHorizontally(1)) {
                            rv.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.x - startX
                        val dy = e.y - startY
                        if (abs(dx) > abs(dy)) {
                            if (rv.canScrollHorizontally(-dx.toInt())) {
                                rv.parent?.requestDisallowInterceptTouchEvent(true)
                            } else {
                                rv.parent?.requestDisallowInterceptTouchEvent(false)
                            }
                        } else if (abs(dy) > abs(dx)) {
                            rv.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        rv.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                return false
            }

            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {}
            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
        }

        rvHeader.addOnItemTouchListener(touchListener)
        rvColumns.addOnItemTouchListener(touchListener)

        UIHelper.attachVerticalEdgeFade(scrollVertical)
    }

    private fun observeData() {
        val statsFlow = when (granularity) {
            StatsPeriodGranularity.DAY -> viewModel.dayStats
            StatsPeriodGranularity.MONTH -> viewModel.monthStats
            StatsPeriodGranularity.YEAR -> viewModel.yearStats
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                statsFlow.combine(viewModel.isPeriodStatsLoading) { columns, isLoading ->
                    columns to isLoading
                }.collect { (columns, isLoading) ->
                    if (isLoading && columns.isEmpty()) {
                        UIHelper.bindLoadingOverlay(layoutPeriodStatsLoadingOverlay, isVisible = true, message = getString(R.string.loading))
                        tvEmpty.visibility = View.GONE
                        containerTable.visibility = View.GONE
                    } else {
                        UIHelper.bindLoadingOverlay(layoutPeriodStatsLoadingOverlay, isVisible = false)
                        if (columns.isEmpty()) {
                            tvEmpty.visibility = View.VISIBLE
                            containerTable.visibility = View.GONE
                        } else {
                            tvEmpty.visibility = View.GONE
                            containerTable.visibility = View.VISIBLE
                            headerAdapter.submitList(columns)
                            columnAdapter.submitList(columns)
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val ARG_GRANULARITY = "arg_granularity"

        fun newInstance(granularity: StatsPeriodGranularity): PeriodStatsFragment {
            return PeriodStatsFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_GRANULARITY, granularity.name)
                }
            }
        }
    }
}
