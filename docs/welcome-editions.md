# Android welcome editions

The feature tour is local UI, not an update checker. There is no request for release notes,
network artwork, TDLib identity or message history. It never writes the user's appearance on its own.

## Adding the next edition

1. In `ui/screens/start/WelcomeTour.kt`, supply a short, localized teaser and one or more
   `WelcomePage(title, detail)` entries in `currentStory`. A text-only page needs nothing else.
   Add a small optional Compose preview using deterministic sample data, never a real chat.
   An optional `WelcomeAction` has an explicit label and a typed destination handled in
   `BeyGramApp.kt`; do not launch anything until the reader taps it.
2. Keep the index within the same edition stable for restored screens. Localize every resource in
   the default Russian values and in en/de/es/fr. Update the preview and navigation tests.
3. Raise `WelcomeEdition` in `data/appearance/WelcomeHistory.kt` once for a **new story**.
   Never tie it to the APK build counter, account, channel changes or the number of launches.
   No version or release-workflow changes are necessary.

## Acceptance

- Clean install: after TDLib requests a phone, preview both designs, choose Sign in, go Back,
  rotate, and continue again. Existing QR, code, two-factor and restored sessions take precedence.
  The first launch must not also advertise its own edition after sign-in.
- In-place upgrade with an existing account: open the main inbox with no update offer or search.
  Open or dismiss the news row. It should not interrupt a chat, recur on restart or show per account.
  Repeat through Settings → Updates → What’s new. No page auto-advances.
- Try each scene. The app opens a wallpaper **draft**. Cancel must preserve the previous setting,
  including an imported image. Apply only changes the wallpaper when explicitly chosen.
- If Android cannot provide install metadata and no marker exists, prefer a first visit with no
  announcement. The feature never infers install status from account contents.
- CI captures under `build/outputs/roborazzi/review/welcome-*.png` use the production Compose
  components with synthetic input on Robolectric API 34. They are not a physical-device,
  real-login or real-package-upgrade test. Existing checked-in screenshot goldens are not changed.
