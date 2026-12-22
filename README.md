# Storage Sensei

Storage Sensei (`com.storagesensei`) is a lightweight, Material You Android storage analyzer built with Kotlin and Jetpack Compose. It inspects internal and external storage completely on device with no cloud uploads or tracking.

## Features

- **Primary storage breakdown**: Apps, User files, and System data (via Shizuku `dumpsys diskstats`, Usage Access `StorageStatsManager`, or local APK/`StatFs` estimate).
- **Interactive storage map**: Squarified treemap colored by file type or size heat, with drill-down breadcrumbs.
- **Files, Folders & Types**: Fast size-sorted file list with Coil image/video thumbnails, directory hierarchy sorted by folder size, and category donut chart.
- **CorpseFinder** *(requires Shizuku)*: Detects leftover `Android/data`, `Android/obb`, and `Android/media` folders from uninstalled apps after verifying the full installed-package list via `pm list packages`. Disabled without Shizuku to avoid false positives on Android 11+.
- **SystemCleaner**: Finds temporary files, logs, `.thumbnails`, `LOST.DIR`, verified-empty folders (unreadable folders are excluded), and leftover installers/backups. Potentially wanted `.apk` and `.bak`/`.old`/`.chk` files are **unchecked by default** and require explicit review plus confirmation before deletion.
- **AppCleaner**: Lists app cache sizes via Shizuku or Usage Access. One-tap **Trim All** uses `pm trim-caches` via Shizuku; per-app clearing targets external cache only and clearly reports when internal cache remains.
- **Deduplicator**: Fast 3-pass exact duplicate finder (size -> 64 KB partial SHA-256 -> full SHA-256) with live progress, cancellation, and manual "Keep" selection per group.
- **AppControl**: Browse, sort, launch, force-stop, clear external cache, or uninstall installed apps (with confirmation before Shizuku uninstall).

## Permissions Explained

| Permission | Why it is requested |
| --- | --- |
| `MANAGE_EXTERNAL_STORAGE` *(Android 11+, optional)* | Enables full-disk scanning across `/storage/emulated/0` without picking individual SAF folders. |
| `READ_EXTERNAL_STORAGE` *(maxSdk 32)* / `WRITE_EXTERNAL_STORAGE` *(maxSdk 29)* | Legacy full-storage scanning and deletion on older Android versions. |
| `PACKAGE_USAGE_STATS` *(optional)* | Reads accurate per-app code, data, and cache sizes through `StorageStatsManager` when Shizuku is not running. |
| `<queries>` (`moe.shizuku.privileged.api` & `MAIN`/`LAUNCHER`) | Detects Shizuku and loads user-launchable app icons/labels. `QUERY_ALL_PACKAGES` is **intentionally omitted** for Play policy compliance; CorpseFinder instead requires Shizuku to read the full package list safely. |

## Shizuku Setup

1. Install **Shizuku** (`moe.shizuku.privileged.api`) and start it via Wireless Debugging (Android 11+), ADB, or root.
2. Open **Storage Sensei** and tap **Connect Shizuku** on the Home dashboard.
3. Grant Shizuku permission when prompted. Storage Sensei binds a versioned `UserService` (`ShizukuShellService`) that uses native Java `File` traversal with chunked AIDL pagination (no toybox `find -printf` issues and safely under the 1 MB Binder transaction limit).

## Building & Testing

```bash
# Run unit tests
./gradlew :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug
```

> **Fresh clones outside AI Studio**: The debug signing config references `debug.keystore` at the repo root (gitignored). Generate one locally before running `assembleDebug`:
> ```bash
> keytool -genkeypair -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
> ```

## License

Released under the [MIT License](LICENSE).
