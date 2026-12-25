package com.example.menu_app.fragments

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.example.menu_app.BuildConfig
import com.example.menu_app.R
import com.example.menu_app.activities.MainActivity
import com.example.menu_app.activities.OrderHistoryActivity
import com.example.menu_app.databinding.FragmentAboutBinding

/** What the app does and where to get help. Account details and logout are on the Profile screen. */
class About : Fragment() {

    private var _binding: FragmentAboutBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAboutBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnOrderHistory.setOnClickListener {
            startActivity(Intent(requireContext(), OrderHistoryActivity::class.java))
        }
        binding.tvVersion.text = getString(R.string.about_version, BuildConfig.VERSION_NAME)
    }

    override fun onResume() {
        super.onResume()
        (activity as? MainActivity)?.showHeader(
            getString(R.string.home_about_title), getString(R.string.home_about_subtitle)
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
