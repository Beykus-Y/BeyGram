# BG Lyrics 3.0 source audit

Baseline DEV revision: `c9808afb2` (updated for #1506 on 2 December 2026). BG Lyrics coordinates Embedded Tags, Yandex Music and LRCLIB through `LyricsRepository`. The external lookup setting stays opt-in. `isRestrictedCatalog` governs audio-file redistribution/export/forwarding only; public-metadata external lyrics lookup (LRCLIB) is allowed for Yandex Music public catalog tracks when external lookup opt-in is enabled.

| Source | Verified contract and decision |
| --- | --- |
| [LRCLIB](https://lrclib.net/docs) | The existing v1 JSON endpoints document `lyricsfile` and `hasWordSync`. Read explicit starts and ends from [Lyricsfile 1.0](https://github.com/tranxuanthang/lyricsfile/blob/main/SPECIFICATION.md) through the current source, with fallback to the current LRC/plain fields. The v2 beta is unnecessary here. |
| NetEase Cloud Music | No official third-party YRC/LRC endpoint with documented access, quotas, regions and display/cache terms was verified. Client endpoints do not establish third-party authorization. |
| [Kugou Music](https://open.kugou.com/) | No official KRC/LRC endpoint with third-party access and display/cache terms was verified. Better Lyrics offers a separate line-level Kugou response, which does not establish access to original KRC. |
| [Better Lyrics](https://docs.betterlyrics.org/) | The public API documents cached TTML, QQ QRC and line-level Kugou. Fresh TTML lookups can require a key, and the operator is not issuing new keys. Query metadata is documented, but the reviewed response contract did not supply independently verified recording identity for precise timing or explicit client-side cache terms. |
| [QQ Music](https://cloud.tencent.com/document/product/1081) | Tencent documents a QQ Music integration in an authorized IoT context. It does not establish an Android third-party QRC contract for BeyGram. |
| [Musixmatch](https://github.com/musixmatch/musixmatch-sdk) | Official developer SDK exists. RichSync access and display/cache entitlements for BeyGram were not verified. |
| [Deezer](https://cdn-content.dzcdn.net/pdf/CGU-developers.pdf) | The developer terms describe API access subject to their restrictions. A public synchronized lyrics contract was not verified. |
| [Binimum / lrc.red](https://lrc.red/api) | Public API specifies application identity and a contact email in the User-Agent plus a linked attribution wherever the data appears. The current lyrics footer renders unlinked source text. An integration needs a confirmed application contact and linked attribution, plus a decision on client caching. |
| [lrcmux](https://github.com/f1nniboy/lrcmux) | The project documents a self-hosted aggregator. Hosting, upstream display/cache permissions, quotas and a production endpoint for BeyGram were not verified. |

The retained LRCLIB attribution and controls cover the new representation. The parser bounds payload size, nesting, timestamps and per-line word counts. Explicit word ends are required because an unspecified end has no agreed inference rule in the draft spec. Files with non-zero global offsets fall back to the existing LRC/plain representations because the draft leaves their semantics unresolved.

No coverage, latency or network-usage comparison has been measured. A comparison needs a fixed, authorized multilingual track set and a checked reference recording for each title.

## Re-check on 2 December 2026

- LRCLIB: the documented v1 records expose `hasWordSync` and a `lyricsfile`. In the public catalog those word
  entries usually publish only `start_ms`, not `end_ms`. The parser now keeps those starts as exact source
  evidence and uses the next source word start or the explicit line end as the display boundary, the same
  rule enhanced LRC already uses. No word start is synthesized. A 16-record set is listed in
  [bg-lyrics-test-tracks.md](bg-lyrics-test-tracks.md).
- lrc.red / Binimum: the published API terms still require a User-Agent that names the app with a link **and a
  contact email**, plus a linked credit wherever the data is shown. The repository has a link but no
  confirmed public project email, and inventing or reusing one is not acceptable. This source stays blocked
  until the owner provides a contact address and approves linked attribution in the lyrics footer. The current
  footer renders source text without a link, so attribution would need a small UI change as well.
- NetEase, Kugou, Musixmatch, QQ Music and Deezer: no new public third-party contract with display/cache
  rights was verified in this pass. They remain unchecked, not implemented.
- Better Lyrics and lrcmux: unchanged from the audit above; no independently verified recording identity,
  cache terms or BeyGram production endpoint.

## Coverage regression follow-up on 2 December 2026

The owner reported that the track «Терминал» by LILDRUGHILL and ROCKET (161 s) used to show LRCLIB text and
stopped showing it on dev-907. The public LRCLIB search returns several valid records for this title, including
`15181901` (`LILDRUGHILL, ROCKET`, 161 s) and `10229024` (`LILDRUGHILL`, 162 s), all with `hasWordSync` and
`lyricsfile` entries that publish only word `start_ms`. Static review found three coverage defects and one
upgrade hazard:

- Artist matching used an all-or-nothing token overlap, so a query naming only the primary artist could reject
  a record listing a featured artist (and the reverse). The matcher now accepts the same primary artist with a
  different featured-artist list, while still rejecting a different primary artist, a tribute name and a
  conflicting version tag. Exact artist matches keep the higher score.
- When a `lyricsfile` parsed but `scoreCandidate` returned null, `parseRecord` returned null and skipped the
  valid `syncedLyrics` and `plainLyrics` fallbacks. A rejected rich result now falls through instead of
  discarding the whole record.
- Structured search required the album field, and a noisy album could hide every candidate. Search now retries
  without the album and finally with a broad `q` query. `/api/get` 4xx responses other than 429 also continue to
  search instead of stopping.
- The lyrics 3.1 cache key changes with the local-file flag. A positive entry written under the previous key is
  now read once, promoted to the new key and reused, so an upgrade does not hide previously cached text while a
  fresh network request is failing. Negative cache entries are not reused across the key change.

The privacy gate continues to block private, secret, view-once, protected-chat, and unknown-privacy media as well as disabled external lookup before any request or cache read. Per the repository owner's explicit decision on 2 December 2026 (#1506), `isRestrictedCatalog` remains enforced for audio export/forwarding/sharing restrictions and no longer blocks public-metadata LRCLIB lyrics lookup for Yandex Music catalog tracks when opt-in is enabled. No user text, chat, account, playback URL, or token is sent to LRCLIB. The fix is covered by multi-artist, broad-search, legacy-cache, and Yandex-catalog LRCLIB regression tests; actual physical device retest is still required.
