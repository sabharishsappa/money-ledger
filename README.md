# Money Ledger

Personal finance app for Android: multi-account ledger, expense tracking, reports and Excel export.
Built with Kotlin, Jetpack Compose and Room (data is stored locally on the device).

## Download the app

Every push to `main` is built by GitHub Actions. Grab the newest APK from the
**Releases → latest** page of this repository and install it on your Android phone
(you may need to allow "Install unknown apps" for your browser).

## Build it yourself

Requirements: JDK 21 and the Android SDK (Android Studio installs both).

```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Or open the folder in Android Studio and press Run.

## Release builds

Release signing reads `KEYSTORE_PATH`, `STORE_PASSWORD` and `KEY_PASSWORD` from the environment
(key alias `upload`). Without them only debug builds are possible.

## Wi-Fi web access (open the ledger on a computer)

**Settings → Wi-Fi Manager → Start web access** runs a small web server inside the app. On a
computer connected to the same Wi-Fi, open the address it shows (for example
`http://192.168.1.23:8080`) and enter the 6-digit PIN from the phone. From the browser you can:

- browse, filter, add, edit, copy and delete entries (pick a ledger and accounts by typing),
- edit the account tree (main groups, sub-groups, ledgers) and open a ledger's statement,
- edit income and expense sub-groups and ledgers, and set monthly budgets,
- open the same reports as the phone: Stats, Monthly insights, Net worth, Income and Expense
  analytics, and Transactions details,
- rename taggings and download entries as a CSV file.

Changes appear on the phone straight away because both sides use the same database. Keep the Wi-Fi Manager screen open while you work; it keeps the phone awake.

How it is built:

- `lan-server/` is a reusable Kotlin/JVM module (Ktor CIO): PIN sign-in with lockout after wrong
  tries, session cookies, security headers, static file serving and Wi-Fi address lookup. It has no
  MoneyLedger code, so other apps can use it by handing it a PIN, their web files and their routes.
- `app/.../domain/LedgerService.kt` holds the ledger rules shared by the phone screens and the
  web API, so an entry saved from a browser passes the same checks.
- `app/.../web/LedgerWebApi.kt` is the JSON API; `app/src/main/assets/web/` is the web page.

The connection is plain HTTP on your local network, so use it on a network you trust.
