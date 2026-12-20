# Privacy Policy — GraphenizedLauncher

**Effective date:** December 20, 2026  
**Package ID:** `org.graphenized.launcher`

GraphenizedLauncher is a 100% offline Android home screen launcher. It does not collect, transmit, sell, or share any user data.

## 1. Zero Network Access

GraphenizedLauncher does **not** request the `INTERNET` permission or `ACCESS_NETWORK_STATE` permission. The application is technically incapable of sending or receiving data over the network. There is no telemetry, no analytics, no crash reporting, no advertising SDK, and no cloud backend.

## 2. On-Device Data Storage

All user preferences and content stay exclusively on your device inside the app's private storage directory:

- **Launcher preferences** (`SharedPreferences`): favorite app slots, alignment, text size, theme, hidden apps, custom app names, gesture preferences, and widget layout heights.
- **Quick Notes** (local SQLite database `notes.db`): notes you create in the Productivity Hub are stored strictly locally on your device. If Android backup (such as Seedvault or system backup) is enabled on your device, Android may include app data according to your device's backup settings.

## 3. Permissions Used and Purpose

- **`QUERY_ALL_PACKAGES`** (and **`ACCESS_HIDDEN_PROFILES`** on Android 15+): Required for core home screen launcher functionality — listing, searching, renaming, hiding, pinning, and launching installed applications across personal, work, and unlocked private profiles. App lists are held only in memory and never leave the device.
- **`REQUEST_DELETE_PACKAGES`**: Allows invoking Android's system uninstall confirmation dialog when you choose "Uninstall" from an app's long-press menu.
- **`READ_CALENDAR`** (optional, runtime permission): Used only if you explicitly grant calendar access in the Productivity Hub to display your upcoming events for the next 3 days from the local Android Calendar provider (`CalendarContract`). Calendar data is read-only, processed locally for display, and never stored by the launcher or transmitted anywhere.
- **`SET_WALLPAPER`**: Used to launch the system wallpaper picker from Settings.

## 4. Optional Accessibility Service Disclosure

On standard Android installations (Google Play release), GraphenizedLauncher provides an optional `AccessibilityService` (**Graphenized Launcher Gestures**). This service is disabled by default and requires explicit user consent via a prominent in-app disclosure before opening Android's Accessibility Settings.

- **Sole purpose:** Performing global system actions requested directly by your gestures — locking the screen on double-tap (`GLOBAL_ACTION_LOCK_SCREEN`) and expanding the notification shade or Quick Settings panel on swipe-down (`GLOBAL_ACTION_NOTIFICATIONS`, `GLOBAL_ACTION_QUICK_SETTINGS`).
- **Strict privacy guarantees:** The service is configured with `canRetrieveWindowContent="false"` and subscribes to no accessibility event types. It does not inspect, log, store, or read screen content, text input, notifications, keystrokes, or any personal information.

## 5. Data Sharing & Third Parties

GraphenizedLauncher does not share any data with third parties and contains no third-party tracking libraries.

## 6. Deleting Your Data

Because all data is stored locally on your device, clearing the app's storage in Android Settings or uninstalling GraphenizedLauncher permanently deletes all preferences and local quick notes.

## 7. Contact

For privacy questions or security reports, open an issue in the project repository:  
https://github.com/Dgmtnz/GraphenizedLauncher
