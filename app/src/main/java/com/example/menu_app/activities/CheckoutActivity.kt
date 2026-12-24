package com.example.menu_app.activities

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.location.Address as GeoAddress
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.menu_app.R
import com.example.menu_app.data.Address
import com.example.menu_app.data.CartManager
import com.example.menu_app.repository.AddressRepository
import com.example.menu_app.repository.OrderRepository
import com.example.menu_app.utils.Money
import com.example.menu_app.utils.PriceEstimator
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.material.button.MaterialButton
import java.util.Locale
import java.util.UUID

class CheckoutActivity : AppCompatActivity() {

    private val addressRepository = AddressRepository()
    private val orderRepository = OrderRepository()

    private var savedAddress: Address? = null
    private var clientRequestId: String = UUID.randomUUID().toString()
    private var placing = false

    private var locationCancel: CancellationTokenSource? = null
    private var selectedLatitude: Double? = null
    private var selectedLongitude: Double? = null
    private var settingAddressProgrammatically = false

    private val fusedClient by lazy {
        LocationServices.getFusedLocationProviderClient(this)
    }

    private lateinit var etFullName: EditText
    private lateinit var etPhone: EditText
    private lateinit var etAddress: EditText
    private lateinit var tvOrderTotal: TextView
    private lateinit var btnSaveNext: Button
    private lateinit var btnUseLocation: MaterialButton

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true

