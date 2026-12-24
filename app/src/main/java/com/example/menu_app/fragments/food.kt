package com.example.menu_app.fragments

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.widget.SearchView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.menu_app.R
import com.example.menu_app.activities.MainActivity
import com.example.menu_app.adapters.FoodAdapter
import com.example.menu_app.bottomsheet.FoodDetailBottomSheet
import com.example.menu_app.data.CartManager
import com.example.menu_app.data.MenuCategories
import com.example.menu_app.databinding.FragmentFoodBinding
import com.example.menu_app.databinding.ItemCategoryChipBinding
import com.example.menu_app.model.MenuUiState
import com.example.menu_app.model.MenuViewModel
import com.facebook.shimmer.Shimmer
import com.facebook.shimmer.ShimmerFrameLayout

class FoodFragment : Fragment() {

    private var _binding: FragmentFoodBinding? = null
    private val binding get() = requireNotNull(_binding)

    private lateinit var adapter: FoodAdapter

    // Shared with the activity, so the menu stays loaded when switching tabs.
    private val viewModel: MenuViewModel by activityViewModels()

    private var shownCategories: List<String> = emptyList()

    // ------------------------------------------------------------
    // FAST SHIMMER CONFIGURATION
    // ------------------------------------------------------------

    private fun configureFastShimmer(
        shimmer: ShimmerFrameLayout
    ) {

        shimmer.setShimmer(
            Shimmer.AlphaHighlightBuilder()
                .setDuration(650L)
                .setBaseAlpha(0.70f)
                .setHighlightAlpha(1.0f)
                .setDirection(Shimmer.Direction.LEFT_TO_RIGHT)
                .build()
        )
    }

    // ------------------------------------------------------------
    // SHOW LOADING, MENU, EMPTY OR ERROR STATE
    // ------------------------------------------------------------

    private fun render(state: MenuUiState) {

        val loading = state is MenuUiState.Loading
        val items = (state as? MenuUiState.Content)?.items.orEmpty()

        binding.shimmerViewContainer.isVisible = loading
        if (loading) {
            binding.shimmerViewContainer.startShimmer()
        } else {
            binding.shimmerViewContainer.stopShimmer()
        }

        binding.recyclerViewFood.isVisible = items.isNotEmpty()
        binding.layoutEmptyState.isVisible = !loading && items.isEmpty()
        binding.btnRetryMenu.isVisible = state is MenuUiState.Error

        when (state) {
            is MenuUiState.Loading -> Unit

            is MenuUiState.Error -> showMessage(
                R.string.menu_error_title,
                if (state.offline) R.string.menu_offline_message else R.string.menu_error_message
            )

            is MenuUiState.Content -> {
                adapter.updateList(items)
                renderCategories(state.categories)

                if (state.menuIsEmpty) {
                    showMessage(R.string.menu_empty_title, R.string.menu_empty_message)
                } else {
                    showMessage(R.string.menu_no_matches_title, R.string.menu_no_matches_message)
                }
            }
        }
    }

    private fun showMessage(titleRes: Int, messageRes: Int) {
        binding.tvEmptyTitle.setText(titleRes)
        binding.tvEmptyMessage.setText(messageRes)
    }

    // ------------------------------------------------------------
    // CATEGORY CHIPS
    // ------------------------------------------------------------

    /** Keeps the "All" chip from the layout and adds one chip per live category. */
    private fun renderCategories(categories: List<String>) {

        if (categories == shownCategories) return
        shownCategories = categories

        val group = binding.chipGroupCategories
        group.setOnCheckedStateChangeListener(null)
        group.removeViews(1, group.childCount - 1)

        var selectedChipId = R.id.chipAll

        categories.forEach { category ->
            val chip = ItemCategoryChipBinding.inflate(layoutInflater, group, false).root
            chip.id = View.generateViewId()
            chip.text = category
            chip.tag = category
            group.addView(chip)

            if (category == viewModel.selectedCategory) selectedChipId = chip.id
        }

        group.check(selectedChipId)
        group.setOnCheckedStateChangeListener { chips, checkedIds ->
            val category = checkedIds.firstOrNull()
                ?.let { chips.findViewById<View>(it)?.tag as? String }
            viewModel.setCategory(category ?: MenuCategories.ALL)
        }
    }

