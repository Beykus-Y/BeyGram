# Local YRC and KRC plaintext

The embedded tag source accepts plaintext YRC and KRC in existing MP3 USLT and FLAC lyrics tags. No account data or audio leaves the device. Both formats carry the source duration of each line and segment. YRC uses absolute times. KRC offsets are relative to the line, with the optional global KRC offset applied once. Source whitespace and mixed scripts remain intact.

KRC translation and romanization are read when the documented language arrays match their source line counts. Invalid segment ranges fall back to the original text at line precision. The parser limits input, row length by the total input bound, segment count, timestamps, and language JSON depth. Compressed/encrypted payloads and online access are outside this local tag contract.

Format evidence: [AMLL YRC format guide](https://amll.dev/en/guides/lyric/formats), [KRC plaintext parser documentation and source](https://docs.rs/kugou_sdk/latest/src/kugou_sdk/lyric/parse.rs.html).
