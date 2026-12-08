# Menu App – Food Delivery (Android)

A native Android food ordering app with email and Google sign-in, a Firestore-backed menu, saved delivery addresses, order history and a **server-side checkout** built on Firebase Cloud Functions. Prices are always calculated on the server, so the app never trusts totals sent from the phone.

## Features

- **Authentication**: email/password registration with email verification, login, password reset, and Google Sign-In through Android Credential Manager
- **Menu**: Food and Drinks tabs loaded from Cloud Firestore, with category filters, search and shimmer loading placeholders
- **Food detail** bottom sheet with quantity and a note for the kitchen
- **Cart**: quantity controls, unavailable-item handling and an instant local price estimate
- **Checkout**: delivery address selection, authenticated *quote-before-order* and order placement through Cloud Functions
- **Saved addresses** stored per user in Firestore
- **Order history** and an order confirmation screen
- **Profile** and About screens, custom floating pill navigation bar and UI animations

## Architecture

```
app/src/main/java/com/example/menu_app/
 ├── activities/    Auth, Register, Cart, Checkout, OrderHistory, Profile ...
 ├── fragments/     Food, Drinks, About
 ├── model/         MenuViewModel (LiveData), cart state
 ├── repository/    MenuRepository, AddressRepository, OrderRepository
 ├── data/          Models, Backend (Firebase Functions / Firestore access), CartManager
 ├── adapters/      RecyclerView adapters
 ├── views/         FloatingPillNav (custom view)
 └── utils/         Money (cents-based), validators, animations
functions/          Node.js Cloud Functions (checkout and order logic)
```

- **MVVM** with `ViewModel` and `LiveData` for the menu screens, and a repository layer around Firebase.
- **Money is handled in whole cents** (`Long`) to avoid rounding errors.
- The cart shows a **local estimate** only. The real subtotal, delivery fee and tax come from the Cloud Function, which verifies the user's Firebase ID token (including email-verified status) and validates the cart before an order is saved.

## Tech Stack

| Area | Technology |
|------|------------|
| Language | Kotlin (Android), JavaScript (Node.js backend) |
| UI | XML layouts, ViewBinding, Material Components, RecyclerView, Shimmer, Glide |
| Architecture | MVVM, ViewModel, LiveData, Repository pattern |
| Backend | Firebase Authentication, Cloud Firestore, Firebase Cloud Functions (Node.js, Express, Firebase Admin SDK) |
| Sign-in | Android Credential Manager, Google ID |
| SDK | minSdk 24, targetSdk 37 |

## Getting Started

1. Clone the repo and open it in **Android Studio**.
2. Create your own Firebase project and enable **Authentication** (Email/Password and Google) and **Cloud Firestore**.
3. Add your Android app to Firebase and replace `app/google-services.json` with your own file. Add your SHA-1 fingerprint for Google Sign-In.
4. Add menu documents to a Firestore collection named `menu`.
5. Deploy the backend:
   ```bash
   cd functions
   npm install
   firebase deploy --only functions
   ```
   For local testing, run `npm run serve` to start the Firebase emulators.
6. Run the app on a device or emulator.

## Roadmap

- [ ] Real-time order status tracking
- [ ] Payment gateway integration
- [ ] Location-based address detection
- [ ] Unit and UI tests

## Author

**Muhammad Umar** – Android Developer
[LinkedIn](https://linkedin.com/in/muhammad-umar-009048267) · umarajmal162@gmail.com
