#!/usr/bin/env bash
#
# fetch-test-media.sh — populate ./test-media with diverse streaming fixtures.
#
# Two sources:
#   1. DOWNLOAD  real-world public-domain samples (test-videos.co.uk, W3C,
#      Google gtv-videos-bucket) for realistic codec/container metadata.
#   2. GENERATE   the long tail (exotic containers, every audio/image format,
#      subtitles, HLS, DASH, playlists, edge cases) with ffmpeg — tiny,
#      deterministic, offline.
#
# Idempotent: existing non-empty files are skipped. Network failures are
# soft — ffmpeg-generated equivalents still cover every codec.
#
# Env:
#   TW_MEDIA_DIR   output dir (default: <repo>/test-media)
#   SKIP_LARGE=1   skip the single ~150 MB download
#   SKIP_DOWNLOAD=1  generate only, no network
#
set -uo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DIR="${TW_MEDIA_DIR:-$REPO_ROOT/test-media}"
V="$DIR/video"; A="$DIR/audio"; I="$DIR/image"; O="$DIR/other"
mkdir -p "$V" "$A" "$I" "$O" "$V/hls" "$V/dash" "$V/Nested Folder/Season 01"

DL_OK=0; DL_SKIP=0; GEN_OK=0
note(){ printf '  \033[2m%s\033[0m\n' "$*"; }
ok(){   printf '  \033[32m✓\033[0m %s\n' "$*"; }
skip(){ printf '  \033[33m∼\033[0m %s\n' "$*"; }
hdr(){  printf '\n\033[1m== %s ==\033[0m\n' "$*"; }

# dl <url> <dest> [maxtime]
dl(){
  local url="$1" dest="$2" mt="${3:-120}"
  if [[ -s "$dest" ]]; then skip "have $(basename "$dest")"; ((DL_SKIP++)); return 0; fi
  if curl -fsSL --retry 2 --connect-timeout 15 --max-time "$mt" -o "$dest.part" "$url" 2>/dev/null \
     && [[ -s "$dest.part" ]]; then
    mv "$dest.part" "$dest"; ok "$(basename "$dest")  ($(du -h "$dest" | cut -f1))"; ((DL_OK++))
  else
    rm -f "$dest.part"; skip "download failed: $url  (ffmpeg covers this codec)"; ((DL_SKIP++))
  fi
}

# gen <dest> <ffmpeg-args...>   — runs ffmpeg quietly, skips if file exists
gen(){
  local dest="$1"; shift
  if [[ -s "$dest" ]]; then skip "have $(basename "$dest")"; return 0; fi
  if ffmpeg -hide_banner -v error -y -nostdin "$@" "$dest" </dev/null 2>/dev/null && [[ -s "$dest" ]]; then
    ok "$(basename "$dest")  ($(du -h "$dest" | cut -f1))"; ((GEN_OK++))
  else
    printf '  \033[31m✗\033[0m ffmpeg failed: %s\n' "$(basename "$dest")"
  fi
}
# common synthetic inputs: a labelled test pattern + a sine tone
SRC_V='-f lavfi -i testsrc=size=1280x720:rate=30,drawtext=text=%{pts\\:hms}:fontsize=48:x=20:y=20:fontcolor=white'
SRC_A='-f lavfi -i sine=frequency=440:sample_rate=48000'

