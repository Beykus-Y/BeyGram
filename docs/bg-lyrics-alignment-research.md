# Forced alignment research

Research note for Epic #1428. No aligner is integrated into the app, no audio is uploaded, and no
accuracy number is claimed for BeyGram playback. This note records what can be evaluated offline and
what would be required before any production integration.

## Reference corpus

[JamendoLyrics MultiLang](https://huggingface.co/datasets/jamendolyrics/jamendolyrics) is an
automatic-lyrics-alignment benchmark with word start and end timestamps. Checked at revision
`e9a8a63e7c828a0a7152c46752de5c24ae65de94` on 2 December 2026:

- 118 songs in the pinned `JamendoLyrics.csv`: English 20, German 20, Spanish 20, French 19,
  Portuguese 20, Italian 19;
- 61 polyphonic songs, 19 with non-lexical singing and 2 with overlapping lyric lines;
- genres include pop, rock, hip-hop, indie, folk, jazz, metal, classical and others;
- licences are a mix of CC BY, BY-SA, BY-ND, BY-NC, BY-NC-SA and BY-NC-ND. The corpus is
  research/evaluation material and is not bundled with BeyGram;
- there is **no Russian** subset. A separate cleared Russian corpus is required for the target
  language, and the same applies to Cyrillic-adjacent and CJK repertoire.

The audio and annotations are used only on a development machine. The app never receives the
dataset. Any future experiment must not commit audio, annotated lyrics or model weights to the
repository.

## What can be measured

Keep the three error sources separate:

1. **Source error**: annotated word start/end versus the actual vocal onset/offset in the recording.
   JamendoLyrics is a manual reference, but annotation conventions and audio latency still differ.
2. **Processing error**: how a parser/timeline maps those timestamps to an active line/word at a
   given playback position. This can be tested with synthetic fixtures and a fake clock; it is not
   evidence of vocal accuracy.
3. **Output error**: when the pixel changes relative to the audio reaching the speaker. This needs a
   device capture and includes the audio output route latency.

Proposed metrics for an offline aligner comparison:

- word start MAE and median, word end MAE, P50/P95/P99 absolute error;
- line boundary error p95;
- missed words, inserted words and duplicated words;
- runtime per song, peak RSS, CPU time, GPU time and model size;
- separate results for polyphonic, non-lexical and overlapping subsets.

Do not report one aggregate number without the subset and the reference version.

## Candidate tools

| Tool / model | Licence | Russian | Size and Android fit | Notes |
|---|---|---|---|---|
| OpenAI Whisper tiny/base (multilingual) | MIT | yes | tiny ~75 MB, base ~142 MB; whisper.cpp or ONNX Runtime Mobile can run small models, but singing with accompaniment is out of distribution | Needs a constrained alignment step; raw transcription timestamps are too coarse |
| WhisperX | BSD-2-Clause | through Whisper | adds VAD and a wav2vec2 alignment model; larger than Whisper alone | Desktop research baseline, not an APK dependency |
| wav2vec2 / XLS-R + CTC forced alignment | Apache-2.0 (model card dependent) | yes | XLS-R 300M ~1.2 GB; too large for the APK | Strong multilingual candidate for an offline experiment |
| torchaudio forced align | BSD-style (PyTorch) | depends on acoustic model | desktop GPU/CPU | Useful to compare CTC emission quality without a product runtime |
| Montreal Forced Aligner | MIT | Russian pronunciation models exist, singing not targeted | desktop Python toolchain | Needs a lexicon and clean speech; likely weak on sustained vowels and rap |
| aeneas | AGPL-3.0 | many languages | desktop | AGPL is a distribution constraint; do not link it into the app |
| stable-ts | MIT | through Whisper | desktop | Convenience wrapper, no singing-specific advantage |

Model licences and weights must be re-checked at the exact revision before any use. A permissive
code licence does not automatically cover a model checkpoint or a training corpus.

## Recommended experiment

1. Pick 24 JamendoLyrics songs: six per available language, with at least four polyphonic and two
   non-lexical examples. Use the published word annotations as the text constraint.
2. Run Whisper base/small with WhisperX alignment and a wav2vec2/XLS-R CTC aligner. Also run a
   simple energy/DTW baseline. Record the metrics above.
3. Repeat on a small, manually annotated Russian set (not JamendoLyrics) covering a ballad, rock,
   rap, a sustained-vowel phrase and a duet. Keep the annotations and provenance outside the app.
4. Compare mixture input with a vocal-isolated input if a separation model is available; record the
   separation model licence and the extra runtime.
5. Only after this comparison decide whether any model is worth an on-device prototype. An
   on-device model would need a separate size, memory, battery and privacy approval, a bounded
   worker, cancellation on track change, and a cache keyed by audio hash + model version.

## Android constraints

The target is a Samsung Galaxy M21 (Exynos 9611, 4 GB class device) on Android 16. A 75 MB model
plus decoder and temporary buffers is already a meaningful install and memory cost; a 1 GB model is
not viable. Inference on singing is likely slower than real time on this CPU. The app must never
compete with PCM rendering or the next-track download.

Therefore forced alignment stays an offline research path. It is not a dependency of BG Lyrics,
BG Kinetic, or the word-timed LRCLIB route. No audio or lyric text is sent to an external AI service
without a separate owner decision and a rights review.