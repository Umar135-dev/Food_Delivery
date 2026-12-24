package com.example.menu_app.activities

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.example.menu_app.R
import com.example.menu_app.data.PlaceOrderResult
import com.example.menu_app.utils.Money
import com.example.menu_app.utils.enableBrandEdgeToEdge
import com.example.menu_app.utils.applySystemBarInsets

class OrderConfirmationActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_ORDER_ID = "order_id"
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
        setContentView(R.layout.activity_order_confirmation)
        applySystemBarInsets()

        val eta = intent.getIntExtra(EXTRA_ETA, 0)
        val displayOrderId = intent.getStringExtra(EXTRA_ORDER_ID).orEmpty()
        findViewById<TextView>(R.id.tvOrderId).text =
            if (displayOrderId.isNotBlank()) "Order ID: #$displayOrderId" else "Order number unavailable"
        findViewById<TextView>(R.id.tvConfirmItems).text = intent.getStringExtra(EXTRA_ITEMS).orEmpty()
        findViewById<TextView>(R.id.tvConfirmAddress).text =
            "Delivering to: ${intent.getStringExtra(EXTRA_ADDRESS).orEmpty()}"
        findViewById<TextView>(R.id.tvConfirmEta).text =
            if (eta > 0) "Estimated delivery: about $eta minutes" else ""
        findViewById<TextView>(R.id.tvConfirmTotal).text =
            Money.format(intent.getLongExtra(EXTRA_TOTAL_CENTS, 0L))

        // Show the actual email/SMS submission results returned by the checkout server.
        val notice = findViewById<TextView>(R.id.tvConfirmNotice)
        val noticeText = intent.getStringExtra(EXTRA_NOTIFICATION_SUMMARY).orEmpty()
        notice.text = noticeText
        notice.visibility = if (noticeText.isBlank()) View.GONE else View.VISIBLE

        findViewById<Button>(R.id.btnViewOrders).setOnClickListener {
            startActivity(Intent(this, OrderHistoryActivity::class.java))
            finish()
        }
        findViewById<Button>(R.id.btnBackHome).setOnClickListener { goHome() }

        // Back should never return to the finished checkout.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
    }

    private fun goHome() {
        // Return directly to MainActivity; never relaunch the launcher splash.
        val homeIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(homeIntent)
        finish()
    }
}
