package com.walkon.app.ui.stats

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.walkon.app.R

class StatsPlaceholderFragment : Fragment() {

    private var tabIndex: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tabIndex = arguments?.getInt(ARG_TAB_INDEX, 0) ?: 0
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_stats_placeholder, container, false)
        val tvMessage = view.findViewById<TextView>(R.id.tvStatsPlaceholderMessage)
        tvMessage.text = getString(R.string.stats_placeholder_coming_soon)
        return view
    }

    companion object {
        private const val ARG_TAB_INDEX = "arg_tab_index"

        fun newInstance(tabIndex: Int): StatsPlaceholderFragment {
            return StatsPlaceholderFragment().apply {
                arguments = Bundle().apply {
                    putInt(ARG_TAB_INDEX, tabIndex)
                }
            }
        }
    }
}
