# Foreground voice commands: Android pilot

Default off. In Settings → BG Speech, install the model with the selected English or
Russian language, enable BG Speech, then enable **Voice commands for the player
(experimental)**. In the expanded player tap Voice command, wait for Listening,
then say one command and tap Finish (or wait for the eight-second capture limit).
A permission result never starts the microphone; tap again. There is no background
listener, storage, text logging, new model, remote recognition, or notification
permission.

- Russian: «стоп», «пауза», «продолжи», «следующий трек», «предыдущий трек».
- English: “stop”, “pause”, “resume”, “next track”, “previous track”.
- A pause preserves position. Next/Previous use the normal queue commands and the
  previous play intention if they can still be applied to the same queue.
- Recorder and playback state are checked at admission, while streaming, and
  before applying the final. Route change, focus changes, stale action, competing
  audio or a queue backlog must not execute a partly recognized command.

**Pilot scope:** steady regular (Exo) player only, no crossfade, BG Mix, renderer
handoff, private voice messages or capture in progress. Temporarily pause BeyGram
music and wait for Android music activity to settle; do not claim acoustic echo
cancellation. External speakers may still be audible in the room. Noise reduction
and barge-in will be a separately measured BG Vox slice, not a feature of this
PR.

## Device acceptance before broad opt-in

On a Samsung M21, use test tracks and an installed model:

1. Verify the control is absent on a clean/default configuration, then enable it.
   Deny mic permission, grant it, navigate out during the prompt, reopen, and check
   that no microphone starts without a new tap.
2. With two fixed tracks try Pause and Resume while playing and paused, then
   Next and Previous. On the first attempt wait for the Listening indicator. Verify
   position on pause/resume, queue order, and no unsolicited reactivation.
3. Try silence, spoken negation and arbitrary song lyrics on an external speaker
   during the listening window. Nothing should execute. Check that the normal
   player is not left stalled after an ordinary cancel/unrecognized phrase.
4. Trigger crossfade/BG Mix, start another Android music player, switch a headset,
   leave the player, lock the device or start a call. Confirm unsupported/stale
   sessions do not act, the mic indicator turns off, and there is no stale resume.
5. Check TalkBack announces buttons/listening status, and that default UI doesn't
   gain a row before the opt-in. Repeat with device volume changes, no model,
   background speech indexing and a cold model. Collect duration and outcomes
   only; do not record actual commands.