# ── 1. DOWNLOAD real samples ────────────────────────────────────────────────
if [[ "${SKIP_DOWNLOAD:-0}" != "1" ]]; then
  hdr "Downloading real-world samples"
  TV="https://test-videos.co.uk/vids/bigbuckbunny"
  dl "$TV/mp4/h264/720/Big_Buck_Bunny_720_10s_2MB.mp4"   "$V/bbb_h264_720p_2mb.mp4"
  dl "$TV/mp4/h264/1080/Big_Buck_Bunny_1080_10s_30MB.mp4" "$V/bbb_h264_1080p_30mb.mp4" 180
  dl "$TV/mp4/h265/720/Big_Buck_Bunny_720_10s_2MB.mp4"   "$V/bbb_hevc_720p_2mb.mp4"
  dl "$TV/mp4/av1/720/Big_Buck_Bunny_720_10s_2MB.mp4"    "$V/bbb_av1_720p_2mb.mp4"
  dl "$TV/webm/vp9/720/Big_Buck_Bunny_720_10s_2MB.webm"  "$V/bbb_vp9_720p_2mb.webm"
  dl "$TV/mkv/h264/720/Big_Buck_Bunny_720_10s_2MB.mkv"   "$V/bbb_h264_720p_2mb.mkv"
  # W3C Sintel trailer — three containers, same content (good A/B test)
  dl "https://media.w3.org/2010/05/sintel/trailer.mp4"  "$V/sintel_trailer.mp4"
  dl "https://media.w3.org/2010/05/sintel/trailer.webm" "$V/sintel_trailer.webm"
  dl "https://media.w3.org/2010/05/sintel/trailer.ogv"  "$V/sintel_trailer.ogv"
  # One large file for long-playback / range-request / seek testing (~150 MB).
  # Try real hosts; if all are down, synthesize locally by looping the 30 MB
  # sample (offline, deterministic, still a genuine large seekable MP4).
  if [[ "${SKIP_LARGE:-0}" != "1" && ! -s "$V/large_150mb_seektest.mp4" ]]; then
    dl "https://archive.org/download/BigBuckBunny_124/Content/big_buck_bunny_720p_surround.mp4" \
       "$V/large_150mb_seektest.mp4" 600
    if [[ ! -s "$V/large_150mb_seektest.mp4" && -s "$V/bbb_h264_1080p_30mb.mp4" ]]; then
      note "real large-file hosts unreachable — synthesizing 150 MB locally"
      cl=$(mktemp); for _ in 1 2 3 4 5; do echo "file '$V/bbb_h264_1080p_30mb.mp4'" >> "$cl"; done
      ffmpeg -hide_banner -v error -y -nostdin -f concat -safe 0 -i "$cl" -c copy \
        "$V/large_150mb_seektest.mp4" </dev/null 2>/dev/null \
        && ok "large_150mb_seektest.mp4 (synthesized, $(du -h "$V/large_150mb_seektest.mp4"|cut -f1))" \
        && { ((++GEN_OK)); true; } || skip "large-file synthesis failed"
      rm -f "$cl"
    fi
  fi
fi

# ── 2. GENERATE video containers/codecs ─────────────────────────────────────
hdr "Generating video (synthetic, labelled timecode)"
gen "$V/synthetic_h264.mkv"  $SRC_V $SRC_A -t 6 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest
gen "$V/synthetic_h264.mov"  $SRC_V $SRC_A -t 6 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest
gen "$V/synthetic_mpeg4.avi" $SRC_V $SRC_A -t 6 -c:v mpeg4 -c:a libmp3lame -shortest
gen "$V/synthetic.flv"       $SRC_V $SRC_A -t 6 -c:v flv -c:a libmp3lame -ar 44100 -shortest
gen "$V/synthetic_h264.ts"   $SRC_V $SRC_A -t 6 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest -f mpegts
gen "$V/synthetic.3gp"       -f lavfi -i testsrc=size=176x144:rate=15 $SRC_A -t 6 -c:v h263 -c:a aac -ar 8000 -ac 1 -shortest
gen "$V/synthetic_vp9.webm"  $SRC_V -f lavfi -i sine=frequency=440 -t 6 -c:v libvpx-vp9 -b:v 0 -crf 40 -c:a libopus -shortest
gen "$V/synthetic_hevc.mp4"  $SRC_V $SRC_A -t 6 -c:v libx265 -preset ultrafast -tag:v hvc1 -pix_fmt yuv420p -c:a aac -shortest
gen "$V/synthetic_av1.mp4"   -f lavfi -i testsrc=size=320x240:rate=10 -t 2 -c:v libaom-av1 -cpu-used 8 -crf 50 -pix_fmt yuv420p
# resolution / framerate / track edge cases
gen "$V/portrait_1080x1920.mp4" -f lavfi -i testsrc=size=1080x1920:rate=30 $SRC_A -t 5 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest
gen "$V/uhd_4k_short.mp4"       -f lavfi -i testsrc=size=3840x2160:rate=24 -t 3 -c:v libx264 -preset ultrafast -pix_fmt yuv420p
gen "$V/highfps_60.mp4"         -f lavfi -i testsrc=size=1280x720:rate=60 -t 4 -c:v libx264 -preset ultrafast -pix_fmt yuv420p
gen "$V/video_only_no_audio.mp4" $SRC_V -t 5 -c:v libx264 -preset ultrafast -pix_fmt yuv420p
gen "$V/long_playback_3min.mp4"  $SRC_V $SRC_A -t 180 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest
# nested folder (exercises /browse recursion + library scan)
gen "$V/Nested Folder/Season 01/episode 1 (with spaces).mp4" -f lavfi -i testsrc=size=640x360:rate=15 -t 4 -c:v libx264 -preset ultrafast -pix_fmt yuv420p

