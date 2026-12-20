# GraphenizedLauncher

A 100% offline, ultra-lightweight native Android 17 productivity launcher (`org.graphenized.launcher`) written from scratch in Kotlin using pure Android framework Views and `Canvas` — zero Jetpack Compose, zero `AppCompat`, zero Material3, zero Jetpack Navigation, zero Fragments, zero `ViewPager2`, and zero `INTERNET` permission.

Built for [GraphenizedVoltage](https://github.com/Dgmtnz/GraphenizedVoltage) (Xiaomi Redmi K20 Pro / `raphael`) and portable to any Android 17 AOSP/LineageOS-based ROM via Soong (`Android.bp`).

## Features

- **Minimalist Home Screen**:
  - Crisp `TextClock`, date & battery line, `0–8` configurable favorite app slots (alignment, text size, AMOLED Pure Black / Translucent Dark / Light themes).
  - **Hide status bar on Home** toggle (`Oculta en inicio` / `Hidden on home` by default; reappears smoothly in Productivity, App Drawer, and Settings with zero layout jump via `getInsetsIgnoringVisibility`).
  - **Native fluid gestures**: double-tap empty area for instant sleep (`PowerManager.goToSleep()` — preserves optical UDFPS unlock), swipe up for pre-attached App Drawer, 1-finger swipe down for notifications (`StatusBarManager.expandNotificationsPanel()`), 2-finger swipe down for Quick Settings (`expandSettingsPanel()`), swipe right for Productivity Hub, configurable swipe-left action (Camera, App, Red Moon, `-20%` CPU Underclock, Quick Settings, or Off).
- **Productivity Hub (Swipe Right from Home)**:
  - **Local Calendar Agenda**: reads `CalendarContract.Instances` offline (today + 3 days, opt-in `READ_CALENDAR` runtime permission, localized EN/ES labels, `+` creates events in the system calendar).
  - **Offline Quick Notes**: built-in SQLite notes store (`notes.db`, encrypted inside `/data`, included in Seedvault backups) with 1-tap inline quick capture, pinning, editing, and deletion.
  - **Native Android Widgets (`AppWidgetHost`)**: bind, configure, resize (`Compact` / `Medium` / `Tall`), and remove any installed Android widget, with `startListening()`/`stopListening()` tied cleanly to Activity lifecycle.
- **Instant App Drawer (Swipe Up from Home)**:
  - Pre-attached zero-inflation view hierarchy (`GONE` when closed) backed by an in-memory reactive `AppRepository` (`LauncherApps.Callback`, Work Profile & Private Space aware, zero UI-thread binder IPCs on resume).
  - Zero-delay keyboard (`WindowInsets.Type.ime()`) + ranked search (`PREFIX > INITIALS > WORD_START > SUBSTRING`, diacritic-insensitive) + optional single-match auto-launch.
  - Pure `Canvas` A–Z fast-scroll scrubber (`FastScrollIndexView`), custom app renaming, and hidden apps management.
- **Native Quickstep Compatibility**: sets `android:priority="1"` on `CATEGORY_HOME` so Android 17 auto-assigns `ROLE_HOME` while `Launcher3QuickStep` stays dormant exclusively for native Quickstep Recents and gesture navigation.

## Real-Hardware Benchmarks (`raphael`, Snapdragon 855, 60 Hz AMOLED, `hardened_malloc`)

Measured via `adb shell dumpsys gfxinfo` on `VARIANT=user` (`release-keys`, SELinux Enforcing):
- **Installed APK size**: `658 KiB` (`classes.dex`: `562 KiB`, single DEX, `odex`: `17 KiB`)
- **Frame times**: `p50 = 9 ms`, `p90 = 16 ms`, `p95 = 17 ms`, `p99 = 36 ms`
- **Janky frames (legacy)**: `3.49%` (`6.98%` strict)

## Permissions & Security

- **No `INTERNET` permission** — completely offline.
- Privileged allowlist (`privapp-permissions-graphenized-launcher.xml`, installed to `/system_ext/etc/permissions/`):
  - `android.permission.DEVICE_POWER` — native `PowerManager.goToSleep()` without AccessibilityService or DeviceAdmin.
  - `android.permission.BIND_APPWIDGET` — seamless native `AppWidgetHost` binding.
  - `android.permission.WRITE_SECURE_SETTINGS` — optional Red Moon / CPU Underclock swipe actions (never written unless explicitly invoked).

## Building in AOSP (Soong)

1. Place this repository at `packages/apps/GraphenizedLauncher` in your Android 17 AOSP source tree.
2. Add `GraphenizedLauncher` to `PRODUCT_PACKAGES` in your device makefile (`privapp-permissions-graphenized-launcher.xml` is automatically pulled via `required:` in `Android.bp`):
   ```makefile
   PRODUCT_PACKAGES += \
       GraphenizedLauncher
   ```
3. Build:
   ```bash
   m GraphenizedLauncher
   ```

> Note: Full privileged functionality (`goToSleep`, `BIND_APPWIDGET`, `expandNotificationsPanel`) requires compiling with `platform_apis: true` and signing with the ROM's `platform` certificate as `/system_ext/priv-app/GraphenizedLauncher`.

## Running Host Unit Tests

Pure Kotlin logic (`AppSearchIndex`, `AgendaFormatter`) runs directly on the host JVM without an Android SDK:
```bash
kotlinc \
  src/org/graphenized/launcher/data/AppSearchIndex.kt \
  src/org/graphenized/launcher/data/AgendaFormatter.kt \
  test/AppSearchIndexTest.kt \
  -include-runtime -d /tmp/launcher-tests.jar
java -jar /tmp/launcher-tests.jar
```

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
