# SoundCloud acceptance

SoundCloud uses native Media3 HLS and progressive streaming. The regular player does not download full SoundCloud
tracks to disk, and file-based BG Mix cannot take over a SoundCloud stream. Telegram and Yandex keep their own
playback paths. No additional login, downloading, exporting or sharing of the audio was enabled.

## Automated gates

* JVM tests exercise source selection, explicit HLS MIME (including extensionless manifest URLs), failure
  classification, the Retry-After cooldown, bounded and allowlisted redirect handling without credentials,
  and local trace privacy. They do not test credential discovery or the live catalog.
  Playback does not automatically repeat a 429. Retry-After supports delta seconds and HTTP dates; a missing value
  gives a two-second cooldown, and parsed cooldowns are bounded to one second through 24 hours. A missing
  selected rendition is a temporary playback failure, not evidence that its track metadata does not exist.
  A final authentication denial is never retried by the playback resolver; it cannot trigger another
  credential-refresh sequence.
* The dedicated GitHub-hosted SoundCloud proof workflow binds no service secrets and checks out no private
  submodules. It generates audio only in the test APK, starts a disposable offline API 34 emulator, and runs the
  production SoundCloud row and streaming source with a standalone ExoPlayer and in-memory data source. It
  requires READY, advancing AudioTrack output and playhead, the fMP4 init and first segment while a later segment
  is withheld, an extensionless master and variant, suppression of a too-early retry after 429, a fresh manual
  Play after the cooldown, and playback of a progressive source. It does not run upstream authorization,
  live endpoints or the app-wide PlaybackEngine control/FGS path.
* The same run checks the production tab at a narrow width, 200% fonts and multiple styles. Its artifact holds
  720×1560 screenshots, APK hashes, exact tested commit, and test results. No production OTA is part of this run.
* This synthetic fixture does not establish live SoundCloud availability, physical-device output, player
  foreground-service behavior, actual CDN performance or the cause of any specific historical failure.

## Live checks are separate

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
only an isolated emulator. The CI launcher refuses to run on an existing user device. These fixture checks do not
change upstream credential discovery or constitute permission to release or validate a live catalog.