# ── 3. GENERATE audio formats ───────────────────────────────────────────────
hdr "Generating audio"
gen "$A/tone.mp3"  $SRC_A -t 8 -c:a libmp3lame -b:a 192k -metadata title="TW Test Tone" -metadata artist="TunnelWand"
gen "$A/tone.m4a"  $SRC_A -t 8 -c:a aac -b:a 192k
gen "$A/tone.flac" $SRC_A -t 8 -c:a flac
gen "$A/tone.wav"  $SRC_A -t 8 -c:a pcm_s16le
gen "$A/tone.ogg"  $SRC_A -t 8 -c:a libvorbis
gen "$A/tone.opus" $SRC_A -t 8 -c:a libopus
# mp3 with embedded cover art (exercises thumbnail / now-playing art)
if [[ ! -s "$A/tone_with_cover.mp3" ]]; then
  ffmpeg -hide_banner -v error -y -nostdin -f lavfi -i sine=frequency=523:sample_rate=44100 \
    -f lavfi -i color=c=indigo:s=500x500 -t 8 -map 0:a -map 1:v -frames:v 1 \
    -c:a libmp3lame -b:a 192k -id3v2_version 3 -metadata:s:v title="cover" \
    -disposition:v attached_pic "$A/tone_with_cover.mp3" </dev/null 2>/dev/null \
    && ok "tone_with_cover.mp3" && { ((++GEN_OK)); true; } || skip "cover-art mp3 failed"
fi

# ── 4. GENERATE images ──────────────────────────────────────────────────────
hdr "Generating images"
gen "$I/test.jpg"  -f lavfi -i testsrc=size=1280x720 -frames:v 1
gen "$I/test.png"  -f lavfi -i testsrc=size=1280x720 -frames:v 1
gen "$I/test.bmp"  -f lavfi -i testsrc=size=800x600 -frames:v 1
gen "$I/test.tiff" -f lavfi -i testsrc=size=800x600 -frames:v 1
gen "$I/test.webp" -f lavfi -i testsrc=size=800x600 -frames:v 1
gen "$I/large_4000x3000.jpg" -f lavfi -i testsrc=size=4000x3000 -frames:v 1
gen "$I/animated.gif"  -f lavfi -i testsrc=size=320x240:rate=10 -t 3
gen "$I/animated.webp" -f lavfi -i testsrc=size=320x240:rate=10 -t 3 -loop 0
cat > "$I/vector.svg" <<'SVG'
<svg xmlns="http://www.w3.org/2000/svg" width="400" height="300">
  <rect width="400" height="300" fill="#6366F1"/>
  <text x="200" y="160" font-size="32" fill="#fff" text-anchor="middle">TunnelWand SVG</text>
