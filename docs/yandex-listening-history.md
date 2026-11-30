# Yandex listening history (/plays): contract status

Status: **not verified against the live API.** Nothing in this document is a checked contract. This file records what the
code already does, what is missing, and the rules for the first sending change.

## What the code does today

- `WaveListenTracker` (`YandexWaveFeedback.kt`) turns radio playback into started, finished and skipped events for the
  wave's own feedback (`/rotor/session/.../feedback`). It covers only the radio.
- `WaveFeedbackPlan` sends those events with their batch ids; it does not send anything to a history endpoint.
- `MusicHistoryRecorder` observes `PlaybackEngine.state` read-only. The same approach can feed a history sender without
  changing the player.

## What is missing

- The `/plays` endpoint, its method, body fields and batch rules are not confirmed. The reference client (yamusic-rs) was
  not reachable from the build environment, and its licence is not checked (GPL-3.0 project: implement by meaning and
  cite the source, do not copy).
- A read endpoint for the history screen is not confirmed either.

## Rules for the first sending change

1. Off by default. A DEV-only switch, default off, so no event is sent until the owner turns it on.
2. Only tracks with the `ym:` key prefix are considered; other providers never reach this path.
3. Events go through `YandexPlaysQueue` (bounded to 200, de-duplicated while queued, oldest dropped first).
4. Sending uses `YandexHttp` only, so the request gap and the 429 pause apply.
5. Writes to the real account are not verified on a device. Each such PR says so: "device/live check not done".
6. Nothing is sent from the radio's own events; the radio already has its feedback path.

## Status of the code in this change

`YandexPlaysQueue` exists and is tested. It sends nothing and nothing calls it yet.
