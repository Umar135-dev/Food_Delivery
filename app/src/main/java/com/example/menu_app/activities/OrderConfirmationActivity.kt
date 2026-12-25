package com.example.menu_app.activities

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.example.menu_app.R
import com.example.menu_app.data.OrderTotals
import com.example.menu_app.data.PlaceOrderResult
import com.example.menu_app.databinding.ActivityOrderConfirmationBinding
import com.example.menu_app.utils.applySystemBarInsets
import com.example.menu_app.utils.enableBrandEdgeToEdge
import com.example.menu_app.utils.openHome
import com.example.menu_app.utils.show

class OrderConfirmationActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_ORDER_ID = "order_id"
        private const val EXTRA_SUBTOTAL_CENTS = "subtotal_cents"
        private const val EXTRA_DELIVERY_CENTS = "delivery_cents"
        private const val EXTRA_TAX_CENTS = "tax_cents"
        private const val EXTRA_TOTAL_CENTS = "total_cents"
        private const val EXTRA_ETA = "eta_minutes"
        private const val EXTRA_ITEMS = "items_summary"
        private const val EXTRA_ADDRESS = "address_summary"
        private const val EXTRA_NOTIFICATION_SUMMARY = "notification_summary"

        fun start(
            context: Context,
            order: PlaceOrderResult,
            itemsSummary: String,
            addressSummary: String,
            notificationSummary: String = ""
        ) {
            context.startActivity(
                Intent(context, OrderConfirmationActivity::class.java)
                    .putExtra(EXTRA_ORDER_ID, order.displayOrderId)
                    .putExtra(EXTRA_SUBTOTAL_CENTS, order.totals.subtotalCents)
                    .putExtra(EXTRA_DELIVERY_CENTS, order.totals.deliveryCents)
                    .putExtra(EXTRA_TAX_CENTS, order.totals.taxCents)
                    .putExtra(EXTRA_TOTAL_CENTS, order.totals.totalCents)
                    .putExtra(EXTRA_ETA, order.etaMinutes)
                    .putExtra(EXTRA_ITEMS, itemsSummary)
                    .putExtra(EXTRA_ADDRESS, addressSummary)
                    .putExtra(EXTRA_NOTIFICATION_SUMMARY, notificationSummary)
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableBrandEdgeToEdge()
        val binding = ActivityOrderConfirmationBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(bottomId = R.id.bottomBar)

        val displayOrderId = intent.getStringExtra(EXTRA_ORDER_ID).orEmpty()
        binding.tvOrderId.text =
            if (displayOrderId.isNotBlank()) getString(R.string.confirm_order_id, displayOrderId)
            else getString(R.string.confirm_no_order_id)
        binding.tvConfirmItems.text = intent.getStringExtra(EXTRA_ITEMS).orEmpty()
        binding.tvConfirmAddress.text = intent.getStringExtra(EXTRA_ADDRESS).orEmpty()

        val eta = intent.getIntExtra(EXTRA_ETA, 0)
        binding.tvConfirmEta.isVisible = eta > 0
        binding.tvConfirmEta.text = getString(R.string.confirm_eta, eta)

        binding.priceSummary.show(
            OrderTotals(
                subtotalCents = intent.getLongExtra(EXTRA_SUBTOTAL_CENTS, 0L),
                deliveryCents = intent.getLongExtra(EXTRA_DELIVERY_CENTS, 0L),
                taxCents = intent.getLongExtra(EXTRA_TAX_CENTS, 0L),
                totalCents = intent.getLongExtra(EXTRA_TOTAL_CENTS, 0L)
            )
        )

        // Show the actual email/SMS submission results returned by the checkout server.
        val notice = intent.getStringExtra(EXTRA_NOTIFICATION_SUMMARY).orEmpty()
        binding.tvConfirmNotice.text = notice
        binding.cardNotice.isVisible = notice.isNotBlank()

        binding.btnViewOrders.setOnClickListener {
            startActivity(Intent(this, OrderHistoryActivity::class.java))
            finish()
        }
        binding.btnBackHome.setOnClickListener { openHome() }

        // Back should never return to the finished checkout.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = openHome()
        })
    }
}