</svg>
SVG
ok "vector.svg"

# ── 5. Subtitles ────────────────────────────────────────────────────────────
hdr "Subtitles"
cat > "$O/sample.srt" <<'SRT'
1
00:00:00,000 --> 00:00:03,000
TunnelWand test subtitle — line one.

2
00:00:03,000 --> 00:00:06,000
Streaming fixture · second cue.
SRT
cat > "$O/sample.vtt" <<'VTT'
WEBVTT

00:00:00.000 --> 00:00:03.000
TunnelWand WebVTT cue one.

00:00:03.000 --> 00:00:06.000
Second WebVTT cue.
VTT
cat > "$O/sample.ass" <<'ASS'
[Script Info]
ScriptType: v4.00+
[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour
Style: Default,Arial,28,&H00FFFFFF
[Events]
Format: Layer, Start, End, Style, Text
Dialogue: 0,0:00:00.00,0:00:03.00,Default,TunnelWand ASS subtitle.
ASS
ok "sample.srt / sample.vtt / sample.ass"

# ── 6. Playlists ────────────────────────────────────────────────────────────
hdr "Playlists"
cat > "$V/playlist.m3u" <<'M3U'
#EXTM3U
#EXTINF:6,Synthetic H264 MKV
synthetic_h264.mkv
#EXTINF:6,Synthetic VP9 WebM
synthetic_vp9.webm
#EXTINF:180,Long Playback 3min
long_playback_3min.mp4
M3U
cat > "$A/playlist.pls" <<'PLS'
[playlist]
NumberOfEntries=2
File1=tone.mp3
Title1=TW Test Tone (MP3)
File2=tone.flac
Title2=TW Test Tone (FLAC)
Version=2
PLS
ok "video/playlist.m3u / audio/playlist.pls"

# HLS: real segmented stream (master + media playlist + .ts segments)
if [[ ! -s "$V/hls/index.m3u8" ]]; then
  ffmpeg -hide_banner -v error -y -nostdin -f lavfi -i testsrc=size=640x360:rate=25 \
    -f lavfi -i sine=frequency=440 -t 12 -c:v libx264 -preset ultrafast -pix_fmt yuv420p \
    -g 75 -keyint_min 75 -sc_threshold 0 -force_key_frames "expr:gte(t,n_forced*3)" \
    -c:a aac -shortest -f hls -hls_time 3 -hls_playlist_type vod \
    -hls_segment_filename "$V/hls/seg_%03d.ts" "$V/hls/index.m3u8" </dev/null 2>/dev/null \
    && ok "hls/index.m3u8 + $(ls "$V"/hls/*.ts 2>/dev/null | wc -l) segments" && { ((++GEN_OK)); true; } \
    || skip "HLS generation failed"
else skip "have hls/index.m3u8"; fi

# DASH: manifest + init/media segments
if [[ ! -s "$V/dash/manifest.mpd" ]]; then
  ffmpeg -hide_banner -v error -y -nostdin -f lavfi -i testsrc=size=640x360:rate=25 \
    -f lavfi -i sine=frequency=440 -t 12 -c:v libx264 -preset ultrafast -pix_fmt yuv420p \
    -c:a aac -shortest -f dash -seg_duration 3 "$V/dash/manifest.mpd" </dev/null 2>/dev/null \
    && ok "dash/manifest.mpd + segments" && { ((++GEN_OK)); true; } || skip "DASH generation failed"
else skip "have dash/manifest.mpd"; fi

# ── 7. Other documents + edge cases ─────────────────────────────────────────
hdr "Documents & edge cases"
printf 'TunnelWand test document.\nPlain UTF-8 text — café, 日本語, emoji 🎬.\n' > "$O/readme.txt"
printf '{"app":"tunnelwand","kind":"test-fixture","ok":true}\n' > "$O/data.json"
# minimal valid 1-page PDF
cat > "$O/document.pdf" <<'PDF'
%PDF-1.1
1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj
2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj
3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 300 144]/Contents 4 0 R/Resources<</Font<</F1 5 0 R>>>>>>endobj
4 0 obj<</Length 58>>stream
BT /F1 18 Tf 20 80 Td (TunnelWand test PDF) Tj ET
endstream endobj
5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj
trailer<</Root 1 0 R>>
%%EOF
PDF
( cd "$O" && zip -q archive.zip readme.txt data.json 2>/dev/null ) && ok "archive.zip" || skip "zip unavailable"
# edge cases
: > "$O/zero_byte_file.dat"
printf 'binary-ish payload no extension\n' > "$O/file_without_extension"
cp -f "$A/tone.mp3" "$O/file with spaces & (special) chars.mp3" 2>/dev/null
cp -f "$O/readme.txt" "$O/ünïcødé_名前.txt" 2>/dev/null
# genuinely corrupt mp4: moov-at-end file truncated before its moov atom
# (realistic interrupted-download — ffprobe/ExoPlayer must fail gracefully)
if [[ -s "$V/streaming_moov_at_end.mp4" && ! -s "$V/corrupt_truncated.mp4" ]]; then
  head -c 120000 "$V/streaming_moov_at_end.mp4" > "$V/corrupt_truncated.mp4" \
    && ok "corrupt_truncated.mp4 (moov stripped — unplayable by design)"
