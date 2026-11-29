# Strata Launcher

A minimal, Niagara-style Android launcher with **widget pages on both sides** of the home screen.

```
 ┌──────────────┐   ┌──────────────┐   ┌──────────────┐
 │ LEFT WIDGETS │ ← │     HOME     │ → │ RIGHT WIDGETS│
 │  [weather]   │   │ 10:42        │   │  [music]     │
 │  [calendar]  │   │ Saturday…    │   │  [to-do]     │
 │  + Add       │   │ Phone      # │   │  + Add       │
 │              │   │ Messages   A │   │              │
 │              │   │ Chrome     B │   │              │
 └──────────────┘   └──────────────┘   └──────────────┘
```

## Features

**Home**
- Large clock and date (tap the clock → alarms, tap the date → calendar)
- Short list of favorite apps in big type, over your wallpaper
- **Alphabet scrubber** on the right edge: slide your finger and the letters bulge out in a wave.
  The list jumps to every app under that letter, with a haptic tick per letter
- Swipe **down** → notification shade · swipe **up** → search · **back** / **home** → favorites again
- Long-press an app → app shortcuts, add/remove favorite, move up/down, app info, hide, uninstall
- Long-press empty space (or the clock) → settings
- On first run, favorites are pre-filled with your phone, messages, browser, camera and gallery apps

**Widget pages (swipe left / right from home)**
- Add any widget from any installed app (built-in picker with previews)
- Widgets are full-width and stack vertically; the page scrolls
- Long-press a widget → taller / shorter, move up / down, move to the other page, widget settings, remove

**Search**
- Instant filtering as you type; press Go to open the top match
- "Search the web for …" fallback

**Settings**
- Show/hide app icons, unhide apps, change wallpaper, set as default launcher

Also: work-profile apps (badged icons), auto-refresh when apps are installed or removed.
Requires Android 8.0+.

## Get the APK without a computer (GitHub)

1. Create a new **empty** repository on github.com.
2. Upload the contents of this folder (keep the `.github` folder; it holds the build script).
3. Open the **Actions** tab. The *Build APK* job runs automatically (about 3–5 minutes).
4. Open the finished run and download **strata-launcher-apk** under *Artifacts*.
   Unzip it, install `app-debug.apk` and allow "install unknown apps" if asked.
5. Press Home and pick **Strata**, or long-press empty space → *Set Strata as default launcher*.

## Build with Android Studio

Open this folder in Android Studio (Koala or newer). If it asks about a Gradle wrapper, let it
create one (Gradle 8.9). Then click **Run**, or use *Build → Build APK(s)*.

## Where things live

| File | What it does |
|---|---|
| `MainActivity.kt` | Pager (left / home / right), favorites, search, menus, widget add flow, settings |
| `AlphabetScrubber.kt` | The A–Z wave scroller |
| `HomeGestureLayout.kt` | Swipe-down / swipe-up / long-press gestures on home |
| `WidgetPage.kt` | One side page: widget stack, resize / reorder / move / remove |
| `WidgetHost.kt` | Widget host + long-pressable widget view |
| `WidgetPicker.kt` | Built-in widget chooser |
| `AppRepository.kt` | Loading apps, launching, shortcuts |
| `Prefs.kt` | Saved favorites, hidden apps, widget layout |

Tweak the accent color in `res/values/colors.xml`, or the type sizes in `res/layout/item_app.xml`.
