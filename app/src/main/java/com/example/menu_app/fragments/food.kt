package com.example.menu_app.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.menu_app.R
import com.example.menu_app.activities.FoodDetailActivity
import com.example.menu_app.activities.MainActivity
import com.example.menu_app.adapters.FoodAdapter
import com.example.menu_app.data.CartManager
import com.example.menu_app.data.MenuCategories
import com.example.menu_app.databinding.FragmentFoodBinding
import com.example.menu_app.databinding.ItemCategoryChipBinding
import com.example.menu_app.model.MenuUiState
import com.example.menu_app.model.MenuViewModel
import com.example.menu_app.utils.showMessage
import com.facebook.shimmer.Shimmer
import com.example.menu_app.auth.UserManager

/** The Menu tab: the live Firestore menu with search and category chips. */
open class FoodFragment : Fragment() {

    /** The only category shown, or null for the whole menu. */
    protected open val section: String? = null

    @get:StringRes
    protected open val sectionTitle: Int = R.string.menu_section_all

    @get:StringRes
    protected open val searchHint: Int = R.string.menu_search_all

    @get:StringRes
    protected open val emptyTitle: Int = R.string.menu_empty_title

    private var _binding: FragmentFoodBinding? = null
    private val binding get() = requireNotNull(_binding)

    private lateinit var adapter: FoodAdapter

    // Shared with the activity, so the menu stays loaded when switching tabs.
    private val viewModel: MenuViewModel by activityViewModels()

    private var shownCategories: List<String> = emptyList()

    protected open fun showHeader(main: MainActivity) {
        val firstName = UserManager.currentUser?.displayName.orEmpty().trim().substringBefore(' ')
        main.showHeader(
            getString(R.string.home_menu_title),
            if (firstName.isEmpty()) getString(R.string.home_menu_subtitle)
            else getString(R.string.home_menu_subtitle_name, firstName)
        )
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFoodBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        CartManager.init(requireContext().applicationContext)

        adapter = FoodAdapter(
            foodList = emptyList(),
            onItemClick = { FoodDetailActivity.start(requireContext(), it.id) },
            onCartUpdated = { (activity as? MainActivity)?.updateCartBadge() }
        )
        binding.recyclerViewFood.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerViewFood.adapter = adapter

        binding.shimmerViewContainer.setShimmer(
            Shimmer.AlphaHighlightBuilder()
                .setDuration(650L)
                .setBaseAlpha(0.70f)
                .setHighlightAlpha(1.0f)
                .setDirection(Shimmer.Direction.LEFT_TO_RIGHT)
                .build()
        )

        binding.tvSectionTitle.setText(sectionTitle)
        binding.etSearch.setHint(searchHint)
        // A single section has nothing to choose between.
        binding.categoryScrollView.isVisible = section == null
        binding.promoCard.isVisible = section == null

        // Always open with everything selected.
        shownCategories = emptyList()
        viewModel.open(section)
        viewModel.state.observe(viewLifecycleOwner, ::render)

        binding.etSearch.doAfterTextChanged { viewModel.setSearchQuery(it?.toString().orEmpty()) }
    }

    /** Shows the loading, menu, empty or error state. */
    private fun render(state: MenuUiState) {
        val loading = state is MenuUiState.Loading
        val items = (state as? MenuUiState.Content)?.items.orEmpty()

        binding.shimmerViewContainer.isVisible = loading
        if (loading) binding.shimmerViewContainer.startShimmer()
        else binding.shimmerViewContainer.stopShimmer()

        binding.recyclerViewFood.isVisible = items.isNotEmpty()
        binding.stateView.root.isVisible = false

        when (state) {
            is MenuUiState.Loading -> Unit

            is MenuUiState.Error -> binding.stateView.showMessage(
                R.string.menu_error_title,
                getString(
                    if (state.offline) R.string.menu_offline_message else R.string.menu_error_message
                ),
                R.string.menu_retry
            ) { viewModel.retry() }

            is MenuUiState.Content -> {
                adapter.updateList(items)
                renderCategories(state.categories)

                if (state.menuIsEmpty) {
                    binding.stateView.showMessage(
                        emptyTitle, getString(R.string.menu_empty_message), R.string.menu_retry
                    ) { viewModel.retry() }
                } else if (items.isEmpty()) {
                    binding.stateView.showMessage(
                        R.string.menu_no_matches_title,
                        getString(R.string.menu_no_matches_message),
                        R.string.menu_clear_search
                    ) { clearFilters() }
                }
            }
        }
    }

    private fun clearFilters() {
        binding.etSearch.setText("")
        binding.chipGroupCategories.check(R.id.chipAll)
    }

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

    override fun onResume() {
        super.onResume()
        viewModel.startListening()
        // Quantities can have changed on the details and cart screens.
        adapter.notifyDataSetChanged()
        (activity as? MainActivity)?.let {
            it.updateCartBadge()
            showHeader(it)
        }
    }

    override fun onDestroyView() {
        binding.shimmerViewContainer.stopShimmer()
        super.onDestroyView()
        _binding = null
    }
}
