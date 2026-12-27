# Open Launcher

A minimalist, one-handed Android Home launcher inspired by Niagara Launcher, Nothing's monochrome clarity, and Material Design 3 — built in Kotlin with an **AMOLED Black + Mint** default palette.

## Screenshots

| Home | Letter Selection | Choose Favorites | Settings | Appearance |
| :---: | :---: | :---: | :---: | :---: |
| ![Home](docs/screenshots/01-home.png) | ![Letter selection](docs/screenshots/02-letter-mode.png) | ![Choose favorites](docs/screenshots/03-choose-favorites.png) | ![Settings bottom sheet](docs/screenshots/04-settings-sheet.png) | ![Appearance](docs/screenshots/05-appearance.png) |

## Features

- **Favorites-first Home screen**: Displays only your clock, date, battery, live weather, optional widgets, and pinned favorite apps — keeping your home screen uncluttered.
- **Interactive clock & weather header**:
  - Tap the **clock** to open your system **Timer** app.
  - Tap the **weather** row (live temperature + outlined weather icon cached via Open-Meteo) to open your device's default **Weather** app.
- **Right-edge alphabet wave rail (`☆ # A–Z ○`)**:
  - Drag along the right edge to bend nearby letters smoothly in a raised-cosine wave with a floating accent badge and haptic ticks.
  - Displays only the selected letter's apps (Latin, accented, numeric `#`, and Cyrillic initial mapping) with a quick round **Search** button in the bottom-right corner.
  - Scrub to `☆` to return to Favorites, or `○` to open the launcher menu (**Search**, **Settings**, **Choose favorites**).
- **Instant app search**: Swipe up from the bottom of Favorites, tap the round Search button during letter selection, or open **Search** from `○` to filter all installed apps (prefix matches prioritized).
- **App long-press bottom sheet**: Press and hold any app to pin/unpin it, jump to **Choose favorites**, open **App info**, or **Uninstall** user apps.
- **Choose favorites with drag-and-drop**: Searchable checklist with checkboxes for every installed app, whole-row drag-and-drop reordering for pinned favorites at the top, and a floating **Cancel / Apply** bar.
- **Appearance customization (`Settings → Appearance`)**:
  - Live mini-phone preview.
  - Surface mode: **Light**, **Dark**, or **Black** (`#000000` AMOLED default).
  - Custom **Background image** selector (copied locally with automatic contrast scrim) or clear back to solid canvas + subtle topographic contour lines.
  - **7 accent color swatches** (Mint `#80E8C0` default).
  - **Monochrome icons** toggle (uses native Android 13+ `AdaptiveIconDrawable.monochrome` glyphs with neutral grayscale fallback).
  - **Show alphabet** toggle and **Text size** slider (`14sp` – `22sp`).
- **Two borderless widget slots (`Settings → Under-clock widget` & `Bottom floating widget`)**:
  - Host any installed Android App Widget via `AppWidgetHost` / `AppWidgetManager`, or use the built-in **Search bar** pill or **None**.
  - Full-width bottom floating widget with automatic alphabet rail clearance.
  - Live **Height**, **Top spacing**, **Full width**, and **Widget settings** (reconfigure) controls.
- **Default Home launcher integration**: Uses `RoleManager` (`ROLE_HOME`) with fallback to Android's Default Home App settings.

## Color System (Default — AMOLED Black)

| Token | HEX |
| --- | --- |
| Background | `#000000` |
| Surface | `#141414` |
| Elevated surface | `#242424` |
| Border | `#333333` |
| Primary text | `#F5F5F5` |
| Secondary text | `#A3A3A3` |
| Disabled | `#666666` |
| Mint accent | `#80E8C0` |
| Error | `#FF8585` |

## Requirements

- **Min SDK**: Android 12L (API 32)
- **Target / Compile SDK**: API 36 (36.1)
- **JDK**: Java 11+ (Gradle 9.4.1 / AGP 9.2.1 with built-in Kotlin)

## Build & Install

```bash
# Build debug APK
./gradlew assembleDebug

# Run unit tests
./gradlew testDebugUnitTest

# Install on a connected device or running emulator
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Project Structure

```text
app/src/main/java/com/example/openlauncher/
├── LauncherActivity.kt           # Main Home activity, mode state machine, sheets, and AppWidgetHost
├── LauncherListAdapter.kt        # Favorites, clock/weather header, under-clock widget, search, and menu adapter
├── WaveAlphabetView.kt           # Custom right-edge wave alphabet scrubber with floating letter bubble
├── ContourBackgroundView.kt      # Lightweight canvas contour wave background
├── AppRepository.kt              # Installed app loading (LauncherApps + PackageManager), SectionIndexer, AppSearchFilter
├── FavoritesStore.kt             # Ordered favorites persistence (SharedPreferences)
├── FavoritesPickerController.kt  # Choose favorites search, checkboxes, and ItemTouchHelper DnD controller
├── FavoritesPickerAdapter.kt     # Choose favorites RecyclerView adapter
├── AppearancePrefs.kt            # Light/Dark/Black tokens, accent palette, and SharedPreferences store
├── AppearanceController.kt       # Live Appearance screen and mini phone preview
├── BackgroundImageStore.kt       # Gallery photo import, downscaling, and local persistence
├── LauncherTheme.kt              # IconStyler (original vs Android 13+ native monochrome icons)
├── BottomWidgetStore.kt          # Persistence for Under-clock and Bottom floating widget slots
├── WidgetPickerController.kt     # Searchable widget picker and live widget customizer
├── WidgetPickerAdapter.kt        # Built-in and installed Android widget list adapter
├── WeatherRepository.kt          # Open-Meteo weather fetcher with 30-minute local cache
└── LauncherRoleHelper.kt         # ROLE_HOME detection and default home settings helpers
```

## Testing

Unit tests live in `app/src/test/java/com/example/openlauncher/`:
- `SectionIndexerTest.kt` — covers Latin/accent/Cyrillic section indexing, prefix-first app search filtering, AMOLED Black appearance defaults, and weather summary formatting.
