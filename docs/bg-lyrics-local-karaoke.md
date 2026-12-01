# Local YRC and KRC plaintext

The embedded tag source accepts plaintext YRC and KRC in existing MP3 USLT and FLAC lyrics tags. No account data or audio leaves the device. Both formats carry the source duration of each line and segment. YRC uses absolute times. KRC offsets are relative to the line, with the optional global KRC offset applied once. Source whitespace and mixed scripts remain intact.

KRC translation and romanization are read when the documented language arrays match their source line counts. Invalid segment ranges fall back to the original text at line precision. The parser limits input, row length by the total input bound, segment count, timestamps, and language JSON depth. Compressed/encrypted payloads and online access are outside this local tag contract.

Format evidence: [AMLL YRC format guide](https://amll.dev/en/guides/lyric/formats), [KRC plaintext parser documentation and source](https://docs.rs/kugou_sdk/latest/src/kugou_sdk/lyric/parse.rs.html).

## LRCLIB coverage pilot

On December 1, 2026, the documented LRCLIB v1 search endpoint was queried once for each of the first two eligible Creative Commons songs in English, French, German and Spanish from the pinned JamendoLyrics metadata. The fixed Jamendo track IDs were 1465148, 1530532, 4242, 1173749, 77932, 49283, 1890762 and 1246750. Only public title and artist metadata were submitted. [Pinned JamendoLyrics metadata and per-track licenses](https://huggingface.co/datasets/jamendolyrics/jamendolyrics/blob/e9a8a63e7c828a0a7152c46752de5c24ae65de94/JamendoLyrics.csv)

LRCLIB returned HTTP 200 and an empty two-byte JSON array on every request. Baseline LRC/plain search coverage and Lyricsfile search coverage were both 0/8 for this sample. There were no HTTP errors. Median wall-clock response time was 294 ms and P95 by nearest rank was 804 ms. The decoded JSON response bodies totalled 16 bytes, excluding HTTP headers and transport overhead. This checks catalog search coverage and observed search latency for the sample. It does not measure full Android lookup latency, recording-match accuracy, regional availability, or Russian and Asian repertoire.
