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

## Features (v2.0)

**Look & feel**
- **Lexend** font throughout
- Settings (long-press the clock, or long-press empty space → Launcher settings): text size, text color,
  accent color, app icons on/off, suggestions on/off, hidden apps, quick lock, contacts in search
- Custom rounded pop-up menus, smooth page transitions, diff-based lists for smooth scrolling

**Home**
- Big clock and date, **suggested apps** row (learns what you open and when), favorites in large type
- **Alphabet scrubber** with wave effect and haptics; **double-tap it to lock the phone**
- **Folders**: long-press an app → *Add to folder…*; tap a folder to open its pop-up card
- **Swipe right on an app** → all of that app's widgets, ready to add · swipe left → right widget page
- Swipe down → notifications · swipe up → search · double-tap empty space → lock

**Smart search** (swipe up)
- Apps (matches prefixes, initials like "gm" → Google Maps, and typos), ranked by how often you use them
- Contacts with a one-tap Call button · web search · open web addresses · quick math ("15%*240")

**Widget pages** (swipe left / right)
- Any app widget, plus Strata widgets: **Note**, **Big clock**, **Battery**, **Search bar**
- Long-press a widget → taller / shorter, reorder, move to the other page, settings, remove

**Quick lock** uses an Accessibility permission (Settings → Quick lock → Lock permission) so
fingerprint / face unlock keep working. Strata uses it only to lock the screen.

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
| `Prefs.kt` | Saved favorites, folders, settings, usage history, widget layout |
| `SettingsActivity.kt` | Launcher settings screen |
| `SearchEngine.kt` | Smart matching, contacts, quick math |
| `FolderOverlay.kt` / `FolderIconDrawable.kt` | Folder pop-up and folder icon |
| `StrataPopup.kt` | The custom pop-up menus |
| `StrataWidgets.kt` | Built-in note / clock / battery / search widgets |
| `AppSwipeHelper.kt` | Swipe gestures on app rows |
| `LockService.kt` | Double-tap to lock |

Tweak the accent color in `res/values/colors.xml`, or the type sizes in `res/layout/item_app.xml`.
