<p align="center">
  <img src="assets/shunkan_logo.png" width="84" alt="Shunkan" />
</p>

<h1 align="center">Shunkan</h1>

<p align="center">
  Passive Japanese Kanji flashcards on your Android lockscreen, paired with guided stroke writing and Hiragana reading recall.
</p>

---

## What It Is

Most people check their phone dozens of times a day. Shunkan turns each routine wake into a quiet, effortless micro-review.

Instead of sending intrusive notifications or forcing long study sessions, Shunkan updates your lockscreen in the background while your phone sleeps. Every time the screen wakes, a single Kanji appears in optical center, drawing its stroke order slowly alongside its primary reading and English meaning.

---

## How It Works

<p align="center">
  <img src="assets/shunkan_flow.svg" alt="How Shunkan Works" />
</p>

1. **Prepared Before You Wake** — Shunkan selects the next Kanji in the background whenever your display sleeps or you leave the app, so the lockscreen is ready the moment the screen lights up.
2. **Slow Animated Stroke Order** — On wake, strokes draw continuously at a deliberate, readable pace against an OLED black background.
3. **Zero Clutter** — Displays only the character, kunyomi reading (with onyomi fallback), and English meaning. No badges, no banners, no notifications.

---

## Core Experience

### Lockscreen Flashcards
- **Live Wallpaper (Primary):** Full-screen centered display with continuous slow stroke animation whenever the screen is awake.
- **Lockscreen Widget (Android 14+):** Clean 2x2 flashcard widget for devices supporting lockscreen widgets, synchronized with the same active Kanji.

### Stroke Studio
- **Guided Practice:** Trace over a subtle character silhouette with active stroke highlighting, directional start indicators, and real-time order validation.
- **Memory Test:** Write the Kanji from memory using only its reading, meaning, and stroke count, tracked with accuracy feedback and a persistent completion streak.

### Reading Recall
- **Active Typing:** View the Kanji alone with no multiple-choice hints and enter its kunyomi or onyomi reading directly in Hiragana to build instant recognition.

### Adaptive JLPT Deck & Minimal Design
- **JLPT Calibration (N5–N1):** Balances new study Kanji with lower-level review cards according to your configurable review ratio, while preventing immediate repeats.
- **Personal Accent & Theme:** Choose between Dark and Light interface modes and five restrained monochrome-compatible accent colors.
- **Completely Offline:** Bundled dataset covering 317 JLPT N5 and N4 Kanji with complete stroke vectors. No accounts, no tracking, and no network access required.

---

## Getting Started

1. Install **Shunkan** on an Android 14+ device (`app/build/outputs/apk/release/app-release.apk`).
2. Select your target JLPT level during onboarding.
3. Tap **Set as Live Wallpaper** (or add the **Shunkan** widget from your system widget picker).

---

## Notes & Attribution

- **Android 14+:** Built exclusively for Android 14 and above.
- **Live Wallpaper Behavior:** Android renders live wallpapers behind home-screen icons as well as on the lockscreen.
- **Dataset:** Currently ships with 317 curated Kanji (N5 and N4); selecting N3–N1 gracefully draws from the bundled pool until expanded.
- **Stroke Vectors:** Kanji stroke order paths provided by [KanjiVG](http://kanjivg.tagaini.net/) under [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/).
