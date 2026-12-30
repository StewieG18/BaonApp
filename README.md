# BaonApp

**Baon** is an offline Android app for college students who manage their allowance in Philippine pesos (₱). Track spending, plan for school fees and see how much you can spend today before your next allowance arrives.

<p align="center">
  <img src="docs/screenshots/home.png" width="30%" alt="Home showing a ₱739.50 balance and ₱105.64 safe to spend today">
  <img src="docs/screenshots/goals.png" width="30%" alt="Goals showing a savings streak and ₱180 saved toward a laptop">
  <img src="docs/screenshots/weekly.png" width="30%" alt="Weekly chart comparing ₱30 spent this week with ₱80 last week">
</p>

*Screenshots from Android emulator tests with sample transactions.*

## Get started

1. On **Home**, tap **Allowance** and choose a first payment date. Select one-time, daily, weekly or monthly.
2. Open **Plan → School** to enter upcoming fees and deadlines. Baon estimates how much to set aside each week.
3. Return to **Home** to see your daily spending amount. Tap **Expense** for a manual entry. For Fare, Lunch or Printing, review the shortcut’s amount and category, then tap **Add expense** or **Cancel**. Change a shortcut using **Edit presets**.
4. In **Goals**, set a savings target and deadline. Record deposits and withdrawals to update the progress bar and savings streak.

## Features

| Screen | What you can do |
| --- | --- |
| Home | Check your balance, total spent, net savings, top category and daily spending amount. Move eligible month-end leftovers into a goal. |
| Activity | Edit or delete allowance schedules, review transactions and reopen expense notes and receipt photos. |
| Goals | Track progress, deposits, withdrawals, savings streaks and badges. |
| Plan | Track school bills, set monthly category limits with 80% and 100% warnings, and record money lent, borrowed or partially repaid. |
| More | Compare this week with last week, view six months of spending, export CSV, set a nightly reminder and enable the app lock. |

The home screen widget shows your balance and opens **Add expense**. Add it from **More** on supported launchers or use Android’s widget picker.

## Correct a mistaken expense

Tap **Undo** in the message that appears after saving an expense. If the message has disappeared, open **Activity**, select the expense, then tap **Undo expense → Remove**. Only that entry is removed, even if you logged the same amount twice.

Undoing a school payment marks the bill unpaid again and restores its reservation when applicable. Removing an expense with a receipt deletes Baon’s private copy and leaves the original photo alone.

## How the numbers work

Baon stores money as whole centavos in Kotlin `Long` values. Each entry must be between ₱0.01 and ₱999,999,999.99. The balance can fall below zero. Withdrawals and repayments cannot exceed the amount saved or outstanding.

```text
Balance = allowance − expenses − savings deposits + savings withdrawals
          − money lent + repayments received
          + money borrowed − repayments made
```

**Safe to spend today** reserves unpaid school bills due before the next allowance, including overdue bills. Baon divides the remaining cash by the number of days left and rounds down to the centavo. With ₱900 available, ₱200 due and seven days left, you can spend **₱100 today**. Paying the bill records one expense and releases the ₱200 reserve, keeping the daily amount unchanged.

- If no payment is scheduled, Home shows a dash. If reserves exceed available cash, the daily amount is ₱0.00.
- Allowance schedules generate payments from their original start date. Monthly dates adjust for shorter months. Editing or deleting a schedule changes its full history.
- Budgets use calendar months. A month-end transfer is limited to the previous month’s surplus and available cash after reservations. Each month can be reviewed once.
- Spending charts exclude savings and debt transfers. A savings streak counts consecutive days with positive net deposits.

## Build and run

The app uses **Kotlin, Jetpack Compose, Material 3, MVVM, Room and WorkManager**. It supports Android 8.0 (API 26) and newer.

Install JDK 17 and Android SDK Platform 37. Clone the project and open the repository root in Android Studio.

```sh
git clone https://github.com/StewieG18/BaonApp.git
cd BaonApp
```

Let Gradle sync, select the `app` configuration and run it on an emulator or connected Android device. The first build downloads dependencies. The installed app works offline.

For command-line builds, set `ANDROID_HOME` or configure `sdk.dir` in your local `local.properties` file.

| Task | Windows PowerShell | macOS or Linux |
| --- | --- | --- |
| Build a debug APK | `.\gradlew.bat assembleDebug` | `./gradlew assembleDebug` |
| Install on a connected device | `.\gradlew.bat installDebug` | `./gradlew installDebug` |

The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Tests

> [!WARNING]
> Use a dedicated test emulator. The instrumented tests clear Baon’s ledger and the connected test task can uninstall the app.

```sh
./gradlew lint testDebugUnitTest connectedDebugAndroidTest
```

In PowerShell, replace `./gradlew` with `.\gradlew.bat`.

The Android 17 emulator run for the confirmation and Undo update passed 16 unit tests and 17 connected tests with no skips. Lint reported 0 errors and 16 warnings.

- [Unit tests](app/src/test/java/ph/baon/tracker) cover centavo arithmetic, overspending, date boundaries, budgets, debt, savings and CSV formatting.
- [Connected tests](app/src/androidTest/java/ph/baon/tracker) exercise Room transactions, Compose flows, the widget, reminders and offline export.

## Privacy and data

- Baon requires no account. Room stores the ledger on the device, and attached receipts are copied into private app storage.
- A six-digit PIN locks the app when it goes into the background, hides the widget amount and blocks screenshots. Strong Android biometrics are optional. The PIN verifier uses Android Keystore. The lock protects the interface, and Room has no additional database encryption layer.
- There is no PIN recovery. Uninstalling removes local records. **More → Export CSV** saves signed PHP transaction amounts and notes to a file you choose. Receipt images are excluded. Keep the exported file private.
- Nightly reminders are optional and scheduled for around 8 PM local time. Android may delay them. After a time-zone change, toggle reminders off and on to reset the schedule.

## Source guide

The [app source](app/src/main/java/ph/baon/tracker) contains the Compose screens and `TrackerModel` ViewModel. The money rules live in `Ledger.kt`, `Planning.kt` and `Insights.kt`. Room transactions live in `Database.kt`, with [versioned schemas](app/schemas). `Services.kt` handles the widget and reminders, and `AppLock.kt` handles authentication.
