# GraphenizedLauncher

A 100% offline, ultra-lightweight native Android productivity launcher (`org.graphenized.launcher`) written from scratch in Kotlin using pure Android framework Views and `Canvas` — zero Jetpack Compose, zero `AppCompat`, zero Material3, zero Jetpack Navigation, zero Fragments, zero `ViewPager2`, and zero `INTERNET` permission.

Built for [GraphenizedVoltage](https://github.com/Dgmtnz/GraphenizedVoltage) (Xiaomi Redmi K20 Pro / `raphael`), portable to any Android 17 AOSP/LineageOS ROM via Soong (`Android.bp`), and available as a standalone Android 13+ (API 33–36) build via Gradle (`build.gradle.kts`).

## Features

- **Minimalist Home Screen**:
  - Crisp `TextClock`, date & battery line, `0–8` configurable favorite app slots, **horizontal alignment** (`Left` / `Center` / `Right`), **vertical alignment** (`Top` / `Center` / `Bottom`), text size, and AMOLED Pure Black / Translucent Dark / Light themes.
  - **Hide status bar on Home** toggle (`Oculta en inicio` / `Hidden on home` by default; reappears smoothly in Productivity, App Drawer, and Settings with zero layout jump via `getInsetsIgnoringVisibility`).
  - **Native fluid gestures**: double-tap empty area to lock the screen, swipe up for pre-attached App Drawer, 1-finger swipe down for notifications, 2-finger swipe down for Quick Settings, swipe right for Productivity Hub, configurable swipe-left action (Camera, App, Quick Settings, Off — plus Red Moon & `-20%` CPU Underclock on ROM builds).
- **Productivity Hub (Swipe Right from Home)**:
  - **Local Calendar Agenda**: reads `CalendarContract.Instances` offline (today + 3 days, opt-in `READ_CALENDAR` runtime permission, localized EN/ES labels, `+` creates events in the system calendar).
  - **Offline Quick Notes**: built-in SQLite notes store (`notes.db`, encrypted inside `/data`, included in Seedvault backups) with 1-tap inline quick capture, pinning, editing, and deletion.
  - **Native Android Widgets (`AppWidgetHost`)**: bind, configure, resize (`Compact` / `Medium` / `Tall`), and remove any installed Android widget, with `startListening()`/`stopListening()` tied cleanly to Activity lifecycle.
- **Instant App Drawer (Swipe Up from Home)**:
  - Pre-attached zero-inflation view hierarchy (`GONE` when closed) backed by an in-memory reactive `AppRepository` (`LauncherApps.Callback`, Work Profile & Private Space aware, zero UI-thread binder IPCs on resume).
  - Zero-delay keyboard (`WindowInsets.Type.ime()`) + ranked search (`PREFIX > INITIALS > WORD_START > SUBSTRING`, diacritic-insensitive) + optional single-match auto-launch.
  - Pure `Canvas` A–Z fast-scroll scrubber (`FastScrollIndexView`), custom app renaming, and hidden apps management.
- **Dual-Flavor Architecture (`src-aosp/` & `src-play/`)**:
  - **AOSP ROM build (`Android.bp`)**: uses `platform_apis: true` (`PowerManager.goToSleep()`, `StatusBarManager.expandNotificationsPanel()`/`expandSettingsPanel()`, `BIND_APPWIDGET`, and `android:priority="1"` for automatic `ROLE_HOME` alongside Quickstep Recents).
  - **Standalone / Play Store build (`build.gradle.kts`)**: compiles against public Android SDK 36 (`minSdk 33`, `targetSdk 36`) with zero privileged permissions, standard `ACTION_APPWIDGET_BIND` widget consent flow, and an opt-in `AccessibilityService` (with prominent in-app disclosure and `canRetrieveWindowContent="false"`) for lock-screen and notification/Quick Settings gestures.

## Real-Hardware Benchmarks (`raphael`, Snapdragon 855, 60 Hz AMOLED, `hardened_malloc`)

Measured via `adb shell dumpsys gfxinfo` on `VARIANT=user` (`release-keys`, SELinux Enforcing):
- **Installed APK size**: `~393 KiB` standalone R8 release APK (`~658 KiB` AOSP build, single DEX)
- **Frame times**: `p50 = 9 ms`, `p90 = 16 ms`, `p95 = 17 ms`, `p99 = 36 ms`
- **Janky frames (legacy)**: `3.49%` (`6.98%` strict)

## Permissions & Privacy

- **No `INTERNET` permission** — completely offline. See [PRIVACY_POLICY.md](PRIVACY_POLICY.md).
- **Standalone / Google Play build (`play/AndroidManifest.xml`)**:
  - `QUERY_ALL_PACKAGES` & `ACCESS_HIDDEN_PROFILES` — core launcher app listing, search, and profile support.
  - `REQUEST_DELETE_PACKAGES` — system uninstall prompt from long-press menu.
  - `READ_CALENDAR` (optional runtime) — offline 3-day Agenda in Productivity Hub.
  - `SET_WALLPAPER` — system wallpaper picker from Settings.
  - Optional `AccessibilityService` (`canRetrieveWindowContent="false"`, zero event subscriptions) — strictly opt-in for lock screen, notification shade, and Quick Settings gestures.
- **AOSP ROM privileged allowlist (`privapp-permissions-graphenized-launcher.xml`, installed to `/system_ext/etc/permissions/`)**:
  - `DEVICE_POWER`, `BIND_APPWIDGET`, and `WRITE_SECURE_SETTINGS` (optional Red Moon / CPU Underclock swipe actions).

## Building

### Standalone / Play Store (Gradle)

```bash
./gradlew assembleRelease bundleRelease
```

Signing credentials are loaded from `~/.config/graphenized-launcher/signing.properties` (outside git) when present; unsigned release artifacts are produced otherwise.

### AOSP (Soong)

1. Place the AOSP sources (`Android.bp`, `AndroidManifest.xml`, `privapp-permissions-graphenized-launcher.xml`, `proguard.flags`, `res/`, `src/`, `src-aosp/`) at `packages/apps/GraphenizedLauncher` in your Android 17 AOSP source tree.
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