fi
ok "zero_byte / no-extension / spaces / unicode names"

# ── 8. Advanced streaming scenarios ─────────────────────────────────────────
hdr "Advanced streaming scenarios"
# faststart (moov atom up front → instant HTTP playback) vs moov-at-end
# (progressive-download worst case — exercises your /video range handling)
gen "$V/streaming_faststart.mp4"   $SRC_V $SRC_A -t 8 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest -movflags +faststart
gen "$V/streaming_moov_at_end.mp4" $SRC_V $SRC_A -t 8 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest
# multi audio-track (language selection) + embedded soft subtitles + chapters
gen "$V/multi_audio_eng_fra.mkv" -f lavfi -i testsrc=size=640x360:rate=25 -f lavfi -i sine=frequency=440 -f lavfi -i sine=frequency=880 \
    -t 6 -map 0:v -map 1:a -map 2:a -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac \
    -metadata:s:a:0 language=eng -metadata:s:a:1 language=fra -shortest
if [[ -s "$O/sample.srt" && ! -s "$V/embedded_soft_subs.mkv" ]]; then
  ffmpeg -hide_banner -v error -y -nostdin -f lavfi -i testsrc=size=640x360:rate=25 \
    -f lavfi -i sine=frequency=440 -i "$O/sample.srt" -t 6 -map 0:v -map 1:a -map 2 \
    -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -c:s srt -shortest \
    "$V/embedded_soft_subs.mkv" </dev/null 2>/dev/null && ok "embedded_soft_subs.mkv" && { ((++GEN_OK)); true; } || skip "soft-subs mux failed"
fi
if [[ -s "$V/synthetic_h264.mkv" && ! -s "$V/chaptered.mkv" ]]; then
  printf ';FFMETADATA1\n[CHAPTER]\nTIMEBASE=1/1000\nSTART=0\nEND=3000\ntitle=Intro\n[CHAPTER]\nTIMEBASE=1/1000\nSTART=3000\nEND=6000\ntitle=Main\n' > /tmp/tw_chap.txt
  ffmpeg -hide_banner -v error -y -nostdin -i "$V/synthetic_h264.mkv" -i /tmp/tw_chap.txt \
    -map_metadata 1 -codec copy "$V/chaptered.mkv" </dev/null 2>/dev/null \
    && ok "chaptered.mkv" && { ((++GEN_OK)); true; } || skip "chapter mux failed"
