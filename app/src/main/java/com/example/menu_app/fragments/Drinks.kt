package com.example.menu_app.fragments

import com.example.menu_app.R
import com.example.menu_app.activities.MainActivity
import com.example.menu_app.data.MenuCategories

/** The Drinks tab: the same live menu, cards and search as the Menu tab, limited to drinks. */
class Drinks : FoodFragment() {
    override val section = MenuCategories.DRINKS
    override val sectionTitle = R.string.menu_section_drinks
    override val searchHint = R.string.menu_search_drinks
    override val emptyTitle = R.string.drinks_empty_title

    override fun showHeader(main: MainActivity) =
        main.showHeader(getString(R.string.home_drinks_title), getString(R.string.home_drinks_subtitle))
}
