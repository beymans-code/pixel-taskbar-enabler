# UI Design System & Behavior Requirements

This document captures the established UI structure, typography, icon rules, and environment warning behavior for **Pixel Taskbar Enabler** so future changes preserve consistency.

## Typography
- **Body / Default text (`AppTheme.PixelTaskbarEnabler`)**: `poppins` (`@font/poppins`), with full weight family in `app/src/main/res/font/poppins.xml`:
  - `300`: `poppins_light` / `poppins_light_italic`
  - `400` (normal): `poppins_medium` / `poppins_medium_italic` (Medium 500 mapped as normal body weight)
  - `500`: `poppins_medium` / `poppins_medium_italic`
  - `600`: `poppins_semibold` / `poppins_semibold_italic`
  - `700` (bold): `poppins_bold` / `poppins_bold_italic`
- **Headers / Section titles**: `bebas_neue_regular` (`@font/bebas_neue_regular`).
- **Buttons & Hyperlinks**: **Space Mono Bold** (`@font/spacemono_bold`) applied globally via `Widget.App.Button`, `Widget.App.Button.Outlined`, `Widget.App.Button.Text`, `TextAppearance.App.LabelLarge`, `MaterialAlertDialog.Button.Text`, `ThemeOverlay.App.BottomSheetDialog`, `UiHelpers.applySpaceMonoToLinks` (Instructions & What's New on GitHub), commit hash/PR links in `WhatsNewSheet`, and hyperlink `TextView`s (`action_warning_xposed`, `action_warning_root`).

## App Icon, Splash Screen & Header
- **Adaptive Launcher Icon (`mipmap-anydpi-v31/ic_launcher.xml`)**:
  - Uses transparent `ic_launcher_foreground.png` (`drawable-*dpi`, rendered from `Icon.svg` at 50% safe-zone scale) over `#FFFFFF` (`@color/launcher_bg`).
  - Uses `ic_launcher_monochrome.xml` with **transparent background** and `evenOdd` cutouts at `0.054` scale so Pixel Launcher Themed Icons / Minimal style work properly.
- **Themed Variant (`ic_launcher_themed.xml`)**: uses `ic_launcher_foreground_themed.xml` (transparent background, `0.054` scale) over `@color/material_dynamic_primary90`.
- **Splash Screen**: `ic_splash_logo.xml` + `ic_splash_animated.xml` derived from `Icon.svg` vector geometry and gradients.
- **Home Header (`fragment_home.xml` / `HomeFragment.java`)**:
  - `header_app_icon` renders all three variants (default, themed, monochrome) **without any background** (`52dp` container, `scaleX/Y="1.78"`, `8dp` end margin).
  - `card_home_poster` displays a theme-adaptive, animated 4-layer stack derived from `Artboard.svg` (`poster_bg_animated.xml` with 1→2→3→4 directional card entrance + 5 looping M3 expressive shapes, `poster_phone.png`, `poster_grid.png`, and `poster_fg_animated.xml`) above `whats_new_header`, with scroll-scrubbed reverse/forward animation in `HomeFragment`.

## Environment Warning Banners & Gating
- **Home Top Alerts (`fragment_home.xml` / `HomeFragment.java`)**:
  - `card_warning_xposed` appears first (on top), using `ic_xposed`, bold key terms, and an underlined `Space Mono Bold` link (`action_warning_xposed`) that opens the user's Xposed manager (Vector, LSPosed, EdXposed, Xposed) via `ManagerLauncher`.
  - `card_warning_root` appears below Xposed, using `ic_superuser` (`#`), bold key terms explaining reboot / manual System UI & Launcher restart, and an underlined `Space Mono Bold` link (`action_warning_root`) that opens the user's Root manager (KernelSU, KernelSU Next, Magisk, APatch, SuperSU).
  - Both banners use Material 3 error colors (`colorErrorContainer`, `colorOnErrorContainer`, `colorError`, `colorOnError`) for high contrast in both light and dark themes.
- **Gating**:
  - `card_enable_module` and `taskbar_switch` are disabled (`alpha = 0.5f`) whenever Root or Xposed is missing (`!isRootReady || !isXposedReady`).
  - Inside `CategorySettingsFragment`, `card_module_disabled_banner` remains visible when the module is disabled, while `btn_enable_module_quick` is hidden (`View.GONE`) if `!PixelTaskbarEnabler.get().isEnvironmentReady()`.
  - In `MainActivity.showHeaderActionsMenu`, `menu_item_restart_services` is disabled (`alpha = 0.45f`, non-clickable) when `!PixelTaskbarEnabler.get().isRootGranted()`.

## Bottom Navigation Bar (`activity_main.xml`)
- All 4 navigation items (`btnShowLogs`, `btnShowInstructions`, `btnShowAbout`, `btnChangeIcon`) use `paddingHorizontal="2dp"`, `@font/poppins`, and a uniform `9sp` text size (`maxLines="1"`) so all labels share the exact same font and size and **Instrucciones** never truncates.
