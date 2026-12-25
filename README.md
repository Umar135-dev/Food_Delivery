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

## Server configuration

The checkout API is an Express app (`functions/index.js`). It reads every secret from environment variables set on the host, for example Vercel Project Settings > Environment Variables. Never put these values in source code or in the Android app.

| Variable | Purpose |
|----------|---------|
| `FIREBASE_SERVICE_ACCOUNT_JSON` | Full service account JSON for Firebase Admin |
| `FIREBASE_PROJECT_ID` | Firebase project ID |
| `FIREBASE_STORAGE_BUCKET` | Bucket for uploaded menu images (optional; default `PROJECT_ID.firebasestorage.app`) |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASS`, `SMTP_FROM` | Order confirmation email (optional) |
| `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_FROM` | Order confirmation SMS (optional) |

Keep service account key files outside this project folder. Never set `FIREBASE_AUTH_EMULATOR_HOST` on a live server, because it turns off token signature checks.

### Administrators

An administrator is a verified Firebase account with the custom claim `admin: true`. The server checks it on every `/admin` request. Run this on your own computer, with `GOOGLE_APPLICATION_CREDENTIALS` pointing to a key file outside the project:

```bash
cd functions
node scripts/setAdmin.js --project PROJECT_ID --uid USER_UID --grant            # preview
node scripts/setAdmin.js --project PROJECT_ID --uid USER_UID --grant --confirm  # apply
```

Use `--revoke` to remove the role. This also signs the user out.

### Administrator API

Every path needs `Authorization: Bearer <Firebase ID token>` from an administrator. Every change is recorded in `adminAudit` in the same transaction.

| Endpoint | Purpose |
|----------|---------|
| `GET /admin/me` | Check that the account is an administrator |
| `GET /admin/menu`, `GET /admin/menu/:id` | Read menu items, including archived ones |
| `POST /admin/menu` | Add an item: `name`, `price` (rupees) and `category` required; `subtitle`, `description`, `imageUrl` (https), `available`, `maxQuantity` optional |
| `PATCH /admin/menu/:id` | Change any of those fields, including availability |
| `DELETE /admin/menu/:id`, `POST /admin/menu/:id/restore` | Archive or restore an item |
| `POST /admin/images` | Upload a JPEG, PNG or WebP file (4 MB limit); returns the `imageUrl` to save on an item |
| `GET /admin/categories`, `POST /admin/categories` | List or create categories |
| `PATCH /admin/categories/:name`, `DELETE /admin/categories/:name` | Rename, activate or deactivate; delete when empty |
| `GET /admin/orders?status=&limit=&after=` | Orders of all customers, newest first |
| `GET /admin/orders/:uid/:orderId`, `PATCH /admin/orders/:uid/:orderId` | Read an order or change its `status` |
| `GET /admin/pricing`, `PATCH /admin/pricing` | `deliveryFee`, `freeDeliveryFrom` (rupees) and `taxPercent` |
| `GET /admin/audit?limit=&after=` | Recent administrator changes |

The order list needs the Firestore indexes in `firestore.indexes.json`. They are not deployed automatically.

### Tests

`npm test` in `functions/` runs the API and Firestore rules tests on local emulators. It never uses the live project.

## Roadmap

- [ ] Real-time order status tracking
- [ ] Payment gateway integration
- [ ] Location-based address detection
- [ ] Unit and UI tests

## Author

**Muhammad Umar** – Android Developer
[LinkedIn](https://linkedin.com/in/muhammad-umar-009048267) · umarajmal162@gmail.com
