# Baon

A local PHP allowance tracker for Android 8.0 and newer. Open the repository in Android Studio or use the included Gradle wrapper with JDK 17, Android SDK 37 and an emulator. Set ANDROID_HOME or put the SDK path in local.properties.

```
./gradlew assembleDebug
./gradlew lint testDebugUnitTest connectedDebugAndroidTest
```

The debug APK is under `app/build/outputs/apk/debug/`. Use a test emulator. Instrumented tests clear the app's test ledger. The connected test task can uninstall the app afterwards.

## Ledger conventions

- Enter up to two decimal places. Payments, deposits, withdrawals, bills, limits, presets, debts and repayments are positive whole centavos in Long columns. The per-entry ceiling is ₱999,999,999.99. A negative cash balance is allowed. Withdrawals and repayments cannot exceed their respective outstanding amounts.
- The dashboard shows lifetime totals through the device's local date. Saved means deposits less withdrawals. Debts change cash and never inflate expense charts. The database stores a schedule once. A payment is identified by its schedule and occurrence date. Editing or deleting a schedule changes its whole history. Monthly dates clamp to the last day and return to the original anchor when available.
- Calendar months define budget periods. Warnings appear in Plan and Home. Safe to spend rounds down to the centavo after reserving unpaid bills strictly before the next allowance, including overdue bills. With no future payment the dashboard displays a dash. Weekly set-asides round up across the remaining started weeks. They are guidance and do not move money.
- Paying a school bill links one expense inside a transaction. The previous month's surplus offer is capped by cash still available after bills. Accepting the offer creates a single goal deposit and a unique month review. Dismissing records just the review.
- Receipts are copied into private app storage. Uninstalling removes local records. Exported transactions do not include the images.

## Daily use

- Home has editable one-tap shortcuts for fare, lunch and printing. Activity lists the schedules, repayment cash flows and transactions. Tap an expense to see the attached photo.
- Plan groups school bills, category limits and loans. Open Goals to make a deposit or withdrawal. A streak counts consecutive calendar days with net positive savings, with today left open until midnight. The badges reward one, three and seven days and a currently funded goal.
- More shows a Monday–Sunday expense chart, a comparison with the entire preceding week, and six calendar months including the current month. Export CSV writes signed PHP transactions through Android's document picker. A leading apostrophe protects formula-like text in spreadsheet programs.
- More also has an optional 8 PM reminder. Android may delay periodic WorkManager jobs. Toggle it off and on to reset the time after a time-zone change. Add the widget from More when supported or from the launcher widget picker.
- Enabling a six-digit PIN also hides the widget amount and blocks app screenshots. Strong Android biometrics are optional after setting a PIN. Backgrounding the activity triggers the lock. The PIN verifier uses an Android Keystore HMAC key. There is no account or PIN recovery. The lock protects the app UI. Room uses internal storage without an additional database encryption layer. Keep CSV files private.

## Project layout

- `Ledger.kt`, `Planning.kt` and `Insights.kt` contain the money rules and reporting.
- `Database.kt` includes the transactional Room DAO. Exported schema versions are under `app/schemas`. The version 1 to 2 migration adds the planning tables.
- `TrackerModel.kt` provides observable snapshots and coordinates writes. The Compose screens use the same snapshots as exports and widget updates.
- `Services.kt` implements the home screen widget and scheduled notification. `AppLock.kt` handles PIN and biometric access.
- Local JUnit tests are in `app/src/test`. Room, Compose, RemoteViews, worker and offline file tests are in `app/src/androidTest`. The connected test task collects screenshots under `app/build/outputs`.