fi
# orientation, HDR/10-bit, boundary, legacy codecs
gen "$V/rotated_90.mp4"       $SRC_V -t 5 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -metadata:s:v:0 rotate=90
gen "$V/hdr10_10bit_hevc.mp4" -f lavfi -i testsrc=size=1280x720:rate=24 -t 4 -c:v libx265 -preset ultrafast -pix_fmt yuv420p10le -tag:v hvc1
gen "$V/tiny_single_frame.mp4" -f lavfi -i testsrc=size=320x240 -frames:v 1 -c:v libx264 -preset ultrafast -pix_fmt yuv420p
gen "$V/legacy_vp8.webm"   -f lavfi -i testsrc=size=320x240:rate=15 -f lavfi -i sine=frequency=440 -t 5 -c:v libvpx -b:v 300k -c:a libvorbis -shortest
gen "$V/legacy_mpeg1.mpg"  -f lavfi -i testsrc=size=352x288:rate=25 -f lavfi -i sine=frequency=440 -t 5 -c:v mpeg1video -c:a mp2 -shortest
gen "$V/legacy_wmv.wmv"    -f lavfi -i testsrc=size=320x240:rate=15 -f lavfi -i sine=frequency=440 -t 5 -c:v msmpeg4 -c:a wmav2 -shortest
# channel-layout audio
gen "$A/mono.mp3"          -f lavfi -i sine=frequency=440 -t 6 -ac 1 -c:a libmp3lame -b:a 128k
gen "$A/surround_5_1.m4a"  -f lavfi -i sine=frequency=440 -t 6 -ac 6 -channel_layout 5.1 -c:a aac -b:a 384k
# image pixel-format scenarios
gen "$I/grayscale.png"        -f lavfi -i testsrc=size=640x480 -frames:v 1 -pix_fmt gray
gen "$I/alpha_transparent.png" -f lavfi -i "color=c=red:s=400x400,format=rgba,geq=r=255:a=128" -frames:v 1
# multi-bitrate HLS ladder (ABR switching)
if [[ ! -s "$V/abr/master.m3u8" ]]; then
  mkdir -p "$V/abr"
  ffmpeg -hide_banner -v error -y -nostdin -f lavfi -i testsrc=size=1280x720:rate=25 -f lavfi -i sine=frequency=440 -t 12 \
    -filter_complex "[0:v]split=2[a][b];[a]scale=640:360[v0];[b]scale=1280:720[v1]" \
    -map "[v0]" -map 1:a -map "[v1]" -map 1:a \
    -c:v libx264 -preset ultrafast -c:a aac -b:v:0 400k -b:v:1 1500k \
    -g 75 -keyint_min 75 -sc_threshold 0 -force_key_frames "expr:gte(t,n_forced*3)" \
    -f hls -hls_time 3 -hls_playlist_type vod -var_stream_map "v:0,a:0 v:1,a:1" \
    -master_pl_name master.m3u8 -hls_segment_filename "$V/abr/v%v_s%03d.ts" "$V/abr/v%v.m3u8" \
    </dev/null 2>/dev/null && ok "abr/master.m3u8 (360p+720p ladder)" && { ((++GEN_OK)); true; } || skip "ABR HLS failed"
else skip "have abr/master.m3u8"; fi
# sidecar subtitle auto-pickup (matching basename next to the video)
if [[ -s "$V/synthetic_h264.mov" ]]; then
  cp -f "$V/synthetic_h264.mov" "$V/Movie With Sidecar Subs.mov" 2>/dev/null
  cp -f "$O/sample.srt" "$V/Movie With Sidecar Subs.srt" 2>/dev/null
  ok "Movie With Sidecar Subs.mov + .srt"
