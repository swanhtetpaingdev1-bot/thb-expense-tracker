# THB Expenses

A lightweight, offline-first native Android expense tracker built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Room**, and **Jetpack Glance**.

## Features

- **Home-Screen Widget (Jetpack Glance)**: Shows **Today's Spend** and **This Month's Spend** in Thai Baht (`฿`) with 4 quick-add buttons (`Food`, `Transport`, `Shopping`, `+ Other`). Automatically refreshes immediately whenever an expense is added, edited, or deleted.
- **2-Second Quick-Add Overlay**: Tapping any widget button opens an isolated, transparent Activity (`taskAffinity=""`, `singleInstance`, `excludeFromRecents="true"`) displaying a Material 3 bottom sheet over your home screen without opening the full app. Pre-selects the tapped category, auto-focuses the `฿` amount field with the numeric keypad open, saves to Room, refreshes the widget, and closes immediately.
- **Dashboard**: Monthly spend total, today's spend badge, stacked horizontal category breakdown bar with legend, chronological expense list, **swipe-to-delete** (with Undo), **tap-to-edit**, and system light/dark theme support.
- **CSV Export**: In **Settings**, export all expenses as UTF-8 CSV (Excel & Google Sheets friendly, including Thai text) using either Android's system file picker (**Save CSV to Device**) or share sheet (**Share CSV**).

## Automated APK Builds

Every push to `main` (and manual `workflow_dispatch`) triggers [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) on `ubuntu-latest` with JDK 17:
1. Runs `./gradlew testDebugUnitTest assembleDebug`
2. Uploads `app/build/outputs/apk/debug/app-debug.apk` as the `app-debug-apk` GitHub Actions artifact
3. Attaches `app-debug.apk` to the rolling `latest-debug` GitHub Pre-release for direct mobile download

## Local Build

```bash
chmod +x ./gradlew
./gradlew testDebugUnitTest assembleDebug
```
