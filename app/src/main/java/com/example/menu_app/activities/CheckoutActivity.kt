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
import android.widget.EditText
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.example.menu_app.R
import com.example.menu_app.data.Address
import com.example.menu_app.data.CartManager
import com.example.menu_app.data.OrderLine
import com.example.menu_app.data.OrderTotals
import com.example.menu_app.databinding.ActivityCheckoutBinding
import com.example.menu_app.network.ApiException
import com.example.menu_app.repository.AddressRepository
import com.example.menu_app.repository.OrderRepository
import com.example.menu_app.utils.Money
import com.example.menu_app.utils.PriceEstimator
import com.example.menu_app.utils.applySystemBarInsets
import com.example.menu_app.utils.enableBrandEdgeToEdge
import com.example.menu_app.utils.show
import com.example.menu_app.utils.showOrderLines
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.material.textfield.TextInputLayout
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

    private lateinit var binding: ActivityCheckoutBinding

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true

            if (granted) {
                fetchLocation()
            } else {
                showLocationMessage(R.string.checkout_location_denied)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableBrandEdgeToEdge()
        binding = ActivityCheckoutBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(bottomId = R.id.bottomBar, hideBottomWhenCramped = true)
        CartManager.init(applicationContext)

        savedInstanceState?.getString(STATE_REQUEST_ID)?.let { clientRequestId = it }

        binding.btnBack.setOnClickListener { finish() }
        binding.btnEditAddress.setOnClickListener { fillFormFromSaved() }
        binding.btnSaveNext.setOnClickListener { onSaveAndNext() }
        binding.btnUseLocation.setOnClickListener { checkLocationPermissionAndFetch() }
        binding.btnRetryTotal.setOnClickListener { loadServerTotal() }

        // Leaving while the order is being sent would hide its result.
        onBackPressedDispatcher.addCallback(this, leaveBlocker)

        for (field in listOf(binding.tilFullName, binding.tilPhone, binding.tilAddress)) {
            field.editText?.doAfterTextChanged { field.error = null }
        }

        // When a field gets focus (keyboard opens), scroll the form so the whole field is visible.
        scrollFieldIntoViewOnFocus(binding.etFullName, binding.etPhone, binding.etAddress)

        // Typing another address makes the coordinates of the old one wrong.
        binding.etAddress.doAfterTextChanged {
            if (!settingAddressProgrammatically) {
                selectedLatitude = null
                selectedLongitude = null
            }
        }

        if (CartManager.getItems().none { it.available }) {
            finish()
            return
        }

        loadSavedAddress()
        loadServerTotal()
    }

    override fun onDestroy() {
        locationCancel?.cancel()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_REQUEST_ID, clientRequestId)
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
            showLocationMessage(R.string.checkout_location_off)
            try {
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            } catch (_: Exception) {
                // Ignore if settings activity cannot be launched
            }
            return
        }

        binding.tilAddress.helperText = null
        setLocating(true)

        locationCancel?.cancel()
        val cancelTokenSource = CancellationTokenSource()
        locationCancel = cancelTokenSource

        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .build()

        fusedClient.getCurrentLocation(request, cancelTokenSource.token)
            .addOnSuccessListener { location: Location? ->
                setLocating(false)
                if (location != null) {
                    selectedLatitude = location.latitude
                    selectedLongitude = location.longitude
                    geocodeLocation(location.latitude, location.longitude)
                } else {
                    showLocationMessage(R.string.checkout_location_failed)
                }
            }
            .addOnFailureListener {
                setLocating(false)
                showLocationMessage(R.string.checkout_location_failed)
            }
    }

    private fun setLocating(locating: Boolean) {
        binding.btnUseLocation.isEnabled = !locating
        binding.btnUseLocation.setText(
            if (locating) R.string.checkout_locating else R.string.checkout_use_location
        )
    }

    /** Explains the problem beside the address field, where the customer can type instead. */
    private fun showLocationMessage(message: Int) {
        binding.tilAddress.helperText = getString(message)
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
                            showLocationMessage(R.string.checkout_location_no_address)
                        }
                    }
                }

                override fun onError(errorMessage: String?) {
                    runOnUiThread {
                        showLocationMessage(R.string.checkout_location_no_address)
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
                            showLocationMessage(R.string.checkout_location_no_address)
                        }
                    }
                } catch (_: Exception) {
                    runOnUiThread {
                        showLocationMessage(R.string.checkout_location_no_address)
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
        binding.etAddress.setText(fullAddress)
        settingAddressProgrammatically = false
    }

    private fun loadSavedAddress() {
        addressRepository.list { result ->
            result.onSuccess { list ->
                val first = list.firstOrNull() ?: return@onSuccess
                savedAddress = first
                binding.tvAddressLabel.text = first.label
                binding.tvAddressPhone.text = first.phone
                binding.tvAddressLine.text = "${first.fullName}\n${first.summary()}"
                binding.cardSavedAddress.isVisible = true
            }
        }
    }

    /** Shows an estimate at once, then the total calculated by the server. */
    private fun loadServerTotal() {
        val items = CartManager.getItems()
        val estimate = PriceEstimator.estimate(items)

        binding.listItems.showOrderLines(items.map(::OrderLine))
        showTotals(estimate)
        showPriceNote(getString(R.string.price_checking))
        binding.btnRetryTotal.isVisible = false

        orderRepository.quote(items) { result ->
            if (isDestroyed) return@quote
            result.onSuccess { quote ->
                showTotals(quote.totals)
                val changed = quote.totals.subtotalCents != estimate.subtotalCents
                showPriceNote(if (changed) getString(R.string.price_changed) else null)
            }.onFailure {
                showPriceNote(getString(R.string.price_not_confirmed, OrderRepository.describe(it)), true)
                binding.btnRetryTotal.isVisible = true
            }
        }
    }

    private fun showTotals(totals: OrderTotals) {
        binding.priceSummary.show(totals)
        binding.tvOrderTotal.text = Money.format(totals.totalCents)
    }

    private fun showPriceNote(text: String?, isError: Boolean = false) {
        binding.tvPriceNote.isVisible = text != null
        binding.tvPriceNote.text = text
        binding.tvPriceNote.setTextColor(
            ContextCompat.getColor(this, if (isError) R.color.status_error else R.color.text_secondary)
        )
    }

    private fun fillFormFromSaved() {
        val a = savedAddress ?: return
        binding.etFullName.setText(a.fullName)
        binding.etPhone.setText(if (isValidPhone(a.phone.trim())) a.phone.trim() else "")
        settingAddressProgrammatically = true
        binding.etAddress.setText(a.summary())
        settingAddressProgrammatically = false
        selectedLatitude = a.latitude
        selectedLongitude = a.longitude
        binding.etFullName.requestFocus()
    }

    private fun onSaveAndNext() {
        if (placing) return

        val selectedAddress: Address = if (formIsEmpty() && (savedAddress != null)) {
            val saved = savedAddress!!
            if (!isValidPhone(saved.phone.trim())) {
                // This saved address was stored before the 11-digit rule: ask for a correct number.
                fillFormFromSaved()
                binding.tilPhone.error = getString(R.string.checkout_phone_error)
                binding.etPhone.requestFocus()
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
            showOrderError(getString(R.string.cart_remove_unavailable))
            return
        }

        showOrderError(null)
        setPlacing(value = true)
        orderRepository.placeOrder(
            items = items,
            address = addressSnapshot,
            deliveryInstructions = "",
            orderNotes = "",
            clientRequestId = clientRequestId,
        ) { result ->
            result.onSuccess { order ->
                val summary = items.joinToString("\n") { "${it.quantity} x ${it.name}" }
                val addressSummary = addressSnapshot.summary()

                if (addressSnapshot.id.isBlank()) {
                    addressRepository.save(addressSnapshot) { }
                }

                // The server has already saved the order, so clear the cart.
                CartManager.clear()
                clientRequestId = UUID.randomUUID().toString()
                setPlacing(value = false)

                OrderConfirmationActivity.start(
                    context = this,
                    order = order,
                    itemsSummary = summary,
                    addressSummary = addressSummary,
                    notificationSummary = buildNotificationSummary(order)
                )
                finish()
            }.onFailure {
                setPlacing(value = false)
                val message = OrderRepository.describe(it)
                // Without an answer from the server the order may exist. The same request ID is
                // sent again, so the server returns that order instead of creating another.
                showOrderError(
                    if (it is ApiException) message else getString(R.string.checkout_not_confirmed, message)
                )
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

    private val leaveBlocker = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = Unit
    }

    private fun showOrderError(message: String?) {
        binding.tvOrderError.isVisible = message != null
        binding.tvOrderError.text = message
    }

    private fun setPlacing(value: Boolean) {
        placing = value
        leaveBlocker.isEnabled = value
        binding.btnBack.isEnabled = !value
        binding.progressPlacing.isVisible = value
        binding.btnSaveNext.isEnabled = !value
        binding.btnSaveNext.setText(
            if (value) R.string.checkout_placing else R.string.checkout_save_next
        )
    }

    /** Pakistan mobile number: exactly 11 digits, digits only, starting with 03 (e.g. 03001234567). */
    private fun isValidPhone(phone: String): Boolean = PHONE_REGEX.matches(phone)

    private fun formIsEmpty(): Boolean = listOf(
        binding.etFullName, binding.etPhone, binding.etAddress
    ).all { it.text.toString().trim().isEmpty() }

    private fun readAndValidateForm(): Address? {
        val name = binding.etFullName.text.toString().trim()
        val phone = binding.etPhone.text.toString().trim()
        val fullAddress = binding.etAddress.text.toString().trim()

        var firstError: TextInputLayout? = null
        fun check(field: TextInputLayout, ok: Boolean, message: Int) {
            field.error = if (ok) null else getString(message)
            if (!ok && firstError == null) firstError = field
        }
        check(binding.tilFullName, name.length >= 2, R.string.checkout_name_error)
        check(binding.tilPhone, isValidPhone(phone), R.string.checkout_phone_error)
        check(binding.tilAddress, fullAddress.isNotEmpty(), R.string.checkout_address_error)

        firstError?.let {
            it.editText?.requestFocus()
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
    }
}
