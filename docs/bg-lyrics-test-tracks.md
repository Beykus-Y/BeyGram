# Word-timed test tracks

Manual test set for word-level BG Lyrics and BG Kinetic. The final row is the user-reported regression track. All entries below are public LRCLIB v1 records
(`https://lrclib.net/api/get/<id>`) fetched on 2 December 2026 with the project User-Agent
`BeyGram/Android (https://github.com/Beykus-Y/BeyGram)`. Every record returned `hasWordSync: true` and a
`lyricsfile` whose lines contain `words` entries with a `start_ms`. No lyric text is stored in this repository.

| # | Artist | Title | Album / version | Duration | LRCLIB id | Word lines | Word segments |
|---|---|---|---|---|---|---|---|
| 1 | M83 | Midnight City | M83 'Midnight City' | 244 s | 34566184 | 22/22 | 137 |
| 2 | Billie Eilish | bad guy | Billie Eilish | 194 s | 1121953 | 49/49 | 259 |
| 3 | The Weeknd | Blinding Lights | The Weeknd - Blinding Lights | 200 s | 3204715 | 35/35 | 259 |
| 4 | Taylor Swift | Anti-Hero | Official Music Video | 201 s | 3282051 | 52/52 | 337 |
| 5 | Radiohead | Creep | Creep | 239 s | 1004644 | 37/37 | 166 |
| 6 | Coldplay | Yellow | Coldplay | 267 s | 8566590 | 37/37 | 210 |
| 7 | Dua Lipa | Levitating | Dua Lipa (album version without DaBaby) | 204 s | 8997425 | 74/74 | 542 |
| 8 | Linkin Park | In the End | Linkin Park | 217 s | 34466041 | 51/51 | 389 |
| 9 | Кино | Группа крови | Группа крови | 284 s | 1023396 | 29/29 | 127 |
| 10 | Земфира | Искала | Земфира | 214 s | 39133127 | 27/27 | 130 |
| 11 | Молчат Дома | Судно (Борис Рижий) | Etazhi (Этажи) | 141 s | 16532974 | 28/28 | 100 |
| 12 | IC3PEAK | Смерти больше нет | Сказка | 202 s | 2431120 | 52/52 | 280 |
| 13 | YOASOBI | 夜に駆ける | 夜に駆ける | 281 s | 32782129 | 56/56 | 68 |
| 14 | LiSA | 紅蓮華 | 紅蓮華 | 234 s | 10121985 | 34/34 | 80 |
| 15 | BTS | Dynamite | BTS - Dynamite | 199 s | 14932099 | 57/57 | 551 |
| 16 | ROSALÍA | DESPECHÁ | Official Video | 159 s | 35813665 | 52/52 | 370 |
| 17 | LILDRUGHILL, ROCKET | Терминал | All Babies Fly | 161 s | 15181901 | 49/49 | 331 |

For every record the extracted segment starts are monotonic and lie inside their line start/end interval.
Those are the only properties checked here. Word ends are not published by these records, so BeyGram uses
the next source word start (or the explicit line end) as the display boundary; it never synthesizes a word start.

## How to use the set

1. Enable external lyric lookup in BeyGram settings and play the exact recording (match the duration shown).
2. Open BG Lyrics. The current word should be accented and move at each source start. A whole-line accent
   means the app received line-only lyrics or the record did not match by duration.
3. In a debug build, enable BG Kinetic diagnostics and check the `BgKinetic` log for `source` and `mode`.
   `mode=WordSynced` proves the source and parser preserved word timing.
4. Repeat with BG Kinetic and with reduce motion. Reduce motion must keep the informative word accent.
5. Record the result by hand. Catalog timing is community-contributed and is not a substitute for a manual
   vocal reference.

## Known catalogue quirks

- Some LRCLIB records put the performer in the album field (M83, Billie Eilish, Coldplay, Linkin Park).
  The matcher uses title, artist, album and duration, so an album mismatch can make the record fall back to
  line-only LRC.
- `Anti-Hero`, `DESPECHÁ` and `In the End` above identify official-video versions. Use the matching audio.
- LRCLIB record 14154923 stores artist and title swapped. The table uses 39133127 instead.
- This set is not the JamendoLyrics evaluation corpus and no accuracy metric is claimed for it.