            if (granted) {
                fetchLocation()
            } else {
                Toast.makeText(
                    this,
                    "Location permission denied. Please type your address.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_checkout)
        applyInsetsWithKeyboard()
        CartManager.init(applicationContext)

        savedInstanceState?.getString(STATE_REQUEST_ID)?.let { clientRequestId = it }

        etFullName = findViewById(R.id.etFullName)
        etPhone = findViewById(R.id.etPhone)
        btnUseLocation = findViewById(R.id.btnUseLocation)
        etAddress = findViewById(R.id.etAddress)
        tvOrderTotal = findViewById(R.id.tvOrderTotal)
        btnSaveNext = findViewById(R.id.btnSaveNext)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnEditAddress).setOnClickListener { fillFormFromSaved() }
        btnSaveNext.setOnClickListener { onSaveAndNext() }
        btnUseLocation.setOnClickListener { checkLocationPermissionAndFetch() }

        // When a field gets focus (keyboard opens), scroll the form so the whole field is visible.
        scrollFieldIntoViewOnFocus(etFullName, etPhone, etAddress)

        etAddress.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!settingAddressProgrammatically) {
                    selectedLatitude = null
                    selectedLongitude = null
                }
            }
        })

        if (CartManager.getItems().none { it.available }) {
            Toast.makeText(this, "Your cart is empty", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        loadSavedAddress()
        loadServerTotal()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_REQUEST_ID, clientRequestId)
    }

    /**
     * Edge-to-edge screens are NOT resized by the keyboard on their own, so the keyboard
     * used to sit on top of the form and the Save button. This pads the root by the
     * keyboard height, which shrinks the page to the space above the keyboard:
     *  - the form (ScrollView) becomes scrollable inside that space,
     *  - the order total + "Save and Next" bar stays visible right above the keyboard.
     * When the keyboard is closed it falls back to the normal system-bar padding.
     */
    private fun applyInsetsWithKeyboard() {
        val root = findViewById<View>(R.id.main)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    /** Scrolls the form so the focused field is fully visible once the keyboard has opened. */
    private fun scrollFieldIntoViewOnFocus(vararg fields: EditText) {
        for (field in fields) {
            field.setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) {
                    // Wait for the keyboard to finish resizing the page, then scroll.
                    v.postDelayed({
                        v.requestRectangleOnScreen(Rect(0, 0, v.width, v.height), false)
                    }, 250L)
                }
            }
        }
    }

    private fun checkLocationPermissionAndFetch() {
        val fineGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (fineGranted || coarseGranted) {
            fetchLocation()
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchLocation() {
        val locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        val isGpsEnabled = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        val isNetworkEnabled = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)

        if (!isGpsEnabled && !isNetworkEnabled) {
            Toast.makeText(this, "Please turn on Location / GPS services.", Toast.LENGTH_LONG).show()
            try {
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            } catch (_: Exception) {
                // Ignore if settings activity cannot be launched
            }
            return
        }

        btnUseLocation.isEnabled = false
        btnUseLocation.text = "Fetching location..."

        locationCancel?.cancel()
        val cancelTokenSource = CancellationTokenSource()
        locationCancel = cancelTokenSource

        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .build()

        fusedClient.getCurrentLocation(request, cancelTokenSource.token)
            .addOnSuccessListener { location: Location? ->
                btnUseLocation.isEnabled = true
                btnUseLocation.text = "Use my current location"
                if (location != null) {
                    selectedLatitude = location.latitude
                    selectedLongitude = location.longitude
                    geocodeLocation(location.latitude, location.longitude)
                } else {
                    Toast.makeText(this, "Unable to get location. Please type your address.", Toast.LENGTH_SHORT).show()
                }
            }
            .addOnFailureListener { e ->
                btnUseLocation.isEnabled = true
                btnUseLocation.text = "Use my current location"
                Toast.makeText(this, "Error getting location: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun geocodeLocation(lat: Double, lng: Double) {
        val geocoder = Geocoder(this, Locale.getDefault())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<GeoAddress>) {
                    val address = addresses.firstOrNull()
                    runOnUiThread {
                        if (address != null) {
                            displayGeocodedAddress(address)
                        } else {
                            Toast.makeText(this@CheckoutActivity, "Location found ($lat, $lng)", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                override fun onError(errorMessage: String?) {
                    runOnUiThread {
                        Toast.makeText(this@CheckoutActivity, "Geocoding error: $errorMessage", Toast.LENGTH_SHORT).show()
                    }
                }
            })
        } else {
            Thread {
                try {
                    @Suppress("DEPRECATION")
                    val addresses = geocoder.getFromLocation(lat, lng, 1)
                    val address = addresses?.firstOrNull()
                    runOnUiThread {
                        if (address != null) {
                            displayGeocodedAddress(address)
                        } else {
                            Toast.makeText(this@CheckoutActivity, "Location found ($lat, $lng)", Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (_: Exception) {
                    runOnUiThread {
                        Toast.makeText(this@CheckoutActivity, "Error getting address details", Toast.LENGTH_SHORT).show()
                    }
                }
            }.start()
        }
    }

    private fun displayGeocodedAddress(address: GeoAddress) {
        val addressParts = mutableListOf<String>()
        for (i in 0..address.maxAddressLineIndex) {
            address.getAddressLine(i)?.let { addressParts.add(it) }
        }
        val fullAddress = if (addressParts.isNotEmpty()) {
            addressParts.joinToString(", ")
        } else {
            listOfNotNull(
                address.subThoroughfare,
                address.thoroughfare,
                address.locality,
                address.adminArea,
                address.postalCode
            ).joinToString(", ")
        }

        settingAddressProgrammatically = true
        etAddress.setText(fullAddress)
        settingAddressProgrammatically = false
    }

    private fun loadSavedAddress() {
        val card = findViewById<View>(R.id.cardSavedAddress)
        card.visibility = View.GONE
        addressRepository.list { result ->
            result.onSuccess { list ->
                val first = list.firstOrNull() ?: return@onSuccess
                savedAddress = first
                findViewById<TextView>(R.id.tvAddressLabel).text = first.label
                findViewById<TextView>(R.id.tvAddressPhone).text = first.phone
                findViewById<TextView>(R.id.tvAddressLine).text =
                    "${first.fullName}\n${first.summary()}"
                card.visibility = View.VISIBLE
            }
        }
    }

    private fun loadServerTotal() {
        val items = CartManager.getItems()
        tvOrderTotal.text = Money.format(PriceEstimator.estimate(items).totalCents) + " (est.)"
        orderRepository.quote(items) { result ->
            result.onSuccess { quote ->
                tvOrderTotal.text = Money.format(quote.totals.totalCents)
            }.onFailure {
                Toast.makeText(this, OrderRepository.describe(it), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun fillFormFromSaved() {
        val a = savedAddress ?: return
        etFullName.setText(a.fullName)
        etPhone.setText(if (isValidPhone(a.phone.trim())) a.phone.trim() else "")
        settingAddressProgrammatically = true
        etAddress.setText(a.summary())
        settingAddressProgrammatically = false
        selectedLatitude = a.latitude
        selectedLongitude = a.longitude
        etFullName.requestFocus()
    }

    private fun onSaveAndNext() {
        if (placing) return

        val selectedAddress: Address = if (formIsEmpty() && (savedAddress != null)) {
            val saved = savedAddress!!
            if (!isValidPhone(saved.phone.trim())) {
                // This saved address was stored before the 11-digit rule: ask for a correct number.
                fillFormFromSaved()
                etPhone.error = PHONE_ERROR
                etPhone.requestFocus()
                return
            }
            saved
        } else {
            readAndValidateForm() ?: return
        }

        // Freeze exactly what the user selected/entered for this order. This snapshot
        // is sent to the server and later stored with the order history record.
        val addressSnapshot = selectedAddress.copy(
            fullName = selectedAddress.fullName.trim(),
            phone = selectedAddress.phone.trim(),
            formattedAddress = selectedAddress.summary().trim()
        )

        val items = CartManager.getItems()
        if (items.any { !it.available }) {
            Toast.makeText(this, "Remove unavailable items from your cart first", Toast.LENGTH_LONG).show()
            return
        }

        setPlacing(value = true)
        orderRepository.placeOrder(
            items = items,
            address = addressSnapshot,
            deliveryInstructions = "",
            orderNotes = "",
            clientRequestId = clientRequestId,
        ) { result ->
            result.onSuccess { order ->
                val summary = items.joinToString(", ") { "${it.quantity} x ${it.name}" }
                val addressSummary = addressSnapshot.summary()

                if (addressSnapshot.id.isBlank()) {
                    addressRepository.save(addressSnapshot) { }
                }

                // The server has already saved the order. Clear the cart now and do not
                // create another order while the customer reads the notification result.
                CartManager.clear()
                com.example.menu_app.model.CartManager.clearCart()
                clientRequestId = UUID.randomUUID().toString()
                setPlacing(value = false)

                val notificationSummary = buildNotificationSummary(order)
                showOrderPlacedDialog(
                    order = order,
                    itemsSummary = summary,
                    addressSummary = addressSummary,
                    notificationSummary = notificationSummary
                )
            }.onFailure {
                setPlacing(value = false)
                Toast.makeText(this, OrderRepository.describe(it), Toast.LENGTH_LONG).show()
            }
        }
    }

    /**
     * Builds customer-facing text from the email/SMS statuses returned by the server.
     * A failed notification never means the order itself failed: the order is already saved.
     */
    private fun buildNotificationSummary(order: com.example.menu_app.data.PlaceOrderResult): String {
        val emailLine = formatNotificationLine("Email", order.notifications.email)
        val smsLine = formatNotificationLine("SMS", order.notifications.sms)
        return "$emailLine\n$smsLine"
    }

    private fun formatNotificationLine(
        channelName: String,
        result: com.example.menu_app.data.NotificationChannelResult
    ): String {
        val destination = result.destination.trim()
        return when (result.status.lowercase()) {
            "sent" -> when (channelName) {
                "SMS" -> if (destination.isNotBlank()) {
                    "SMS confirmation accepted by the provider for $destination."
                } else {
                    "SMS confirmation accepted by the provider."
                }
                else -> if (destination.isNotBlank()) {
                    "Email confirmation accepted by the mail provider for $destination."
                } else {
                    "Email confirmation accepted by the mail provider."
                }
            }
            "not_configured" -> "$channelName confirmation was not sent because this service is not configured yet."
            "no_recipient" -> "No email address was found for this account, so an email confirmation could not be sent."
            "invalid_phone" -> "SMS was not sent because the checkout phone number is not a supported mobile number."
            "failed" -> "$channelName confirmation could not be sent right now. Your order is still placed."
            else -> "The $channelName confirmation status could not be verified. Please check your messages shortly."
        }
    }

    private fun showOrderPlacedDialog(
        order: com.example.menu_app.data.PlaceOrderResult,
        itemsSummary: String,
        addressSummary: String,
        notificationSummary: String
    ) {
        val message = buildString {
            append("Your order #")
            append(order.displayOrderId)
            append(" has been placed successfully.\n\n")
            append("Items: ")
            append(itemsSummary)
            append("\nTotal: ")
            append(Money.format(order.totals.totalCents))
            append("\n\n")
            append(notificationSummary)
            append("\n\nYour order is saved even if an email or SMS could not be sent.")
        }

        AlertDialog.Builder(this)
            .setTitle("Order placed successfully")
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton("View order confirmation") { _, _ ->
                OrderConfirmationActivity.start(
                    context = this,
                    order = order,
                    itemsSummary = itemsSummary,
                    addressSummary = addressSummary,
                    notificationSummary = notificationSummary
                )
                finish()
            }
            .show()
    }

    private fun setPlacing(value: Boolean) {
        placing = value
        btnSaveNext.isEnabled = !value
        btnSaveNext.alpha = if (value) 0.5f else 1f
        btnSaveNext.text = if (value) "Placing order..." else "Save and Next"
    }

    /** Pakistan mobile number: exactly 11 digits, digits only, starting with 03 (e.g. 03001234567). */
    private fun isValidPhone(phone: String): Boolean = PHONE_REGEX.matches(phone)

    private fun formIsEmpty(): Boolean = listOf(
        etFullName, etPhone, etAddress
    ).all { it.text.toString().trim().isEmpty() }

    private fun readAndValidateForm(): Address? {
        val name = etFullName.text.toString().trim()
        val phone = etPhone.text.toString().trim()
        val fullAddress = etAddress.text.toString().trim()

        var firstError: EditText? = null
        fun check(field: EditText, ok: Boolean, message: String) {
            if (!ok) {
                field.error = message
                if (firstError == null) firstError = field
            }
        }
        check(etFullName, name.length >= 2, "Enter your full name")
        check(etPhone, isValidPhone(phone), PHONE_ERROR)
        check(etAddress, fullAddress.isNotEmpty(), "Enter delivery address")

        firstError?.let {
            it.requestFocus()
            return null
        }

        return Address(
            fullName = name,
            phone = phone,
            formattedAddress = fullAddress,
            roadArea = fullAddress,
            latitude = selectedLatitude,
            longitude = selectedLongitude
        )
    }

    companion object {
        private const val STATE_REQUEST_ID = "client_request_id"

        // To accept ANY 11 digits (for example landlines), change the pattern to "[0-9]{11}".
        private val PHONE_REGEX = Regex("03[0-9]{9}")
        private const val PHONE_ERROR = "Enter 11 digits starting with 03, e.g. 03001234567"
    }
}