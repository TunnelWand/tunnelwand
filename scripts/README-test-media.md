# Streaming test-media fixtures

`scripts/fetch-test-media.sh` populates `test-media/` (repo root, **gitignored**)
with a broad corpus of media + edge-case files for exercising the desktop
streaming server, the Android player, library scan/browse, and
thumbnailing.

```bash
./scripts/fetch-test-media.sh            # download real samples + generate the rest
SKIP_LARGE=1 ./scripts/fetch-test-media.sh   # skip the large seek-test download
SKIP_DOWNLOAD=1 ./scripts/fetch-test-media.sh  # fully offline (ffmpeg only)
TW_MEDIA_DIR=/some/path ./scripts/fetch-test-media.sh
```

Idempotent — existing non-empty files are skipped, so re-running only fills
gaps. A fresh `test-media/MANIFEST.txt` is written each run. Requires `ffmpeg`;
`curl`/`zip` optional (failures degrade gracefully — ffmpeg covers every codec).

## What it produces (~136 files, ~151 MB)

| Area | Coverage |
|------|----------|
| **Video codecs/containers** | H.264 (mp4/mkv/mov/ts/avi), HEVC, AV1, VP9, VP8, MPEG-4, MPEG-1, FLV, H.263 (3gp), WMV, Theora (ogv) |
| **Real samples** | test-videos.co.uk Big Buck Bunny (H.264/HEVC/AV1/VP9, 2 MB + 30 MB), W3C Sintel trailer (mp4/webm/ogv), archive.org BBB ~60 MB seek-test (`large_150mb_seektest.mp4`, despite the name) |
| **Resolution/fps** | 720p, 1080p, 4K UHD, portrait 1080×1920, 60 fps |
| **Track scenarios** | video-only (no audio), multi audio-track (eng/fra), embedded soft subtitles, chapters, rotation metadata (90°), HDR/10-bit HEVC |
| **HTTP-streaming** | `+faststart` vs moov-at-end (progressive download), 60 MB file for **range-request / seek**, 3-min long-playback |
| **Adaptive** | HLS VOD (`hls/index.m3u8` + `.ts`), HLS multi-bitrate ladder (`abr/master.m3u8`, 360p+720p), DASH (`dash/manifest.mpd`) |
| **Playlists** | `.m3u` (video), `.pls` (audio) |
| **Audio** | mp3, m4a/aac, flac, wav, ogg/vorbis, opus, mono, 5.1 surround, mp3 w/ embedded cover art |
| **Images** | jpg, png, bmp, tiff, webp, 4000×3000 large, animated gif, animated webp, svg, grayscale, alpha-transparency |
| **Subtitles** | sidecar `.srt`/`.vtt`/`.ass`, plus a sidecar matching a video basename (auto-pickup) |
| **Documents** | **multi-page PDF** (3 pages, pdftoppm-renderable) + minimal/edge PDF, Word `docx`/`odt`/`rtf`/`doc`, spreadsheet `xlsx`/`ods`/`xls`, presentation `pptx`/`odp`/`ppt`, `epub`, `txt` (UTF-8/emoji), `csv`, `md`, `json` — covers every server LibreOffice/pdftoppm thumbnail path |
| **Archives** | `zip`, `tar.gz`, `7z` |
| **Edge cases** | zero-byte file, no extension, spaces & special chars, unicode names, truncated/corrupt mp4, deep nested folders, "Pagination Test/" (24 clips), symlink (scanner-follow test) |

Synthetic clips carry a burned-in HH:MM:SS timecode so you can eyeball
seek/sync correctness during playback.

## Using the corpus with the desktop server

The desktop server scans **configured library folders** (kept in
`settings.json`; there is no env-settable root). To test:

1. Run the desktop app, add `…/tunnelwand/test-media` (or any subfolder) as a
   library folder.
2. Trigger a scan with **Scan** on the Library page (there is no scan endpoint).
3. Browse/stream over HTTPS: `GET /api/v1/browse`, `GET /api/v1/video/*file_path`,
   clips.

`scripts/happy-path-e2e.sh` then finds these videos automatically — it browses
the library root and picks the first `.mp4/.mkv/.webm/.mov` it sees. (The
scripts need an `https://` URL; see
[`e2e-desktop.md`](../docs/testing/e2e-desktop.md#https-and-ports).)

## Security test cases (not shipped as files — verify by request)

- **Path traversal** on `GET /api/v1/video/*file_path`, e.g. `GET /api/v1/video/../../../../etc/passwd` must be rejected.
- **Symlink escape**: `audio/symlink_to_tone.mp3` is benign (→ `tone.mp3`); the scanner does not follow symlinked folders, and keeps a symlinked file only if its target is shared.
- **Corrupt input**: `video/corrupt_truncated.mp4` must fail gracefully (no crash) in stream/thumbnail paths.