fi
# pagination / large-listing scenario (many tiny files in one folder)
PG="$V/Pagination Test"; mkdir -p "$PG"
if [[ $(ls "$PG" 2>/dev/null | wc -l) -lt 24 ]]; then
  for n in $(seq -w 1 24); do
    [[ -s "$PG/clip_$n.mp4" ]] || ffmpeg -hide_banner -v error -y -nostdin \
      -f lavfi -i "testsrc=size=160x120:rate=5" -frames:v 8 -c:v libx264 -preset ultrafast \
      -pix_fmt yuv420p "$PG/clip_$n.mp4" </dev/null 2>/dev/null
  done
  ok "Pagination Test/ (24 tiny clips)"
else skip "have Pagination Test/ (24 clips)"; fi
# symlink scenario — does the library scanner follow symlinks?
[[ -e "$A/symlink_to_tone.mp3" ]] || ln -s tone.mp3 "$A/symlink_to_tone.mp3" 2>/dev/null
ok "audio/symlink_to_tone.mp3 (symlink)"

# ── 9. Documents (office / pdf / ebook / archives) ──────────────────────────
# Server thumbnails these via pdftoppm + LibreOffice headless. Each soffice
# call uses an isolated profile (LibreOffice serialises on a shared profile
# and silently drops concurrent/rapid conversions). Word/Calc/Impress sources
# are flat-ODF XML — they open as true Writer/Calc/Impress docs and export
# cleanly to every binary/OOXML target (HTML import does not).
hdr "Generating documents"
if command -v soffice >/dev/null 2>&1; then
  S="$(mktemp -d)"
  cat > "$S/word.fodt" <<'FODT'
<?xml version="1.0" encoding="UTF-8"?>
<office:document xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" xmlns:fo="urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0" office:version="1.3" office:mimetype="application/vnd.oasis.opendocument.text">
<office:body><office:text><text:h>TunnelWand Test Document</text:h>
<text:p>Document-thumbnail fixture. UTF-8: caf&#233; &#26085;&#26412;&#35486; &#127916;.</text:p>
<text:p>Second paragraph of body text for the LibreOffice render path.</text:p>
</office:text></office:body></office:document>
FODT
  cat > "$S/sheet.fods" <<'FODS'
<?xml version="1.0" encoding="UTF-8"?>
<office:document xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" office:version="1.3" office:mimetype="application/vnd.oasis.opendocument.spreadsheet">
<office:body><office:spreadsheet><table:table table:name="Sheet1">
<table:table-row><table:table-cell><text:p>Name</text:p></table:table-cell><table:table-cell><text:p>Type</text:p></table:table-cell></table:table-row>
<table:table-row><table:table-cell><text:p>bbb_h264</text:p></table:table-cell><table:table-cell><text:p>video</text:p></table:table-cell></table:table-row>
</table:table></office:spreadsheet></office:body></office:document>
FODS
  cat > "$S/deck.fodp" <<'FODP'
<?xml version="1.0" encoding="UTF-8"?>
<office:document xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:draw="urn:oasis:names:tc:opendocument:xmlns:drawing:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" xmlns:svg="urn:oasis:names:tc:opendocument:xmlns:svg-compatible:1.0" office:version="1.3" office:mimetype="application/vnd.oasis.opendocument.presentation">
<office:body><office:presentation>
<draw:page draw:name="Slide1"><draw:frame svg:width="20cm" svg:height="3cm" svg:x="2cm" svg:y="2cm"><draw:text-box><text:p>TunnelWand Test Deck — Slide 1</text:p></draw:text-box></draw:frame></draw:page>
<draw:page draw:name="Slide2"><draw:frame svg:width="20cm" svg:height="3cm" svg:x="2cm" svg:y="2cm"><draw:text-box><text:p>Slide 2 — thumbnail fixture</text:p></draw:text-box></draw:frame></draw:page>
</office:presentation></office:body></office:document>
FODP
  cat > "$S/multi.html" <<'HTML'
