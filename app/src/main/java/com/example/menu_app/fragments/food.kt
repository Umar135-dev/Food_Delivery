package com.example.menu_app.fragments

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.widget.SearchView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.menu_app.R
import com.example.menu_app.activities.MainActivity
import com.example.menu_app.adapters.FoodAdapter
import com.example.menu_app.bottomsheet.FoodDetailBottomSheet
import com.example.menu_app.databinding.FragmentFoodBinding
import com.example.menu_app.model.MenuViewModel
import com.facebook.shimmer.Shimmer
import com.facebook.shimmer.ShimmerFrameLayout

class FoodFragment : Fragment() {

    private var _binding: FragmentFoodBinding? = null
    private val binding get() = requireNotNull(_binding)

    private lateinit var adapter: FoodAdapter

    private val viewModel: MenuViewModel by viewModels()

    private val handler = Handler(Looper.getMainLooper())

    // Remembers whether the initial shimmer has already been released.
    // This prevents replaying the loading animation unnecessarily
    // when the same fragment instance returns to the Food screen.
    private var shimmerReleased = false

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
    // SHOW LOADING PLACEHOLDERS
    // ------------------------------------------------------------

    private fun showFoodLoading() {

        binding.shimmerViewContainer.visibility = View.VISIBLE
        binding.shimmerViewContainer.startShimmer()

        binding.recyclerViewFood.visibility = View.GONE
        binding.layoutEmptyState.visibility = View.GONE
    }

    // ------------------------------------------------------------
    // SHOW FOOD CONTENT OR EMPTY STATE
    // ------------------------------------------------------------

    private fun showFoodContent(hasItems: Boolean) {

        binding.shimmerViewContainer.stopShimmer()
        binding.shimmerViewContainer.visibility = View.GONE

        binding.recyclerViewFood.visibility =
            if (hasItems) View.VISIBLE else View.GONE

        binding.layoutEmptyState.visibility =
            if (hasItems) View.GONE else View.VISIBLE
    }

    // ------------------------------------------------------------
    // RELEASE INITIAL SHIMMER
    // ------------------------------------------------------------

    private val shimmerReleaseRunnable = Runnable {

        if (_binding == null) {
            return@Runnable
        }

        shimmerReleased = true

        val hasItems = viewModel.filteredFoodList.value
            .orEmpty()
            .isNotEmpty()

        showFoodContent(hasItems)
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
        com.example.menu_app.data.CartManager.init(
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

        if (shimmerReleased) {

            // Returning to an already loaded Food screen.
            binding.shimmerViewContainer.stopShimmer()
            binding.shimmerViewContainer.visibility = View.GONE

            binding.recyclerViewFood.visibility = View.GONE
            binding.layoutEmptyState.visibility = View.GONE

        } else {

            // Initial Food screen loading.
            showFoodLoading()
        }

        // --------------------------------------------------------
        // OBSERVE FOOD DATA
        // --------------------------------------------------------

        viewModel.filteredFoodList.observe(
            viewLifecycleOwner
        ) { items ->

            // Update the existing adapter.
            adapter.updateList(items)

            if (items.isNotEmpty() && !shimmerReleased) {

                // Cached or locally available food data arrived.
                // Show it immediately instead of waiting for the timer.

                shimmerReleased = true

                handler.removeCallbacks(
                    shimmerReleaseRunnable
                )

                showFoodContent(true)

            } else if (shimmerReleased) {

                // Update the screen when food or category changes.
                showFoodContent(items.isNotEmpty())

            } else {

                // Keep the shimmer visible during initial loading.
                binding.recyclerViewFood.visibility = View.GONE
                binding.layoutEmptyState.visibility = View.GONE
            }
        }

        // --------------------------------------------------------
        // SEARCH
        // --------------------------------------------------------

        setupSearchView()

        // --------------------------------------------------------
        // CATEGORY FILTER
        // --------------------------------------------------------

        binding.chipGroupCategories.setOnCheckedStateChangeListener {
                _, checkedIds ->

            viewModel.setCategory(
                categoryForChip(checkedIds.firstOrNull())
            )
        }

        // Always start the Menu page with All selected.
        // Both food and drinks remain visible by default.

        if (
            binding.chipGroupCategories.checkedChipId != R.id.chipAll
        ) {

            binding.chipGroupCategories.check(R.id.chipAll)
        }

        viewModel.setCategory("All")

        viewModel.setSearchQuery(
            binding.searchView.query?.toString().orEmpty()
        )

        // --------------------------------------------------------
        // INITIAL SHIMMER RELEASE
        // --------------------------------------------------------

        if (!shimmerReleased) {

            handler.removeCallbacks(
                shimmerReleaseRunnable
            )

            handler.postDelayed(
                shimmerReleaseRunnable,
                SHIMMER_DURATION_MS
            )
        }
    }

    // ------------------------------------------------------------
    // CATEGORY MAPPING
    // ------------------------------------------------------------

    private fun categoryForChip(chipId: Int?): String {

        return when (chipId) {

            R.id.chipBurgers -> "Burgers"

            R.id.chipSandwiches -> "Sandwiches"

            R.id.chipFries -> "Fries"

            R.id.chipDrinks -> "Drinks"

            else -> "All"
        }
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
                Color.parseColor("#111111")
            )

            setHintTextColor(
                Color.parseColor("#9E9E9E")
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

        if (::adapter.isInitialized) {

            adapter.notifyDataSetChanged()
        }

        (activity as? MainActivity)?.updateCartBadge()
    }

    // ------------------------------------------------------------
    // FRAGMENT VIEW CLEANUP
    // ------------------------------------------------------------

    override fun onDestroyView() {

        handler.removeCallbacksAndMessages(null)

        _binding?.shimmerViewContainer?.stopShimmer()

        super.onDestroyView()

        _binding = null
    }

    // ------------------------------------------------------------
    // CONSTANTS
    // ------------------------------------------------------------

    private companion object {

        // Initial shimmer placeholder display duration.
        const val SHIMMER_DURATION_MS = 650L
    }
}