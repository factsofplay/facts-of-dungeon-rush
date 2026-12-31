# Bug report file format

The app's REPORT A BUG panel (LOG tab) saves one file, `factsofplay_bugreport_<yyyyMMdd_HHmm>.zip`. The format does not depend on how the file travels: today the user attaches it to a GitHub issue; a later upload would send the same bytes.

## Outer file (plain zip)

GitHub accepts `.zip` attachments up to 25 MB and refuses unknown extensions, so the outer file is an ordinary zip:

| Entry | Content |
|---|---|
| `README.txt` | A short note (English and Turkish): the report is encrypted for the maintainer. |
| `report.enc` | The inner zip, encrypted (below). |

The app keeps the whole file at or under 24,000,000 bytes. When it is larger, the app leaves out the oldest journal day and builds it again. When the newest day alone is too large, it leaves out that day's oldest hours. `report.json` records what was kept and left out (`bugReport.journalKept`, `bugReport.journalDropped`: days such as `2026-12-14`, hours such as `2026-12-15.08`).

## report.enc, version 1

| Offset | Size | Field |
|---|---|---|
| 0 | 4 | Magic `FDRE` |
| 4 | 1 | Format version, `1` |
| 5 | 8 | Key id: the first 8 bytes of SHA-256 over the public key's DER (SubjectPublicKeyInfo) |
| 13 | 2 | `n`, the wrapped key's length, big-endian (512 for RSA-4096) |
| 15 | n | A random AES-256 key, wrapped with RSA-OAEP (SHA-256, MGF1 SHA-256, empty label) |
| 15+n | 12 | A random GCM nonce |
| 27+n | rest | AES-256-GCM ciphertext of the inner zip, with the 16-byte tag at the end |

The header (bytes 0 to 27+n) is GCM's additional data, so a change to any byte of the file makes decryption fail. The app uses only the platform's crypto (`javax.crypto`, `java.security`). The code is `ReportCipher.java`; the public key is `app/src/main/assets/bugreport_public.pem`. The private key never enters the app or the repository.

## Inner zip

| Entry | Content |
|---|---|
| `report.json` | The app's report (build, `equipmentTrail`: which screen last changed each stored item and the last reading of it that was refused, `game.autoPickWaits`: what auto-pick waits for or `false`, `game.forgeOdds`: the drop odds read from Auto Loot above forge level 100, as `level:shares`, `game.read`: when the forge level, the highest item level, Auto Loot, the masteries and the runes were last read, Pick One history, opponents, OCR frames, crash records, log; `Share.reportJson`), plus `bugReport` (`format`, `journalKept`, `journalDropped`, `photos`, `photoErrors`, `firstInstallTime`, `lastUpdateTime`, `firstInstall`, `lastUpdate`, `gateChunks`, `gateMinutes`, `gateBytes`, `gateChunksDropped`). `bugReport.format` is `2` since the report holds `gate/`. `firstInstallTime` and `lastUpdateTime` are Android's `PackageInfo` times in epoch ms; `firstInstall` and `lastUpdate` are the same times in ISO 8601 with the phone's offset. A reinstall deletes the app's data and journal, and it shows as a recent `firstInstallTime`. Failure screenshots are named (`"screenshot": "failshots/<t>.jpg"`), not inlined. |
| `message.txt` | The user's message, UTF-8. |
| `photos/NN.jpg` | The user's photos: upright, long edge at most 1920 px, JPEG quality 85. |
| `failshots/<t>.jpg` | The newest 5 failure screenshots the app keeps for its own report. |
| `gate/<start epoch ms>.xz` | The frame gate's recording (below): one xz file for each minute or less of running, named by the wall-clock time it began. The newest within 10,000,000 bytes, at most 12; fewer bytes when the message, photos and failshots leave less than that beside 4,000,000 bytes kept free. |
| `journal/<yyyy-MM-dd.HH>.jsonl` | One file an hour, one JSON object a line: `{"t": epoch ms, "k": kind, ...}`. Kinds: `log` (`m`), `ocr` (`frame`, `m`, and `ocr` the first time a screen reads that way), `evidence` (`frame`, `entry`, `pixels`), `failshot` / `crash` (`file`), `fight` (`m`), `opponent` (`o`), `pick` (`o`, a Pick One history entry). |
| `journal/<yyyy-MM-dd.HH>.<name>` | That hour's files: failure screenshots (`shot-<frame>.jpg`), crash records (`exit_<t>.tombstone.pb`, `exit_<t>.anr.txt`). |

The journal lives in the app's private storage (`files/journal`). It keeps 7 days and at most 50 MB. Over 50 MB, the oldest day goes first. When today alone is over the limit, today's oldest hours go, then the current hour's oldest screenshots; the current hour's text stays. Times are the phone's local time.

## The frame gate's recording

Each `gate/*.xz` file decompresses to one chunk of what the frame gate (the part that decides when a frame is read) saw and did, look by look: times, the frame size, the app version, the outcomes of its tile tests, the tiles that moved, the overlay's cover, the gate's state, its action and the reason, and the red, green and blue means of 4 × 4 blocks in each 64 px tile that moved (16 × 16 px per block; every tile in a chunk's first look). The blocks make a coarse mosaic: small text cannot be read from it, large text such as a window title or a big number can still be made out. A look taken while another app is known to be in front keeps only its flags, action and reason. The byte format is described in `engine/GateRecorder.java`, and `engine/GateReplay.java` reads it.

The phone keeps the newest 12 chunks in `files/gate`, with no age limit. The chunks are chosen for the report before the journal is fitted to the size limit, so older journal days are left out before any chunk is.

## Opening a report

```sh
python3 tools/decrypt_report.py factsofplay_bugreport_20261215_2130.zip --key ~/.config/factsofplay/bugreport/private.pem
```

It writes `inner.zip` and the extracted `report/` folder next to the report. It needs the `cryptography` package (`apt install python3-cryptography` or `pip install cryptography`). Anyone with the public key can make a file in this format, so treat what is inside as untrusted input.