    // ------------------------------------------------------------
    // CREATE FRAGMENT VIEW
    // ------------------------------------------------------------

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        _binding = FragmentFoodBinding.inflate(
            inflater,
            container,
            false
        )

        return binding.root
    }

    // ------------------------------------------------------------
    // INITIALIZE FOOD SCREEN
    // ------------------------------------------------------------

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {

        super.onViewCreated(view, savedInstanceState)

        // Initialize cart manager.
        CartManager.init(
            requireContext().applicationContext
        )

        // Configure the RecyclerView.
        binding.recyclerViewFood.layoutManager =
            LinearLayoutManager(requireContext())

        adapter = FoodAdapter(
            foodList = emptyList(),

            onItemClick = { item ->

                FoodDetailBottomSheet.newInstance(item).show(
                    parentFragmentManager,
                    "FoodDetailBottomSheet"
                )
            },

            onCartUpdated = {

                (activity as? MainActivity)?.updateCartBadge()
            }
        )

        binding.recyclerViewFood.adapter = adapter

        // --------------------------------------------------------
        // CONFIGURE FAST SHIMMER
        // --------------------------------------------------------

        configureFastShimmer(
            binding.shimmerViewContainer
        )

        // --------------------------------------------------------
        // OBSERVE THE LIVE MENU
        // --------------------------------------------------------

        // Always open the menu with All selected; food and drinks are both visible.
        shownCategories = emptyList()
        viewModel.setCategory(MenuCategories.ALL)
        viewModel.setSearchQuery("")

        viewModel.state.observe(viewLifecycleOwner, ::render)

        binding.btnRetryMenu.setOnClickListener { viewModel.retry() }

        // --------------------------------------------------------
        // SEARCH
        // --------------------------------------------------------

        setupSearchView()

    }

    // ------------------------------------------------------------
    // SEARCH VIEW CONFIGURATION
    // ------------------------------------------------------------

    private fun setupSearchView() {

        val searchView = binding.searchView

        searchView
            .findViewById<View>(
                androidx.appcompat.R.id.search_plate
            )
            ?.setBackgroundColor(Color.TRANSPARENT)

        (
                searchView.findViewById<View>(
                    androidx.appcompat.R.id.search_edit_frame
                )?.layoutParams as? LinearLayout.LayoutParams
                )?.let { params ->

                params.leftMargin = 0
                params.rightMargin = 0
            }

        (
                searchView.findViewById<View>(
                    androidx.appcompat.R.id.search_mag_icon
                )?.layoutParams as? LinearLayout.LayoutParams
                )?.let { params ->

                params.leftMargin = 12
                params.marginStart = 12
            }

        searchView.findViewById<EditText>(
            androidx.appcompat.R.id.search_src_text
        )?.apply {

            textSize = 14f

            setTextColor(
                ContextCompat.getColor(requireContext(), R.color.text_primary)
            )

            setHintTextColor(
                ContextCompat.getColor(requireContext(), R.color.text_secondary)
            )
        }

        searchView.setOnQueryTextListener(
            object : SearchView.OnQueryTextListener {

                override fun onQueryTextSubmit(
                    query: String?
                ): Boolean {

                    return false
                }

                override fun onQueryTextChange(
                    newText: String?
                ): Boolean {

                    viewModel.setSearchQuery(
                        newText.orEmpty()
                    )

                    return true
                }
            }
        )
    }

    // ------------------------------------------------------------
    // FRAGMENT RESUMED
    // ------------------------------------------------------------

    override fun onResume() {

        super.onResume()

        viewModel.startListening()

        if (::adapter.isInitialized) {

            adapter.notifyDataSetChanged()
        }

        (activity as? MainActivity)?.updateCartBadge()
    }

    // ------------------------------------------------------------
    // FRAGMENT VIEW CLEANUP
    // ------------------------------------------------------------

    override fun onDestroyView() {

        _binding?.shimmerViewContainer?.stopShimmer()

        super.onDestroyView()

        _binding = null
    }
}
