**2.0.2**
- New Android + Taskbar mascot app icon, monochrome/themed Pixel Launcher support, and updated splash screen animation
- Added animated Material 3 Home poster with theme-adaptive colors, expressive geometric shapes, and scroll-scrubbed choreography
- Added Xposed and Superuser warning banners with quick manager shortcuts, toggle gating, and disabled restart action without root
- Added full Poppins font family, Space Mono Bold for all buttons/hyperlinks, uniform bottom bar labels, and GitHub link in About

**2.0.1**
- Fixed Bubble backdrop blur and tint disappearing after dismissing bubbles with the close button and reopening
- Fixed Taskbar All-Apps button overlapping pinned apps and aligned its spacing when positioned on the right

**2.0.0**
- Replaced All-Apps icon position switches in Taskbar and Bubble Launcher with Material 3 BottomSheet radio selectors
- Added system-style card Predictive Back gesture animation when navigating back from category settings pages
- Reworked Taskbar All-Apps & divider mirroring via `updateItemsTraced` and centered the button between the divider and right edge

**1.4.3**
- Added left/right All-Apps button position options for Taskbar and Bubbles
- Fixed Home screen icon alignment and Mobile Recents Screenshot/Select vertical alignment

**1.4.2**
- Redesigned Material 3 UI organized into 4 base categories (Taskbar, Recents, Bubbles, Bubble Launcher) with dedicated sub-pages and shared Undo/Redo
- New top-right actions menu to restart Pixel Launcher & System UI or reset all settings to defaults with confirmation bottom sheets
- Bubble backdrop blur, opacity slider, and modern HSV/RGB/HEX color picker with Material You theme colors and saved swatches
- Bubble Launcher blur control, custom background/text colors, and Google Sans typography
- Master "Enable Module" switch enforced across all Pixel Launcher and System UI hooks
- Improved "What's new" sheet opening at 70% height with a loading spinner and scroll-to-expand behavior
- Bubble-only dismiss customization (leaving PiP untouched), drop shadows, directional animations, edge padding, and uniform accent-tinted backdrop

**1.4.1**
- Added an icon to the check for updates button
- Minor UI improvements

**1.4.0**
- The app now checks GitHub for new versions and can update itself
- New "What's new on GitHub" section with the release notes and a live commit timeline
- GitHub profile and author avatars that stay up to date
- More bug fixes and improvements

**1.3.0**
- Search field and "Recent bubbles" / "Other apps" sections in the all apps window
- Frosted blur look for the all apps window
- Apps open as bubbles at their final size and position
- More bug fixes and improvements

**1.2.0**
- Fixed the bubble dismiss position on the latest System UI
- Added all installed apps with search in the recent bubbles window
- New setting to toggle the all-apps overflow

**1.1.0**
- Customizable floating bubble layouts and dismiss positions
- Fixed bubble initial position and added bubble bottom layout
- Added independent Mobile Recents Header scaling controls
- Updated default settings, translations, and instructions

**1.0.1**
- UI redesign with navbar and taskbar scaling options
- Refactored icon scaling logic and UI fixes
- Added missing translations and updated documentation

**1.0.0**
- Initial stable release
