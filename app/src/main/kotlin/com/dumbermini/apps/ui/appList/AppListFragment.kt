package com.dumbermini.apps.ui.appList

import android.database.Cursor
import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dumbermini.apps.R
import com.dumbermini.apps.database.CursorOwner
import com.dumbermini.apps.databinding.RecyclerViewWithFabBinding
import com.dumbermini.apps.model.ProductItem
import com.dumbermini.apps.ui.tabsFragment.TabsFragment
import com.dumbermini.apps.utility.common.Scroller
import com.dumbermini.apps.utility.common.extension.dp
import com.dumbermini.apps.utility.common.extension.isFirstItemVisible
import com.dumbermini.apps.utility.common.extension.systemBarsMargin
import com.dumbermini.apps.utility.common.extension.systemBarsPadding
import com.dumbermini.apps.utility.extension.mainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import com.dumbermini.apps.R.string as stringRes

@AndroidEntryPoint
class AppListFragment() : Fragment(), CursorOwner.Callback {
    companion object {
        private const val STATE_LAYOUT_MANAGER = "layoutManager"

        private const val EXTRA_SOURCE = "source"
        private const val EXTRA_SEARCH_QUERY = "search_query"
    }

    enum class Source(
        val titleResId: Int,
        val sections: Boolean,
        val updateAll: Boolean,
    ) {
        AVAILABLE(stringRes.available, true, false),
        LOCAL(stringRes.local_apps, true, false),
        INSTALLED(stringRes.installed, false, true)
    }

    constructor(source: Source) : this() {
        arguments = Bundle().apply {
            putString(EXTRA_SOURCE, source.name)
        }
    }

    val source by lazy {
        // Restore the former Updates page as Installed after an app upgrade.
        when (val name = requireArguments().getString(EXTRA_SOURCE)!!) {
            "UPDATES" -> Source.INSTALLED
            else -> Source.valueOf(name)
        }
    }

    private val viewModel: AppListViewModel by viewModels()

    private var _binding: RecyclerViewWithFabBinding? = null
    private val binding get() = _binding!!

    private lateinit var recyclerView: RecyclerView
    private lateinit var appListAdapter: AppListAdapter
    private var scroller: Scroller? = null
    private var shortAnimationDuration: Int = 0
    private var layoutManagerState: Parcelable? = null

    private var searchQuery: String = ""
    private var pendingSection: ProductItem.Section? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = RecyclerViewWithFabBinding.inflate(inflater, container, false)
        binding.root.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS

        shortAnimationDuration = resources.getInteger(android.R.integer.config_shortAnimTime)

        searchQuery = savedInstanceState?.getString(EXTRA_SEARCH_QUERY).orEmpty()

        val viewModel = viewModel
        viewModel.syncConnection.bind(requireContext())

        recyclerView = binding.recyclerView.apply {
            layoutManager = object : LinearLayoutManager(context) {
                override fun onInterceptFocusSearch(focused: View, direction: Int): View? {
                    if (direction == View.FOCUS_UP && !canScrollVertically(-1) &&
                        findContainingItemView(focused)?.let(::getChildAdapterPosition) == 0
                    ) {
                        return (parentFragment as? TabsFragment)?.focusAboveApps()
                    }
                    return super.onInterceptFocusSearch(focused, direction)
                }
            }
            isMotionEventSplittingEnabled = false
            setHasFixedSize(true)
            recycledViewPool.setMaxRecycledViews(AppListAdapter.ViewType.PRODUCT.ordinal, 30)
            appListAdapter = AppListAdapter(source, mainActivity::navigateProduct)
            adapter = appListAdapter
            systemBarsPadding()
        }
        val fab = binding.scrollUp
        with(fab) {
            if (source.updateAll) {
                text = getString(stringRes.update_all)
                setOnClickListener { viewModel.updateAll() }
                setIconResource(R.drawable.ic_download)
                alpha = 1f
                viewLifecycleOwner.lifecycleScope.launch {
                    viewModel.showUpdateAllButton.collect {
                        isVisible = it
                    }
                }
                systemBarsMargin(16.dp)
            } else {
                text = null
                setIconResource(R.drawable.arrow_up)
                setOnClickListener {
                    if (scroller == null) {
                        scroller = Scroller(requireContext())
                    }
                    scroller!!.targetPosition = 0
                    recyclerView.layoutManager?.startSmoothScroll(scroller)
                }
                isFocusable = false
                isClickable = false
                alpha = 0f
                isVisible = true
                systemBarsMargin(16.dp)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            if (!source.updateAll) {
                recyclerView.isFirstItemVisible.collect { showFab ->
                    fab.isFocusable = !showFab
                    fab.isClickable = !showFab
                    fab.animate()
                        .alpha(if (!showFab) 1f else 0f)
                        .setDuration(shortAnimationDuration.toLong())
                        .setListener(null)
                }
            }
        }
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        layoutManagerState = savedInstanceState?.getParcelable(STATE_LAYOUT_MANAGER)
        pendingSection?.let(viewModel::setSection)
        pendingSection = null
        mainActivity.cursorOwner.attach(
            callback = this,
            request = viewModel.state.value.toRequest(source, searchQuery),
        )
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.reposStream.collect { repos ->
                        appListAdapter.repositories = repos.associateBy { it.id }
                    }
                }
                launch {
                    viewModel.state.collect {
                        mainActivity.cursorOwner.attach(
                            callback = this@AppListFragment,
                            request = it.toRequest(source, searchQuery),
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        binding.root.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        viewModel.refreshCountries()
    }

    override fun onPause() {
        // ViewPager keeps neighbouring pages attached. They must not receive invisible focus.
        binding.root.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val managerState = layoutManagerState ?: recyclerView.layoutManager?.onSaveInstanceState()
        if (managerState != null) {
            outState.putParcelable(STATE_LAYOUT_MANAGER, managerState)
        }
        outState.putString(EXTRA_SEARCH_QUERY, searchQuery)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        viewModel.syncConnection.unbind(requireContext())
        _binding = null
        scroller = null
        mainActivity.cursorOwner.detach(this)
    }

    override fun onCursorData(request: CursorOwner.Request, cursor: Cursor?) {
        appListAdapter.cursor = cursor
        appListAdapter.emptyText = when {
            cursor == null -> ""
            source == Source.LOCAL &&
                (request as? CursorOwner.Request.Available)?.countries.isNullOrEmpty() -> ""
            searchQuery.isNotEmpty() -> {
                getString(stringRes.no_matching_applications_found)
            }

            else -> when (source) {
                Source.AVAILABLE -> getString(stringRes.no_applications_available)
                Source.LOCAL -> getString(stringRes.no_local_applications)
                Source.INSTALLED -> getString(stringRes.no_applications_installed)
            }
        }
        layoutManagerState?.let {
            layoutManagerState = null
            recyclerView.layoutManager?.onRestoreInstanceState(it)
        }
    }

    fun setSearchQuery(newSearchQuery: String) {
        searchQuery = newSearchQuery
        if (view != null) {
            mainActivity.cursorOwner.attach(
                callback = this,
                request = viewModel.state.value.toRequest(source, searchQuery),
            )
        }
    }

    fun setSection(section: ProductItem.Section) {
        if (view != null) {
            viewModel.setSection(section)
        } else {
            pendingSection = section
        }
    }
}
