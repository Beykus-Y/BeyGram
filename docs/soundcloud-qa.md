# SoundCloud acceptance

SoundCloud uses native Media3 HLS and progressive streaming. The regular player does not download full SoundCloud
tracks to disk, and file-based BG Mix cannot take over a SoundCloud stream. Telegram and Yandex keep their own
playback paths. No additional login, downloading, exporting or sharing of the audio was enabled.

## Automated gates

* JVM tests exercise source selection, explicit HLS MIME (including extensionless manifest URLs), catalog
  failure versus a genuine empty response, bounded retries, stream eligibility, and local trace privacy.
* On a pull request from a branch starting with `fix/soundcloud-`, Android CI generates synthetic audio into
  only the test APK, starts a disposable API 34 emulator, and runs the production SoundCloud row and streaming
  source against a local in-memory data source. It requires READY, advancing AudioTrack output and playhead,
  first sound while the end of a multi-segment HLS track is blocked, an extensionless master and variant, an
  explicit retry after 429, and playback of a progressive source. No Telegram account or external provider is used.
* The same run checks the production tab at a narrow width, 200% fonts and multiple styles. Its artifact holds
  720×1560 screenshots, APK hashes, exact tested commit, and test results. No production OTA is part of this run.
* This synthetic fixture does not establish live SoundCloud availability, physical-device output, player
  foreground-service behavior, actual CDN performance or the cause of any specific historical failure.

## Live acceptance on a test device

1. Open Settings → Diagnostics → SoundCloud and turn on the playback trace.
2. In Music → SoundCloud, open search, choose a known public track that SoundCloud permits to play on the same
   connection, and press Play. Confirm that the elapsed time advances and audio can actually be heard. Pause,
   resume, and skip to another track. Confirm that Telegram and Yandex remain individually selectable.
3. If playback fails, open the local trace. It lists only per-attempt numbers, time since Play, phase names,
   HTTP classes, transport and fixed error categories. It never contains URLs, tokens, titles, account or track
   IDs, or raw exceptions. The trace is not uploaded. Turning recording off clears it.
4. Record the client build, Android version, time-to-first-sound and whether an explicit retry works. If the
   public track cannot play in the official service on the same connection, mark the live gate inconclusive.

Generate the fixtures on an authorized test host with `bash scripts/make-soundcloud-playback-fixture.sh` and use
only an isolated emulator. Do not point the CI runner script or instrumentation suite at an existing user device.