<html><head><meta charset="utf-8"><title>TunnelWand Multi-page</title></head><body>
<h1>TunnelWand Multi-page PDF</h1><p>Page 1 — valid multi-page PDF for pdftoppm.</p>
<p style="page-break-before:always">Page 2</p><p style="page-break-before:always">Page 3</p>
</body></html>
HTML
  # loconv <libreoffice-filter> <src> <final-dest>
  loconv(){
    local fmt="$1" src="$2" dest="$3" p od prod
    if [[ -s "$dest" ]]; then skip "have $(basename "$dest")"; return 0; fi
    p="$(mktemp -d)"; od="$(mktemp -d)"
    timeout 150 soffice --headless -env:UserInstallation="file://$p" \
      --convert-to "$fmt" --outdir "$od" "$src" >/dev/null 2>&1
    prod="$(ls "$od"/*."$fmt" 2>/dev/null | head -1)"
    if [[ -s "$prod" ]]; then mv "$prod" "$dest"
      ok "$(basename "$dest")  ($(du -h "$dest" | cut -f1))"; ((++GEN_OK))
    else skip "LibreOffice $fmt failed (sandbox/profile)"; fi
    rm -rf "$p" "$od"
  }
  loconv pdf  "$S/multi.html" "$O/document_multipage.pdf"
  loconv docx "$S/word.fodt"  "$O/word_document.docx"
  loconv odt  "$S/word.fodt"  "$O/word_document.odt"
  loconv rtf  "$S/word.fodt"  "$O/word_document.rtf"
  loconv doc  "$S/word.fodt"  "$O/word_document.doc"
  loconv epub "$S/word.fodt"  "$O/ebook.epub"
  loconv xlsx "$S/sheet.fods" "$O/spreadsheet.xlsx"
  loconv ods  "$S/sheet.fods" "$O/spreadsheet.ods"
  loconv xls  "$S/sheet.fods" "$O/spreadsheet.xls"
  loconv pptx "$S/deck.fodp"  "$O/presentation.pptx"
  loconv ppt  "$S/deck.fodp"  "$O/presentation.ppt"
  loconv odp  "$S/deck.fodp"  "$O/presentation.odp"
  rm -rf "$S"
else
  skip "LibreOffice not installed — office/pdf doc fixtures skipped"
fi
# plain-text document family + extra archive formats
[[ -s "$O/data.csv" ]] || { printf 'name,type,size_mb\nbbb_h264_720p,video,2\ntone,audio,0.2\ntest,image,0.04\n' > "$O/data.csv"; ok "data.csv"; }
[[ -s "$O/notes.md"  ]] || { printf '# TunnelWand\n\nMarkdown fixture — **bold**, _italic_, `code`.\n\n- one\n- two\n' > "$O/notes.md"; ok "notes.md"; }
[[ -s "$O/archive.tar.gz" ]] || { tar -czf "$O/archive.tar.gz" -C "$O" readme.txt data.json 2>/dev/null && ok "archive.tar.gz"; }
if command -v 7z >/dev/null 2>&1; then
  [[ -s "$O/archive.7z" ]] || { 7z a -bso0 -bsp0 "$O/archive.7z" "$O/readme.txt" "$O/data.json" >/dev/null 2>&1 && ok "archive.7z"; }
fi

# ── Manifest ────────────────────────────────────────────────────────────────
{
  echo "# TunnelWand test-media manifest"
  echo "# generated $(date -u +%FT%TZ) by scripts/fetch-test-media.sh"
  echo
  ( cd "$DIR" && find . -type f ! -name MANIFEST.txt -printf '%-58p  %10s bytes\n' | sort )
} > "$DIR/MANIFEST.txt"

hdr "Summary"
note "downloaded: $DL_OK   skipped/cached: $DL_SKIP   generated: $GEN_OK"
note "total: $(find "$DIR" -type f ! -name MANIFEST.txt | wc -l) files, $(du -sh "$DIR" | cut -f1) in $DIR"
note "manifest: $DIR/MANIFEST.txt"
