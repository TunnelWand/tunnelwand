# TunnelWand v1.0 Manual Testing Matrix

This checklist covers manual testing for the current v1 product:

- Desktop app: `desktop/tunnelwand-desktop/`
- Android app: `mobile/android/tunnelwand-stream/`
- Desktop HTTP API exposed by the Tauri app
- Go account backend in `web/backend/`
- Static marketing site in `web/tunnelwand.com/`

The desktop serves HTTPS with a self-signed certificate. For manual API calls use `https://` and `curl -k`.

Use this as a release checklist. Mark each item as Pass, Fail, Blocked, or Not Applicable and capture the device, OS, app version, build hash, and logs/screenshots for failures.

## Test Setup

### Required Environment

- [ ] Desktop app can be launched on the target OS.
- [ ] Android debug/release APK is installed on a real device or emulator.
- [ ] Desktop and Android device are on the same local network.
- [ ] Firewall allows inbound desktop server traffic on the configured port.
- [ ] `ffmpeg` is installed and reachable for clip flows.
- [ ] Optional document thumbnail tools are installed if testing PDF/Office thumbnails: `pdftoppm`, LibreOffice, ImageMagick.
- [ ] Go backend dependencies are available if testing account signup/login.
- [ ] Android device has enough storage for cache, clips, and downloads.
- [ ] Android device has camera access for QR scanning.
- [ ] Test network includes at least one normal WiFi scenario and one flaky/slow network scenario.
- [ ] Desktop test machine has a standard user account, not only an admin/root account.
- [ ] Desktop test machine has paths with spaces available for library testing.
- [ ] Desktop test machine has unicode-capable filesystem paths available for library testing.
- [ ] Logs are accessible for desktop, Android, backend, and browser/devtools.
- [ ] Testers know the expected app version and build hash.
- [ ] A bug-report template exists for failures.

### Result Recording

- [ ] Record platform: Linux, Windows, macOS, Android emulator, Android real device, browser.
- [ ] Record OS version.
- [ ] Record device model.
- [ ] Record Android API level.
- [ ] Record desktop CPU/GPU where playback or encoding fails.
- [ ] Record network type: same WiFi, guest WiFi, mobile hotspot, VPN enabled, VPN disabled.
- [ ] Record desktop server port.
- [ ] Record whether test used debug, release, AppImage, DEB, RPM, or APK build.
- [ ] Capture screenshot for every UI failure.
- [ ] Capture Android `logcat` for every crash or playback failure.
- [ ] Capture desktop logs for every server/API/ffmpeg failure.
- [ ] Capture HTTP request and response body for every API failure.
- [ ] Record whether issue is reproducible after app restart.
- [ ] Record whether issue is reproducible after clearing app data.

### Test Data

- [ ] Run `./scripts/fetch-test-media.sh`.
- [ ] Confirm `test-media/MANIFEST.txt` exists.
- [ ] Add `test-media/` as a desktop library folder.
- [ ] Scan the library from the desktop app.
- [ ] Confirm the library contains videos, audio files, images, documents, corrupt files, unicode paths, and nested folders.
- [ ] Confirm fixture includes H.264 MP4.
- [ ] Confirm fixture includes MKV.
- [ ] Confirm fixture includes WebM.
- [ ] Confirm fixture includes MOV.
- [ ] Confirm fixture includes AVI.
- [ ] Confirm fixture includes TS.
- [ ] Confirm fixture includes HEVC.
- [ ] Confirm fixture includes AV1.
- [ ] Confirm fixture includes VP9.
- [ ] Confirm fixture includes portrait video.
- [ ] Confirm fixture includes 60 fps video.
- [ ] Confirm fixture includes 4K video or mark as skipped if skipped by fixture options.
- [ ] Confirm fixture includes video-only file.
- [ ] Confirm fixture includes multi-audio-track file.
- [ ] Confirm fixture includes embedded subtitles.
- [ ] Confirm fixture includes sidecar SRT.
- [ ] Confirm fixture includes sidecar VTT.
- [ ] Confirm fixture includes sidecar ASS.
- [ ] Confirm fixture includes chapters.
- [ ] Confirm fixture includes rotation metadata.
- [ ] Confirm fixture includes long seek/range-request file.
- [ ] Confirm fixture includes HLS playlist.
- [ ] Confirm fixture includes DASH manifest.
- [ ] Confirm fixture includes MP3.
- [ ] Confirm fixture includes M4A/AAC.
- [ ] Confirm fixture includes FLAC.
- [ ] Confirm fixture includes WAV.
- [ ] Confirm fixture includes OGG/Vorbis.
- [ ] Confirm fixture includes Opus.
- [ ] Confirm fixture includes image files: JPG, PNG, BMP, TIFF, WebP.
- [ ] Confirm fixture includes animated GIF or animated WebP.
- [ ] Confirm fixture includes PDF.
- [ ] Confirm fixture includes Word/ODT/RTF style document.
- [ ] Confirm fixture includes spreadsheet.
- [ ] Confirm fixture includes presentation file.
- [ ] Confirm fixture includes EPUB.
- [ ] Confirm fixture includes TXT, CSV, Markdown, and JSON.
- [ ] Confirm fixture includes ZIP and tar archive.
- [ ] Confirm fixture includes zero-byte file.
- [ ] Confirm fixture includes no-extension file.
- [ ] Confirm fixture includes corrupt/truncated MP4.
- [ ] Confirm fixture includes deep nested folder.
- [ ] Confirm fixture includes pagination folder.
- [ ] Confirm fixture includes symlink test file.

### Build and Install Variants

- [ ] Desktop dev mode launches.
- [ ] Desktop packaged AppImage launches.
- [ ] Desktop packaged DEB installs and launches.
- [ ] Desktop packaged RPM installs and launches.
- [ ] Desktop app can be uninstalled without deleting unrelated files.
- [ ] Desktop app can be reinstalled over previous version.
- [ ] Desktop app starts after OS reboot.
- [ ] Android debug APK installs.
- [ ] Android release APK installs.
- [ ] Android install over previous APK preserves expected data.
- [ ] Android uninstall removes app data.
- [ ] Android clear storage resets onboarding.
- [ ] Android backup/restore behavior is acceptable or explicitly unsupported.
- [ ] App icons and names are correct on desktop launcher and Android launcher.
- [ ] Version name/code are correct in Android app info.
- [ ] Desktop package version is correct.
- [ ] App does not require unexpected admin/root permissions.

### Useful Existing Automated Checks

Run these before or after manual testing to catch basic regressions:

- [ ] `scripts/api-smoke-test.sh [BASE_URL] [PAIRING_CODE]` (needs updating for HTTPS first)
- [ ] `scripts/happy-path-e2e.sh [BASE_URL] [PAIRING_CODE]` (needs updating for HTTPS first)
- [ ] `maestro test mobile/android/maestro/00-onboarding-smoke.yaml`
- [ ] `maestro test --env PAIRING_CODE=... --env RECENT_SERVER=... mobile/android/maestro/01-pair-browse-play-clip.yaml`
- [ ] Desktop WebdriverIO specs in `desktop/tunnelwand-desktop/e2e/specs/`
- [ ] Desktop Rust unit tests pass.
- [ ] Android unit tests pass.
- [ ] Go backend tests pass.
- [ ] Android lint/build reports no release-blocking errors.
- [ ] Desktop frontend build reports no release-blocking errors.
- [ ] Review [`e2e-flow-catalog.md`](e2e-flow-catalog.md) and mark newly automated flows.

## P0 End-to-End Release Flow

These scenarios must pass before considering the build shippable.

- [ ] Launch desktop app on a clean profile.
- [ ] Start the desktop server.
- [ ] Add `test-media/` as a library folder.
- [ ] Scan the library.
- [ ] Generate a pairing QR/code from desktop.
- [ ] Launch Android app from a clean install.
- [ ] Complete onboarding.
- [ ] Pair Android using QR scan.
- [ ] Confirm pairing by hand with a wrong certificate fingerprint fails.
- [ ] Revoke the device and pair again using manual IP, pairing code and certificate fingerprint.
- [ ] Browse the Android library root.
- [ ] Open a nested folder.
- [ ] Open an MP4 video.
- [ ] Play, pause, seek, and resume playback.
- [ ] Rotate the Android device during playback.
- [ ] Leave player and reopen the same video.
- [ ] Confirm resume position is preserved.
- [ ] Add the video to favorites.
- [ ] Remove the video from favorites.
- [ ] Create a clip from the player.
- [ ] Confirm the clip appears in clip list/API.
- [ ] Create a Watch Together session.
- [ ] Join the session by code from another paired device or API client.
- [ ] Send a Watch Together message.
- [ ] Leave/end the Watch Together session.
- [ ] Revoke the Android device from desktop.
- [ ] Confirm the revoked device can no longer call protected APIs.
- [ ] Restart desktop while Android is open and confirm Android detects disconnect.
- [ ] Restart desktop again and confirm Android can reconnect.
- [ ] Kill Android app during playback and reopen it.
- [ ] Confirm app returns to expected screen after Android relaunch.
- [ ] Let phone lock during playback and unlock it.
- [ ] Confirm playback/session state remains acceptable.
- [ ] Turn WiFi off during library browse and confirm error state.
- [ ] Turn WiFi back on and retry successfully.
- [ ] Pair a second Android device or emulator.
- [ ] Browse library from both devices at the same time.
- [ ] Play different videos from two devices at the same time.
- [ ] Revoke only one device and confirm the other device stays paired.
- [ ] Revoke all devices and confirm both lose access.
- [ ] Restart desktop after pairing and confirm token/session behavior matches current design.
- [ ] Use a video path with spaces.
- [ ] Use a video path with unicode characters.
- [ ] Use a large video and seek near the end.
- [ ] Use corrupt video and confirm graceful failure.
- [ ] Create clip from a video with spaces in path.
- [ ] Check desktop notifications/audit log after key actions.
- [ ] Clear app data on Android and confirm onboarding starts again.
- [ ] Reset local app profile on desktop and confirm clean state.

## Platform Coverage Matrix

Run the P0 flow on every supported platform combination available for the release.

- [ ] Linux desktop plus Android real device.
- [ ] Linux desktop plus Android emulator.
- [ ] Windows desktop plus Android real device, if Windows build is in scope.
- [ ] Windows desktop plus Android emulator, if Windows build is in scope.
- [ ] macOS desktop plus Android real device, if macOS build is in scope.
- [ ] Desktop running on laptop WiFi.
- [ ] Desktop running on wired Ethernet with Android on WiFi.
- [ ] Desktop and Android connected through mobile hotspot.
- [ ] Desktop and Android on guest WiFi with client isolation disabled.
- [ ] Desktop and Android on guest WiFi with client isolation enabled; verify failure message.
- [ ] Android 8 or lowest supported API level.
- [ ] Android current stable version.
- [ ] Android small phone screen.
- [ ] Android large phone screen.
- [ ] Android tablet or foldable if supported.
- [ ] Dark mode.
- [ ] Light mode if exposed.
- [ ] System font size normal.
- [ ] System font size large.
- [ ] Battery saver enabled on Android.
- [ ] Desktop sleep disabled.
- [ ] Desktop sleep/wake during idle.
- [ ] Desktop sleep/wake during playback.

## Desktop App Scenarios

### First Launch, Auth, and Profile

- [ ] Fresh profile opens the expected auth or create account screen.
- [ ] Login form shows email and password inputs.
- [ ] Empty login submission shows a validation error.
- [ ] Invalid email shows a validation error.
- [ ] Short password shows a validation error.
- [ ] Create account form shows email, username, password, and confirm password.
- [ ] Empty create account submission shows validation.
- [ ] Password mismatch shows validation.
- [ ] Switch between login and create account views.
- [ ] Continue as guest opens confirmation dialog.
- [ ] Confirm guest mode reaches the desktop app shell.
- [ ] Cancel guest mode returns to account setup.
- [ ] Profile page shows account state.
- [ ] Guest profile hides account-only active sessions.
- [ ] Sign out returns to auth screen.
- [ ] Relaunch after guest login keeps or resets guest state according to design.
- [ ] Account email is truncated safely if long.
- [ ] Username with long value does not break layout.
- [ ] Create account with duplicate email shows API error if backend is connected.
- [ ] Backend unavailable during login shows clear error.
- [ ] Backend timeout during login shows clear error.
- [ ] Password field masks characters.
- [ ] Password field reveal/hide works if present.
- [ ] Pressing Enter submits expected form.
- [ ] Browser autofill/password manager does not break layout if applicable.
- [ ] Profile security link opens Settings.
- [ ] Profile sign-out clears account state.
- [ ] Profile sign-out does not delete local library unless intended.

### Desktop Install, Launch, and Persistence

- [ ] App launches from terminal.
- [ ] App launches from desktop menu.
- [ ] App launches by double-clicking packaged binary.
- [ ] App shows useful error if required system dependency is missing.
- [ ] App creates config directory on first launch.
- [ ] App creates data directory on first launch.
- [ ] App does not overwrite existing config unexpectedly.
- [ ] App keeps settings after restart.
- [ ] App keeps paired device records after restart if supported.
- [ ] App keeps library database after restart.
- [ ] App handles corrupt settings file gracefully.
- [ ] App handles missing data directory by recreating it.
- [ ] App handles read-only data directory with clear error.
- [ ] App handles app data path containing spaces.
- [ ] App handles app data path containing unicode characters.
- [ ] Multiple desktop app instances are prevented or handled safely.
- [ ] App quits cleanly from window close.
- [ ] App quits cleanly from app menu.
- [ ] App does not leave server running unexpectedly after quit.
- [ ] App recovers after forced kill.

### Navigation and Shell

- [ ] Sidebar shows Home, Library, Devices, Activity and Settings.
- [ ] Home opens `/`.
- [ ] Library tabs open `/library`, `/favorites`, `/history`, `/playlists`, `/watchtogether`, `/browser`.
- [ ] Devices tabs open `/pair`, `/chat`, `/fileshare`, `/downloads`.
- [ ] Activity tabs open `/auditlog`, `/notifications`, `/clips`.
- [ ] Settings tabs open `/settings` and `/profile`.
- [ ] Lock button appears when a PIN is set and locks the app.
- [ ] Direct navigation renders each route without crashing:
  `/auditlog`, `/browser`, `/chat`, `/clips`, `/downloads`, `/favorites`, `/fileshare`, `/history`, `/library`, `/notifications`, `/pair`, `/playlists`, `/profile`, `/search`, `/settings`, `/watchtogether`.
- [ ] App works at the minimum window width.
- [ ] Active nav state updates correctly after direct URL navigation.
- [ ] Browser back/forward works inside SvelteKit routes.
- [ ] Reload current route does not crash.
- [ ] Unknown route shows a safe fallback or error.
- [ ] Sidebar labels do not overflow.
- [ ] Page title updates per route.
- [ ] Loading states are visible before async data appears.
- [ ] Empty states are visually distinct from loading states.
- [ ] Error states include retry or recovery path where needed.
- [ ] Keyboard tab order reaches sidebar links.
- [ ] Focus visible state appears on keyboard navigation.
- [ ] Buttons cannot be double-clicked into duplicated destructive actions.
- [ ] Dialog escape key closes non-destructive dialogs.
- [ ] Modal focus is trapped when dialogs are open.

### Home and Server

- [ ] Home renders Recently played, and an empty state when nothing was played.
- [ ] Home without a video folder offers to add one.
- [ ] Turning sharing on starts the server; turning it off stops it.
- [ ] Home says phones can't play anything while the server is off.
- [ ] Starting on an occupied port shows a clear error.
- [ ] Invalid port input is rejected or corrected.
- [ ] Settings can find a free port.
- [ ] "Start when TunnelWand opens" starts the server on launch.
- [ ] Rapid start/stop clicks do not create duplicate server processes.
- [ ] Starting server without configured library still works.
- [ ] Starting server after changing port uses new port.
- [ ] Server binds to local network interface.
- [ ] `/health` is reachable from another machine and returns only `status` and `app`.
- [ ] A partial load failure on Home shows an error with Try again.

### Pairing and Devices

- [ ] Pair page generates a QR image.
- [ ] Pairing code is readable.
- [ ] Pairing code can be redeemed by Android.
- [ ] Pairing code cannot be reused.
- [ ] Expired pairing code fails.
- [ ] Invalid pairing code fails.
- [ ] Paired device appears in device list.
- [ ] Device metadata is shown when available.
- [ ] Remove one paired device.
- [ ] Revoke all devices.
- [ ] Protected API calls fail after revoke.
- [ ] Desktop restart invalidates old access tokens as expected.
- [ ] Refresh token behavior works for supported clients.
- [ ] QR code refreshes when generating a new code.
- [ ] Old QR code fails after new code replaces it if expected.
- [ ] Pairing code (8 characters, shown as `XXXX-XXXX`) matches Android validation and expires after 5 minutes.
- [ ] Pair screen shows the server address and certificate fingerprint.
- [ ] Pairing code is case-insensitive or case-sensitive according to design.
- [ ] Pairing code copy action works if present.
- [ ] Pairing code rate limiting prevents repeated brute-force attempts.
- [ ] Pairing from same Android device twice handles duplicate device identity.
- [ ] Pairing from two devices at nearly same time succeeds safely.
- [ ] Revoke device while it is browsing library.
- [ ] Revoke device while it is playing video.
- [ ] Revoke device while it is in Watch Together session.
- [ ] Device list handles long device name.
- [ ] Device list handles unknown manufacturer/model.
- [ ] Device last-seen timestamp updates.
- [ ] Removed device disappears after page refresh.
- [ ] Revoke all asks for confirmation if destructive UI exists.

### Settings and Security

- [ ] Load settings screen.
- [ ] Change server name and save.
- [ ] Change server port and save.
- [ ] Toggle auto-start server if present.
- [ ] Add a video folder.
- [ ] Remove a video folder.
- [ ] Add duplicate folder and confirm expected behavior.
- [ ] Add inaccessible folder and confirm graceful error.
- [ ] Set desktop PIN (6 digits) with optional profile name.
- [ ] Verify correct PIN succeeds.
- [ ] Verify wrong PIN fails.
- [ ] Profile name shows above the PIN on the unlock screen.
- [ ] Remove desktop PIN.
- [ ] Start mobile recovery challenge.
- [ ] Approve recovery from Android Settings.
- [ ] Complete desktop PIN reset using mobile approval.
- [ ] Complete desktop PIN reset using recovery key.
- [ ] Expired recovery challenge cannot be used.
- [ ] Reset local app profile.
- [ ] Reset app data.
- [ ] Settings save success is visible.
- [ ] Settings save failure is visible.
- [ ] Server name blank is rejected.
- [ ] Server name with long string is handled.
- [ ] Server name with unicode is handled.
- [ ] Port below valid range is rejected.
- [ ] Port above valid range is rejected.
- [ ] Port with non-numeric characters is rejected.
- [ ] Add folder through file picker if available.
- [ ] Cancel folder picker leaves state unchanged.
- [ ] Remove folder asks confirmation if destructive UI exists.
- [ ] Removing active library folder updates browse results.
- [ ] Desktop PIN blank/incomplete is rejected.
- [ ] Desktop PIN must be exactly 6 digits (non-digits and wrong length rejected).
- [ ] Desktop PIN confirmation mismatch is rejected.
- [ ] Legacy password hash upgrade works if old data exists.
- [ ] Recovery key is shown once or stored according to design.
- [ ] Recovery key wrong value fails.
- [ ] Recovery challenge list on Android excludes consumed challenge.
- [ ] Reset app data clears library, paired devices, settings, and auth as expected.
- [ ] Reset app data does not delete media files outside app data.
- [ ] Reset local profile does not delete configured media folders.

### Library, Browser, Search, and Thumbnails

- [ ] Add empty library folder and scan.
- [ ] Add populated library folder and scan.
- [ ] Rescan same folder without duplicate entries.
- [ ] Scan nested folders.
- [ ] Scan folder with unicode names.
- [ ] Scan folder with spaces and special characters.
- [ ] Scan corrupt media file without app crash.
- [ ] Browse root folder.
- [ ] Browse nested folder.
- [ ] Navigate back/up from nested folder.
- [ ] Browse folder with many files.
- [ ] Browse empty folder.
- [ ] Search by exact video name.
- [ ] Search by partial name.
- [ ] Search with no results.
- [ ] Search with special characters.
- [ ] Thumbnail renders for MP4 video.
- [ ] Thumbnail renders or falls back for HEVC/AV1/VP9.
- [ ] Thumbnail renders for image files.
- [ ] Thumbnail renders or falls back for audio files.
- [ ] Thumbnail renders or falls back for PDF/documents.
- [ ] Corrupt file thumbnail fails gracefully.
- [ ] Scan folder while server is running.
- [ ] Scan folder while Android is browsing.
- [ ] Scan folder while Android is playing a video.
- [ ] Scan can be cancelled if UI supports it.
- [ ] Scan progress/status is visible if UI supports it.
- [ ] Removing a file from disk and rescanning updates library.
- [ ] Renaming a file and rescanning updates library.
- [ ] Moving a file and rescanning updates library.
- [ ] Adding a new file and rescanning discovers it.
- [ ] Hidden files are included or excluded according to design.
- [ ] Symlink inside root is handled safely.
- [ ] Symlink escaping root is rejected or ignored.
- [ ] Deep path beyond normal length is handled.
- [ ] File with reserved/special URL characters streams correctly.
- [ ] Folder sorting works by name if supported.
- [ ] File sorting works by name/date/size/type if supported.
- [ ] Pagination or long-list virtualization works for many entries.
- [ ] Search is case-insensitive if expected.
- [ ] Search trims surrounding spaces.
- [ ] Search handles empty query.
- [ ] Search handles repeated rapid queries.
- [ ] Search results update after rescan.
- [ ] Thumbnail generation does not block browse response indefinitely.
- [ ] Thumbnail generation retries failed files on next scan if expected.
- [ ] Document thumbnail generation timeout does not stall full scan.
- [ ] Unsupported file types show generic icon.

### Desktop Media Features

- [ ] Open local video URL for a valid file.
- [ ] Missing file returns a clear error.
- [ ] External player list loads.
- [ ] Open with external player succeeds when a player exists.
- [ ] Open with external player failure is handled.
- [ ] Add favorite.
- [ ] Remove favorite.
- [ ] Clear favorites.
- [ ] Favorites persist after app restart.
- [ ] Record watch progress.
- [ ] Continue watching list updates.
- [ ] Delete one history entry.
- [ ] Clear history.
- [ ] History persists after app restart.
- [ ] Stream H.264 MP4.
- [ ] Stream MKV.
- [ ] Stream WebM.
- [ ] Stream MOV.
- [ ] Stream HEVC file.
- [ ] Stream AV1 file.
- [ ] Stream file with no audio.
- [ ] Stream file with multiple audio tracks.
- [ ] Stream file with sidecar subtitles.
- [ ] Stream file with embedded subtitles.
- [ ] Stream portrait video.
- [ ] Stream rotated-metadata video.
- [ ] Stream long file and seek repeatedly.
- [ ] Stream file path with spaces.
- [ ] Stream file path with unicode.
- [ ] Stream file path with special characters.
- [ ] Stream zero-byte file returns clear error.
- [ ] Stream corrupt file returns clear error.
- [ ] Favorite duplicate add is idempotent.
- [ ] Favorite remove of non-favorite is handled.
- [ ] History progress near start records correctly.
- [ ] History progress near end marks completed correctly.
- [ ] History progress with invalid duration is rejected or clamped.
- [ ] Continue watching excludes completed videos if expected.
- [ ] Private/no-history mode behavior is tested if implemented.

### Playlists

- [ ] Create playlist.
- [ ] Rename playlist.
- [ ] Delete playlist.
- [ ] Add video to playlist.
- [ ] Remove video from playlist.
- [ ] Reorder playlist items.
- [ ] Empty playlist state renders.
- [ ] Duplicate item behavior is correct.
- [ ] Create playlist with blank name is rejected.
- [ ] Create playlist with long name is handled.
- [ ] Create playlist with unicode name is handled.
- [ ] Rename playlist to blank is rejected.
- [ ] Delete playlist asks confirmation if UI exists.
- [ ] Delete playlist removes its items.
- [ ] Add missing video to playlist fails clearly.
- [ ] Reorder with one item is handled.
- [ ] Reorder with many items is handled.
- [ ] Playlist page persists after restart.

### Chat

- [ ] Chat page loads device list.
- [ ] Empty device list renders.
- [ ] Send message to a device.
- [ ] Message appears in conversation history.
- [ ] Long message displays correctly.
- [ ] Empty message is rejected.
- [ ] API failure shows an error without losing existing messages.
- [ ] Chat device list updates after new device pairs.
- [ ] Chat device list updates after device revoke.
- [ ] Message with leading/trailing spaces is trimmed or preserved as expected.
- [ ] Message with emoji/unicode is handled.
- [ ] Message with newline is handled.
- [ ] Message with very long word wraps.
- [ ] Message timestamp renders.
- [ ] Conversation empty state renders.
- [ ] Send while offline fails cleanly.
- [ ] Rapid sends preserve order.
- [ ] Refresh conversation after send shows message.

### File Share

- [ ] File Share page renders.
- [ ] Shared file list loads.
- [ ] Empty state renders.
- [ ] Share a file from desktop UI if supported.
- [ ] Remove shared file.
- [ ] Confirm what the page says about phones: there is no HTTP route, so phones cannot download shared files.
- [ ] Unsupported file share actions are clearly unavailable.
- [ ] Share small file.
- [ ] Share large file.
- [ ] Share file with spaces in name.
- [ ] Share file with unicode name.
- [ ] Share duplicate file name.
- [ ] Share file from inaccessible path shows error.
- [ ] Remove missing shared file handles error.
- [ ] Cancel share picker leaves state unchanged.
- [ ] Shared file list persists after restart if supported.

### Clips

- [ ] Clips page loads.
- [ ] Create clip with valid start/end.
- [ ] Create clip with crop region.
- [ ] Start time before zero is rejected or clamped.
- [ ] End before start is rejected.
- [ ] End beyond duration is rejected or clamped.
- [ ] Clip creation failure from `ffmpeg` is shown.
- [ ] Created clip appears in list.
- [ ] Delete clip.
- [ ] Deleted clip no longer appears.
- [ ] Create clip from MP4.
- [ ] Create clip from MKV.
- [ ] Create clip from WebM.
- [ ] Create clip from video with spaces in path.
- [ ] Create clip from unicode path.
- [ ] Create clip at start of video.
- [ ] Create clip near end of video.
- [ ] Create very short clip.
- [ ] Create longer clip.
- [ ] Create clip while another clip is running.
- [ ] Create clip when output directory is missing.
- [ ] Create clip when output directory is read-only.
- [ ] Delete missing clip handles error.
- [ ] Clip list persists after restart.
- [ ] Clip output file exists on disk.
- [ ] Cropped clip dimensions are correct.
- [ ] Crop outside video bounds is rejected or clamped.
- [ ] Clip title blank defaults correctly.
- [ ] Clip title with unicode works.

### Downloads

- [ ] Downloads page loads.
- [ ] Empty state renders.
- [ ] Existing downloads list renders.
- [ ] Delete download.
- [ ] Failed delete rolls back or shows error.
- [ ] Download statuses render: pending, downloading, completed, failed, paused.
- [ ] Download list refreshes after server update.
- [ ] Delete missing download handles error.
- [ ] Long file name wraps.
- [ ] Download progress percentage is correct.
- [ ] Download size formatting is correct.
- [ ] Empty filter result renders.
- [ ] Failed item shows failure reason if available.
- [ ] Completed item shows local path if available.
- [ ] Clearing downloads, if supported, asks confirmation.

### Watch Together

- [ ] Watch Together page loads.
- [ ] Empty sessions list renders.
- [ ] Create session.
- [ ] Invite code is shown.
- [ ] Join by valid invite code.
- [ ] Join by invalid invite code fails.
- [ ] Participant list updates.
- [ ] Leave session.
- [ ] End session.
- [ ] Host leaving promotes or ends according to current behavior.
- [ ] Session messages send and load.
- [ ] Empty session is removed.
- [ ] Create session without selected video uses default behavior or fails clearly.
- [ ] Create session for specific video.
- [ ] Invite code can be copied if UI supports it.
- [ ] Join code trims spaces.
- [ ] Join code handles lowercase/uppercase according to design.
- [ ] Second device sees session in list.
- [ ] Third device joins session.
- [ ] Participant disconnect updates list.
- [ ] Participant reconnect updates list.
- [ ] Playback state play/pause sync works if wired.
- [ ] Seek sync works if wired.
- [ ] Buffering state pauses/resumes according to design.
- [ ] Drift correction occurs if supported.
- [ ] Session chat long message wraps.
- [ ] Ending session removes it from all devices.
- [ ] Offline during active session shows recovery/error.

### Audit Log and Notifications

- [ ] Audit log page loads.
- [ ] Audit entries list renders.
- [ ] Audit empty state renders.
- [ ] Clear audit log (desktop only).
- [ ] Clear failure shows error.
- [ ] Notifications page loads.
- [ ] Notifications list renders.
- [ ] Mark all read.
- [ ] Clear notifications.
- [ ] Empty notifications state renders.
- [ ] Audit log records pairing.
- [ ] Audit log records revoke.
- [ ] Audit log records library or security events if supported.
- [ ] Audit list handles many entries.
- [ ] Audit pagination/filter parameters work if UI exposes them.
- [ ] Notification read state persists after refresh.
- [ ] Notification clear persists after refresh.
- [ ] Notification with long title wraps.
- [ ] Notification with long body wraps.
- [ ] Notification type icons render.
- [ ] Notification API failure shows error.

### Desktop Accessibility and Usability

- [ ] All icon-only buttons have accessible names or tooltips.
- [ ] Text contrast is readable in dark theme.
- [ ] Main actions are reachable by keyboard.
- [ ] Destructive actions have clear labels.
- [ ] Destructive actions ask confirmation where appropriate.
- [ ] Toasts/errors stay visible long enough to read.
- [ ] Error messages explain recovery step.
- [ ] Loading spinners do not run forever after failed calls.
- [ ] Long paths are truncated with access to full value if needed.
- [ ] Tables/lists are scrollable with keyboard and mouse.
- [ ] Window resizing does not overlap content.
- [ ] Minimum window size remains usable.

## Android App Scenarios

### Startup and Onboarding

- [ ] Fresh install shows Welcome.
- [ ] Get Started opens privacy/terms.
- [ ] Continue is blocked until required consent is selected.
- [ ] Permissions screen shows the storage step.
- [ ] Granting or denying on the permissions screen continues to the QR scanner without crashing.
- [ ] QR scanner screen opens camera.
- [ ] Manual entry screen opens from QR scanner.
- [ ] Successful pairing lands on Home.
- [ ] Relaunch after completed onboarding skips onboarding.
- [ ] Back button from privacy/terms returns to Welcome.
- [ ] Back button from permissions behaves correctly.
- [ ] Manual IP form state is retained after rotation.
- [ ] QR scanner handles camera permission denied.
- [ ] QR scanner handles camera permission denied permanently.
- [ ] QR scanner handles no camera device on emulator.
- [ ] QR scanner handles malformed QR payload.
- [ ] QR scanner handles a QR from an older desktop (no certificate fingerprint).
- [ ] QR scanner handles valid QR with unreachable host.
- [ ] QR scanner handles valid QR with expired code.
- [ ] Manual entry handles host with `http://` or `https://` prefix.
- [ ] Manual entry handles host without scheme.
- [ ] Manual entry handles host with trailing slash.
- [ ] Manual entry handles IPv4 address and hostname.
- [ ] Manual entry handles invalid port.
- [ ] Manual entry handles blank pairing code.
- [ ] Manual entry rejects a missing, short or wrong certificate fingerprint.
- [ ] Onboarding completion is persisted.
- [ ] Clearing Android app data resets onboarding.

### Android Install, Permissions, and OS Integration

- [ ] App launches from launcher icon.
- [ ] App launches after fresh install without crash.
- [ ] App launches after upgrade without crash.
- [ ] App icon and label are correct.
- [ ] Android app info shows correct version.
- [ ] Camera permission prompt appears only when needed.
- [ ] Notification permission prompt appears on Android 13+ if needed.
- [ ] Storage/media permission prompt behavior matches target Android version.
- [ ] Denied notification permission does not block core app flow.
- [ ] Denied storage/media permission does not crash library browsing.
- [ ] App works with system dark mode.
- [ ] App works with system light mode if theme supports it.
- [ ] App works with large display size.
- [ ] App works with large font size.
- [ ] App handles low battery mode.
- [ ] App handles background restriction/battery optimization.
- [ ] App handles no network at launch.
- [ ] App handles airplane mode at launch.
- [ ] App handles VPN enabled.
- [ ] App handles private DNS issues gracefully.

### Android Auth

Accounts are disabled (`ACCOUNTS_ENABLED = false`).

- [ ] No screen offers sign-in, account creation or Google sign-in.
- [ ] Settings › Account shows the device name and no Profile row.

### Connection and Server Management

- [ ] App routes to Connection Hub when no active server exists.
- [ ] App routes to Home when a paired server exists.
- [ ] An offline active server keeps the pairing; Home shows Offline with Retry and Pair again.
- [ ] QR pairing with valid QR succeeds.
- [ ] QR pairing with invalid QR shows error.
- [ ] Manual host without port defaults correctly.
- [ ] Manual host with port connects.
- [ ] Blank host shows validation/error.
- [ ] Invalid pairing code format shows validation/error.
- [ ] Expired code shows API error.
- [ ] Saved servers list renders.
- [ ] Set saved server as active.
- [ ] Offline saved server shows offline error.
- [ ] Rename saved server.
- [ ] Delete saved server.
- [ ] Disconnect active server.
- [ ] Add server path returns to connection flow.
- [ ] Nearby server scan does not crash and exits loading state.
- [ ] Connection Hub shows saved/recent servers.
- [ ] Connection Hub empty state is useful.
- [ ] Connect button disables during connection.
- [ ] Duplicate connect taps do not create duplicate server records.
- [ ] Active server is marked visually.
- [ ] Server options sheet opens.
- [ ] Server options sheet dismisses.
- [ ] Edit server name dialog opens.
- [ ] Edit server name blank is rejected.
- [ ] Edit server name long value is handled.
- [ ] Delete server confirmation opens.
- [ ] Delete server cancel keeps server.
- [ ] Delete server confirm removes server.
- [ ] Set default on unpaired server shows re-pair message.
- [ ] Health check timeout shows connection error.
- [ ] Retry from error screen retries flow.
- [ ] Connect different server from error screen returns to hub.
- [ ] Server record preserves refresh token/auth token across restart if expected.
- [ ] Token refresh after 401 updates stored token.
- [ ] Refresh failure emits session expired and navigates to Connection.
- [ ] Multiple saved servers can be switched.
- [ ] Server switch while browsing library refreshes data.
- [ ] Server switch while playing video stops or switches safely.

### Android Shell and Navigation

- [ ] Bottom nav shows Home, Library, Watch, Settings, More.
- [ ] Home tab opens Home.
- [ ] Library tab opens file browser.
- [ ] Watch tab opens Watch Together lobby.
- [ ] Settings tab opens Settings.
- [ ] More tab opens Downloads and Clips; Chat and Notifications rows are hidden.
- [ ] Back button behavior is correct from each top-level tab.
- [ ] Deep screens hide or keep bottom nav according to design.
- [ ] Device rotation keeps state on core screens.
- [ ] App background/foreground keeps session.
- [ ] Kill and relaunch restores expected destination.
- [ ] Bottom nav selected state is correct.
- [ ] Repeated taps on selected tab do not duplicate back stack unexpectedly.
- [ ] Back from deep Library path returns up one level.
- [ ] Back from Search returns to Library/Home.
- [ ] Back from Watch active session leaves or confirms according to design.
- [ ] Back from Settings subpage returns to Settings.
- [ ] Android system back from root screen exits or backgrounds according to design.
- [ ] Navigation animations do not cause flicker.
- [ ] Screen titles match active screen.
- [ ] Top app bar back icons work.
- [ ] Bottom nav labels do not clip on small screens.
- [ ] Landscape shell layout is usable.

### Home

- [ ] Home screen loads with active server.
- [ ] Recently played section renders.
- [ ] Favorites section renders.
- [ ] Downloads shortcut opens Downloads.
- [ ] Search shortcut opens Search.
- [ ] Messages and Notifications icons are hidden (feature flags off).
- [ ] Recently played item opens player at saved position.
- [ ] Favorite item opens player.
- [ ] Empty states render when there is no data.
- [ ] Home loading state renders.
- [ ] Home server error state renders.
- [ ] Home refresh retries failed data.
- [ ] Continue watching progress indicator is correct.
- [ ] Recent item with missing file handles error.
- [ ] Favorite item with missing file handles error.
- [ ] Downloads shortcut badge/count updates if present.
- [ ] Home handles long video titles.
- [ ] Home handles unicode video titles.

### Library and Search

- [ ] Library root loads.
- [ ] Pull/refresh or retry behavior works if present.
- [ ] Folder row opens nested folder.
- [ ] Video row opens player.
- [ ] Non-video file tap does not crash.
- [ ] Breadcrumb/back navigation works.
- [ ] Empty folder renders.
- [ ] Server error renders error state.
- [ ] Search screen opens.
- [ ] Search by video name returns matching item.
- [ ] Search no result renders empty state.
- [ ] Search history records query.
- [ ] Clear search history works.
- [ ] Search result video opens player.
- [ ] Search result folder opens file browser.
- [ ] Library loading spinner appears.
- [ ] Library retry works after offline error.
- [ ] Library handles no active server error.
- [ ] Library handles unauthorized error by routing to connection.
- [ ] Library displays file size correctly.
- [ ] Library displays file type correctly.
- [ ] Library displays modified date correctly.
- [ ] Library sorting chips/buttons work if present.
- [ ] Library handles very long folder name.
- [ ] Library handles very long file name.
- [ ] Library handles unicode file name.
- [ ] Library handles path with spaces.
- [ ] Library handles many entries without jank.
- [ ] Library scroll position survives rotation.
- [ ] Breadcrumb row handles deep path.
- [ ] Breadcrumb row truncates long segments.
- [ ] Search trims whitespace.
- [ ] Search ignores case if expected.
- [ ] Search handles special characters.
- [ ] Search handles very long query.
- [ ] Search rapid typing does not crash.
- [ ] Recent searches show newest first.
- [ ] Duplicate recent search is handled.
- [ ] Clear search history is persistent.
- [ ] Search while offline shows error.

### Player

- [ ] Player loads stream URL.
- [ ] Playback starts.
- [ ] Pause works.
- [ ] Resume works.
- [ ] Seek forward/back works.
- [ ] Scrub bar updates position.
- [ ] Player handles buffering state.
- [ ] Player handles network drop gracefully.
- [ ] Back exits player.
- [ ] End of video records completed history state.
- [ ] Resume position is sent to server/local DB.
- [ ] Favorite toggle works if present.
- [ ] Controls auto-hide and reappear on tap.
- [ ] Landscape orientation works.
- [ ] Long file names do not break layout.
- [ ] Player shows loading state before playback.
- [ ] Player shows error for missing stream.
- [ ] Player shows error for unauthorized stream.
- [ ] Player shows error for unsupported codec.
- [ ] Player plays H.264 MP4.
- [ ] Player attempts MKV playback.
- [ ] Player attempts WebM playback.
- [ ] Player attempts MOV playback.
- [ ] Player attempts HEVC playback.
- [ ] Player attempts AV1 playback.
- [ ] Player handles video-only file.
- [ ] Player handles audio-only route correctly or rejects gracefully.
- [ ] Player handles no-audio video.
- [ ] Player handles multiple audio tracks if UI supports selection.
- [ ] Player handles embedded subtitles if supported.
- [ ] Player handles sidecar subtitles if supported.
- [ ] Player handles portrait video.
- [ ] Player handles rotated video.
- [ ] Player handles long-duration video.
- [ ] Player handles repeated seek operations.
- [ ] Player handles seek before loaded.
- [ ] Player handles seeking to 0.
- [ ] Player handles seeking near end.
- [ ] Player handles network disconnect during playback.
- [ ] Player handles desktop server stopped during playback.
- [ ] Player handles token expiry during playback.
- [ ] Player records progress periodically.
- [ ] Player does not record progress when playback never starts.
- [ ] Player resumes after app background/foreground.
- [ ] Player releases resources after leaving.
- [ ] Player does not continue audio unexpectedly after leaving unless intended.
- [ ] Player controls have accessible labels.
- [ ] Player UI remains usable with large font.

### Player Subscreens

- [ ] Video info screen loads.
- [ ] Subtitles/audio screen loads.
- [ ] Playback settings screen loads.
- [ ] Chapters screen loads.
- [ ] Playlist queue screen loads.
- [ ] Equalizer screen loads.
- [ ] Sleep timer screen loads.
- [ ] Bookmarks screen loads.
- [ ] Share route does not crash if exposed.
- [ ] Back returns to player from each subscreen.
- [ ] Video info displays name/path/size/duration if available.
- [ ] Video info handles missing metadata.
- [ ] Subtitles screen handles no subtitles.
- [ ] Subtitles screen selects subtitle.
- [ ] Subtitles screen disables subtitle.
- [ ] Playback settings changes speed if supported.
- [ ] Playback settings changes quality if supported.
- [ ] Playback settings persists selected defaults if expected.
- [ ] Chapters screen handles no chapters.
- [ ] Chapters screen jumps to chapter.
- [ ] Queue screen handles empty queue.
- [ ] Equalizer screen toggles presets if supported.
- [ ] Sleep timer can be set.
- [ ] Sleep timer can be cancelled.
- [ ] Sleep timer expires and pauses/stops according to design.
- [ ] Bookmarks screen handles no bookmarks.
- [ ] Bookmark can be created if supported.
- [ ] Bookmark can be deleted if supported.
- [ ] Share screen placeholder is acceptable or hidden.

### Audio Player

- [ ] Audio file opens audio player.
- [ ] Play/pause works.
- [ ] Seek works.
- [ ] Background/foreground keeps playback state according to current behavior.
- [ ] Unsupported audio file shows error.
- [ ] MP3 plays.
- [ ] M4A/AAC plays.
- [ ] FLAC plays or fails gracefully if unsupported.
- [ ] WAV plays.
- [ ] OGG/Vorbis plays or fails gracefully if unsupported.
- [ ] Opus plays or fails gracefully if unsupported.
- [ ] Audio player handles embedded cover art.
- [ ] Audio player handles missing cover art.
- [ ] Audio player seek near end works.
- [ ] Audio player route from Library works.
- [ ] Audio player route from search works if supported.

### Clip Maker

- [ ] Open Clip Maker from player.
- [ ] Start/end controls render.
- [ ] Mark start works.
- [ ] Mark end works.
- [ ] Invalid end before start is prevented.
- [ ] Crop region can be set.
- [ ] Crop region can be cleared.
- [ ] Save with valid video reference succeeds.
- [ ] Save with missing video reference shows error.
- [ ] API failure shows error.
- [ ] Saved state displays clip ID or success message.
- [ ] Cancel/back returns to player.
- [ ] Start slider cannot pass end slider.
- [ ] End slider cannot pass duration.
- [ ] Start/end labels update while dragging.
- [ ] Save button disabled while saving.
- [ ] Duplicate save taps do not create duplicate clips.
- [ ] Crop UI handles small screen.
- [ ] Crop UI handles landscape.
- [ ] Crop UI handles zero-size crop prevention.
- [ ] Crop UI handles full-frame crop.
- [ ] Clip from path with spaces succeeds.
- [ ] Clip from unicode path succeeds.
- [ ] Clip from corrupt video fails cleanly.
- [ ] Clip save after network disconnect fails cleanly.
- [ ] Clip success survives rotation if still on screen.

### Favorites and History

- [ ] Favorites list loads.
- [ ] Empty favorites state renders.
- [ ] Favorite item opens player.
- [ ] Add favorite from player or API is reflected on Android.
- [ ] Remove favorite is reflected on Android.
- [ ] Recently played list loads.
- [ ] Continue watching item opens at saved position.
- [ ] Delete history entry if UI supports it.
- [ ] Favorites error state renders.
- [ ] Favorites refresh works.
- [ ] Favorites duplicate item is not shown twice.
- [ ] Favorites preserve scroll position after rotation.
- [ ] History falls back to local DB when server call fails.
- [ ] History syncs server progress when server returns.
- [ ] Completed video disappears from continue watching if expected.
- [ ] Removing favorite from one screen updates another screen after refresh.
- [ ] Favorite long titles wrap correctly.

### Downloads

Downloads are saved on the phone for offline playback.

- [ ] Downloads screen loads.
- [ ] Download from the Library file menu and from the player menu.
- [ ] Downloading the same video twice is de-duplicated.
- [ ] All, Downloading, Completed and Failed filters show the right items.
- [ ] Pause, resume and retry work.
- [ ] Cancel removes the download.
- [ ] Delete removes the item and its file.
- [ ] A completed download plays with the desktop off.
- [ ] Empty downloads state renders.
- [ ] Filter selected state is visible.
- [ ] Filter state survives rotation.
- [ ] Download item progress bar is accurate.
- [ ] Download item action buttons match status.
- [ ] Download location setting opens the folder picker; cancel keeps the previous folder.
- [ ] Long file names wrap.

### Notifications

Skip while `NOTIFICATIONS_ENABLED = false`; the screen is unreachable.

- [ ] Notifications screen loads.
- [ ] Notification list renders.
- [ ] Tap notification marks it read locally if supported.
- [ ] Mark all read calls server.
- [ ] Clear all removes notifications.
- [ ] Failed clear restores previous list or shows error.
- [ ] Empty notifications state renders.
- [ ] Notification types show correct icon/color.
- [ ] Read/unread visual state is clear.
- [ ] Mark all read disabled or harmless when list is empty.
- [ ] Clear all disabled or harmless when list is empty.
- [ ] Notification timestamp format is readable.
- [ ] Very long notification body wraps.
- [ ] Pull/refresh works if present.
- [ ] Notifications survive rotation.

### Chat

Skip while `CHAT_ENABLED = false`; the screen is unreachable.

- [ ] Chat list loads devices.
- [ ] Empty chat list renders.
- [ ] Open conversation.
- [ ] Existing messages render in order.
- [ ] Send non-empty message.
- [ ] Optimistic message appears immediately.
- [ ] Successful send replaces optimistic item with server item.
- [ ] Failed send removes optimistic item and shows error.
- [ ] Blank message is ignored.
- [ ] Long message wraps correctly.
- [ ] Chat list refreshes after pairing new device.
- [ ] Chat list handles offline device.
- [ ] Chat list unread count displays.
- [ ] Conversation contact name displays.
- [ ] Conversation handles empty history.
- [ ] Conversation handles many messages.
- [ ] Conversation scrolls to latest message after send.
- [ ] Conversation preserves draft through rotation.
- [ ] Conversation clears draft after successful send.
- [ ] Conversation restores draft after failed send.
- [ ] Message with emoji/unicode sends.
- [ ] Message with newline sends or is rejected according to design.
- [ ] Message input handles paste.
- [ ] Send button disabled when input blank.
- [ ] Offline send shows error.

### Watch Together

- [ ] Lobby loads active sessions.
- [ ] Lobby loads linked devices.
- [ ] Create session.
- [ ] App navigates to active session.
- [ ] Active session shows invite code.
- [ ] Active session shows participants.
- [ ] Join valid code.
- [ ] Blank code shows error.
- [ ] Invalid code shows error.
- [ ] Send session message.
- [ ] Messages refresh after polling interval.
- [ ] Leave session returns to lobby or prior screen.
- [ ] Offline server shows error.
- [ ] Active session refreshes participant list.
- [ ] Active session handles deleted/ended session.
- [ ] Active session handles invalid session ID route.
- [ ] Session code input auto-capitalizes or accepts lowercase as expected.
- [ ] Session code input trims spaces.
- [ ] Create session disabled while loading.
- [ ] Join session disabled while loading.
- [ ] Linked devices list empty state renders.
- [ ] Linked devices online/offline state renders.
- [ ] Session message draft survives rotation.
- [ ] Session message failure restores draft.
- [ ] Leave session cancels message polling.
- [ ] Returning to lobby after leave refreshes sessions.

### Audit Log

- [ ] Audit log screen loads from Settings and shows only this phone's entries.
- [ ] Entries render.
- [ ] Empty state renders.
- [ ] Pull/refresh or refresh button works if present.
- [ ] Audit row shows event type.
- [ ] Audit row shows action.
- [ ] Audit row shows severity.
- [ ] Audit row shows detail.
- [ ] Audit row shows device name when available.
- [ ] Audit row shows timestamp.
- [ ] Long detail wraps.
- [ ] Audit log survives rotation.

### Settings

- [ ] Settings screen loads.
- [ ] Device name can be changed and the desktop shows the new name.
- [ ] Download location row opens the folder picker.
- [ ] Desktop recovery approvals refreshes pending challenges.
- [ ] Approving recovery challenge succeeds.
- [ ] Failed recovery approval shows error.
- [ ] Audit log row opens the audit log.
- [ ] My Clips row opens the clips list.
- [ ] Storage Management opens Storage screen.
- [ ] Clear Cache updates cache state.
- [ ] About screen opens and shows the app version.
- [ ] Privacy policy, Terms and Licenses rows open the tunnelwand.com pages.
- [ ] Feedback screen opens an email to support.
- [ ] Rate app row behaves correctly.
- [ ] Storage screen shows used/free space.
- [ ] Settings screen survives rotation.
- [ ] Settings screen handles no active server for recovery approvals.

### Android Accessibility and Layout

- [ ] All tappable controls meet minimum touch target size.
- [ ] Icon-only controls have content descriptions.
- [ ] TalkBack can read primary screens.
- [ ] TalkBack reading order is logical.
- [ ] Text does not overlap at large font size.
- [ ] Bottom nav labels do not truncate badly.
- [ ] Buttons do not clip text.
- [ ] Error messages are visible to screen readers.
- [ ] Progress indicators include useful context where possible.
- [ ] Color alone is not the only indicator for critical states.
- [ ] Loading states do not trap focus.
- [ ] Dialog focus order is logical.
- [ ] Android system back works from dialogs.
- [ ] Landscape orientation does not hide key actions.
- [ ] Small screen layout keeps primary actions reachable.

## Desktop HTTP API Scenarios

### Auth and Authorization

- [ ] `GET /health` succeeds without auth.
- [ ] `POST /api/v1/auth/pair` succeeds with fresh pairing code.
- [ ] Pair response contains access token.
- [ ] Pair response contains refresh token when supported.
- [ ] Protected endpoint without token returns unauthorized.
- [ ] Protected endpoint with malformed token returns unauthorized.
- [ ] Protected endpoint with revoked token returns unauthorized.
- [ ] `POST /api/v1/auth/refresh` works with valid refresh token.
- [ ] Refresh with invalid token fails.
- [ ] `POST /api/v1/auth/revoke` revokes current device.
- [ ] Pair request with missing body fails.
- [ ] Pair request with invalid JSON fails.
- [ ] Pair request with missing `pairing_code` fails.
- [ ] Pair request with blank `pairing_code` fails.
- [ ] Pair request with wrong code fails.
- [ ] Pair request with expired code fails.
- [ ] Pair request with reused code fails.
- [ ] Pair request with very long device name is sanitized.
- [ ] Pair request with HTML/script in device name is sanitized.
- [ ] Pair request with manufacturer/model metadata succeeds.
- [ ] Pair request without optional metadata succeeds.
- [ ] Revoke without token fails.
- [ ] Revoke twice is handled safely.
- [ ] Refresh after revoke fails.
- [ ] Access token after revoke fails.
- [ ] Token with wrong signature fails.
- [ ] Token with wrong scheme fails.
- [ ] `Authorization: Bearer` with empty token fails.
- [ ] Lowercase `bearer` behavior is known and acceptable.
- [ ] Expired access token fails or refreshes according to client behavior.

### Media and Library API

- [ ] `GET /api/v1/browse` (empty path) returns the library root; `path=/` is refused (403).
- [ ] Browse nested path returns entries.
- [ ] Browse invalid path returns error.
- [ ] Browse path traversal attempt is rejected.
- [ ] `GET /api/v1/videos` returns the indexed library.
- [ ] `GET /api/v1/videos/search?q=` returns matches.
- [ ] `GET /api/v1/videos/:id` returns metadata.
- [ ] `GET /api/v1/video/*path` streams video.
- [ ] Video endpoint supports byte range seek.
- [ ] Video endpoint rejects path traversal.
- [ ] Video endpoint handles missing file.
- [ ] Video endpoint handles unicode path.
- [ ] Thumbnail endpoint returns image or graceful failure.
- [ ] Browse with no `path` query uses default root.
- [ ] Browse with `root` query selects expected root.
- [ ] Browse with unknown root fails safely.
- [ ] Browse with URL-encoded spaces works.
- [ ] Browse with URL-encoded unicode works.
- [ ] Browse with double slashes is normalized or rejected.
- [ ] Browse with null-byte encoded path is rejected.
- [ ] Browse with extremely long path is rejected or handled safely.
- [ ] Video `GET` without Range returns 200 or expected streaming status.
- [ ] Video `GET` with valid Range returns 206.
- [ ] Video `GET` with invalid Range returns expected error.
- [ ] Video `HEAD` behavior is known and acceptable.
- [ ] Video response content type is correct or acceptable.
- [ ] Video response content length/range headers are correct.
- [ ] Concurrent video streams work.
- [ ] Aborted video stream does not leak server state.
- [ ] Thumbnail with missing path returns error.
- [ ] Thumbnail for unsupported file returns fallback or error.
- [ ] Thumbnail path traversal is rejected.

### Favorites, History, and Playback

- [ ] `GET /api/v1/favorites` returns list.
- [ ] `POST /api/v1/favorites?path=...` adds favorite.
- [ ] `GET /api/v1/favorites/status?path=...` returns true.
- [ ] `DELETE /api/v1/favorites?path=...` removes favorite.
- [ ] `GET /api/v1/history` returns list.
- [ ] `GET /api/v1/history/recent` returns recent list.
- [ ] `GET /api/v1/history/continue` returns continue list.
- [ ] `POST /api/v1/history/progress` records progress.
- [ ] `DELETE /api/v1/history/:id` deletes entry.
- [ ] Favorite add with missing path fails.
- [ ] Favorite add with blank path fails.
- [ ] Favorite add with missing file fails or records according to design.
- [ ] Favorite add duplicate is idempotent.
- [ ] Favorite remove missing path fails.
- [ ] Favorite remove non-favorite is handled.
- [ ] Favorite status for non-favorite returns false.
- [ ] Favorite status for missing path returns false or error consistently.
- [ ] History progress with missing body fails.
- [ ] History progress with invalid JSON fails.
- [ ] History progress with blank path fails.
- [ ] History progress with negative position fails or clamps.
- [ ] History progress with negative duration fails or clamps.
- [ ] History progress with position greater than duration fails or clamps.
- [ ] History progress completion flag is persisted.
- [ ] Delete history with invalid ID fails.
- [ ] Delete history with missing ID fails.
- [ ] Recent history order is newest first.

### v1 Feature APIs

- [ ] `GET /api/v1/auditlog` returns list.
- [ ] `DELETE /api/v1/auditlog` is refused (clearing is desktop-only).
- [ ] `GET /api/v1/auditlog` returns only the calling device's entries.
- [ ] `GET /api/v1/notifications` returns list.
- [ ] `POST /api/v1/notifications/read` marks read.
- [ ] `DELETE /api/v1/notifications` clears notifications.
- [ ] `GET /api/v1/downloads` returns list.
- [ ] `DELETE /api/v1/downloads/:id` deletes item.
- [ ] `GET /api/v1/clips` returns clips.
- [ ] `POST /api/v1/clips` creates clip.
- [ ] `DELETE /api/v1/clips/:id` deletes clip.
- [ ] `GET /api/v1/chat/devices` returns devices.
- [ ] `GET /api/v1/chat/messages?device_id=...` returns messages.
- [ ] `POST /api/v1/chat/send` sends message.
- [ ] Audit log limit parameter works.
- [ ] Audit log offset parameter works.
- [ ] Audit log invalid limit fails or defaults safely.
- [ ] Notifications read endpoint with empty list succeeds.
- [ ] Notifications clear twice succeeds or fails consistently.
- [ ] Downloads status filter works if implemented.
- [ ] Delete download invalid ID fails.
- [ ] Delete download missing ID fails.
- [ ] Clips create missing body fails.
- [ ] Clips create invalid JSON fails.
- [ ] Clips create missing video path/video ID fails.
- [ ] Clips create negative start fails.
- [ ] Clips create end before start fails.
- [ ] Clips create invalid crop fails.
- [ ] Clips delete invalid ID fails.
- [ ] Chat devices list reflects paired device.
- [ ] Chat messages missing `device_id` fails.
- [ ] Chat messages unknown device returns empty or error consistently.
- [ ] Chat send missing content fails.
- [ ] Chat send blank content fails.
- [ ] Chat send long content works or fails with clear limit.

### Watch Together API

- [ ] `GET /api/v1/syncplay/sessions` returns sessions.
- [ ] `POST /api/v1/syncplay/sessions` creates session.
- [ ] `GET /api/v1/syncplay/sessions/:id` returns session.
- [ ] `POST /api/v1/syncplay/join` joins by code.
- [ ] `POST /api/v1/syncplay/sessions/:id/leave` leaves session.
- [ ] `GET /api/v1/syncplay/devices` returns linked devices.
- [ ] `GET /api/v1/syncplay/sessions/:id/messages` returns messages.
- [ ] `POST /api/v1/syncplay/sessions/:id/messages` sends message.
- [ ] Create session missing body fails or uses defaults consistently.
- [ ] Create session with video path succeeds.
- [ ] Create session with invalid video path fails or uses generic session consistently.
- [ ] Get session unknown ID returns not found.
- [ ] Join session missing code fails.
- [ ] Join session blank code fails.
- [ ] Join session invalid code fails.
- [ ] Leave session unknown ID fails or succeeds idempotently.
- [ ] Leave session twice is safe.
- [ ] Messages unknown session returns error.
- [ ] Send blank session message fails.
- [ ] Send long session message works or fails with clear limit.
- [ ] Multiple clients join same session.
- [ ] Session list removes ended/empty session.

### Security and Edge Cases

- [ ] CORS preflight succeeds for allowed app requests.
- [ ] Unsupported methods return expected status.
- [ ] Large request bodies are handled safely.
- [ ] Invalid JSON returns clear error.
- [ ] Symlink inside library that points outside root is rejected or handled safely.
- [ ] Corrupt media does not crash streaming, thumbnails, or clips.
- [ ] Multiple paired devices can call APIs concurrently.
- [ ] Concurrent clip requests do not corrupt state.
- [ ] Path traversal using `../` is rejected.
- [ ] Path traversal using encoded `%2e%2e` is rejected.
- [ ] Path traversal using mixed separators is rejected.
- [ ] Absolute path outside library is rejected.
- [ ] Symlink outside library is rejected or ignored.
- [ ] Request with `X-Forwarded-For` does not bypass rate/auth behavior.
- [ ] CORS does not expose credentials beyond intended behavior.
- [ ] Protected endpoints include no sensitive data in error body.
- [ ] Server handles slow client download.
- [ ] Server handles client disconnect mid-response.
- [ ] Server handles many quick health checks.
- [ ] Server handles many invalid pairing attempts.
- [ ] Server process remains alive after malformed requests.
- [ ] Database lock/contention is handled under concurrent requests.
- [ ] API responses use stable JSON shape.
- [ ] Timestamps are valid ISO or documented format.
- [ ] IDs are stable type and format.

## Go Account Backend Scenarios

- [ ] Start backend dependencies with `docker compose up -d postgres`.
- [ ] Start Go backend with `go run ./cmd`.
- [ ] Verification email arrives and its link verifies the address (Mailpit locally).
- [ ] Forgot-password email arrives; the link sets a new password and signs out other devices.
- [ ] For an account with Google, the reset email and page warn that Google sign-in is removed; Profile > Connect Google adds it back.
- [ ] Desktop Profile stays linked past the 15-minute access token, and Unlink removes the session.
- [ ] Deleting the account needs the password and signs out every device.
- [ ] `GET /health` succeeds.
- [ ] `GET /ping` succeeds.
- [ ] Signup with valid email/username/password succeeds.
- [ ] Duplicate signup fails cleanly.
- [ ] Signup with invalid email fails.
- [ ] Signup with short password fails.
- [ ] Login with valid credentials succeeds.
- [ ] Login with wrong password fails.
- [ ] Login with unknown email fails.
- [ ] `GET /api/v1/me` succeeds with valid token.
- [ ] `GET /api/v1/me` fails without token.
- [ ] Backend handles database unavailable state cleanly.
- [ ] Signup missing body fails.
- [ ] Signup invalid JSON fails.
- [ ] Signup missing email fails.
- [ ] Signup missing username fails.
- [ ] Signup missing password fails.
- [ ] Signup with email uppercase normalizes or stores consistently.
- [ ] Signup with username too short fails.
- [ ] Signup with duplicate username fails if uniqueness is required.
- [ ] Signup returns token.
- [ ] Signup response omits password/hash.
- [ ] Login missing body fails.
- [ ] Login invalid JSON fails.
- [ ] Login missing email fails.
- [ ] Login missing password fails.
- [ ] Login response returns token.
- [ ] Login response omits password/hash.
- [ ] `/api/v1/me` with malformed token fails.
- [ ] `/api/v1/me` with expired token fails.
- [ ] `/api/v1/me` response omits sensitive fields.
- [ ] Health reports degraded/unhealthy when DB is stopped.
- [ ] Service starts with required environment variables.
- [ ] Service fails clearly when required config is missing.
- [ ] CORS behavior is acceptable for Android/desktop auth calls.
- [ ] Passwords are not logged.
- [ ] Tokens are not logged.
- [ ] Rate limiting or repeated login failure behavior is acceptable.

## Marketing Site Scenarios

- [ ] Static site loads from `web/tunnelwand.com/frontend/index.html`.
- [ ] Site works through a static HTTP server.
- [ ] Desktop layout renders correctly.
- [ ] Mobile layout renders correctly.
- [ ] Navigation links work.
- [ ] Primary calls to action work or point to intended targets.
- [ ] Images/assets load.
- [ ] No console errors on page load.
- [ ] Basic SEO metadata is present.
- [ ] Keyboard navigation reaches interactive elements.
- [ ] Page title is correct.
- [ ] Meta description is present.
- [ ] Open Graph tags are present if expected.
- [ ] Favicon loads.
- [ ] Header/nav renders on desktop.
- [ ] Header/nav renders on mobile.
- [ ] Mobile menu opens and closes if present.
- [ ] Primary CTA target is correct.
- [ ] Secondary CTA target is correct.
- [ ] Download links point to expected release targets or placeholders.
- [ ] External links open expected destination.
- [ ] Broken image check passes.
- [ ] Broken link check passes.
- [ ] Page works with JavaScript disabled if intended.
- [ ] Page has no horizontal overflow on mobile.
- [ ] Page supports keyboard tab order.
- [ ] Focus outlines are visible.
- [ ] Text contrast is acceptable.
- [ ] Lighthouse accessibility has no release-blocking issue.
- [ ] Lighthouse SEO has no release-blocking issue.
- [ ] Page loads acceptably on slow network.
- [ ] 404 behavior is acceptable for unknown static routes.

## Network, Lifecycle, and Compatibility

- [ ] Android and desktop work on the same WiFi network.
- [ ] Android handles desktop server restart.
- [ ] Android handles WiFi disconnect/reconnect.
- [ ] Android handles switching between WiFi and mobile data.
- [ ] Android token expiry routes user back to connection flow.
- [ ] Multiple Android devices can pair to one desktop.
- [ ] Two paired devices can browse simultaneously.
- [ ] Two paired devices can play different videos simultaneously.
- [ ] App handles low storage conditions for downloads/clips.
- [ ] App handles Android process death and relaunch.
- [ ] App handles desktop app restart.
- [ ] App handles system sleep/wake on desktop.
- [ ] Android handles desktop IP address change.
- [ ] Android handles desktop port change.
- [ ] Android handles DNS/hostname failure if hostname is used.
- [ ] Android handles captive portal/no real internet while LAN still works.
- [ ] Android handles router client isolation by showing clear error.
- [ ] Android handles slow 3G/poor WiFi simulation.
- [ ] Android handles high-latency network.
- [ ] Android handles packet loss.
- [ ] Desktop handles network interface disabled/enabled.
- [ ] Desktop handles Ethernet to WiFi switch.
- [ ] Desktop handles VPN enabled.
- [ ] Desktop handles firewall block with useful troubleshooting path.
- [ ] Pairing works after Android device clock is wrong or fails clearly.
- [ ] Pairing works after desktop clock is wrong or fails clearly.
- [ ] Multiple devices creating sessions concurrently is safe.
- [ ] Multiple devices sending chat concurrently is safe.
- [ ] Multiple devices adding/removing same favorite is safe.
- [ ] Large library browse remains responsive.
- [ ] Long playback session for at least 30 minutes is stable.
- [ ] Long idle session for at least 30 minutes is stable.
- [ ] Overnight idle server remains healthy if practical.

## Performance, Stability, and Resource Use

- [ ] Desktop app cold start time is acceptable.
- [ ] Desktop server start time is acceptable.
- [ ] Android cold start time is acceptable.
- [ ] Library scan time for `test-media/` is acceptable.
- [ ] Library browse response time is acceptable.
- [ ] Search response time is acceptable.
- [ ] Thumbnail generation does not freeze desktop UI.
- [ ] Android scrolling in large library is smooth.
- [ ] Android playback starts within acceptable time.
- [ ] Seeking starts playback again within acceptable time.
- [ ] Clip creation for short clip completes within acceptable time.
- [ ] Desktop memory does not grow unbounded during library scan.
- [ ] Desktop memory does not grow unbounded during repeated video streams.
- [ ] Android memory does not grow unbounded after opening/closing player repeatedly.
- [ ] Android app does not ANR during playback.
- [ ] Android app does not ANR during library browse.
- [ ] CPU usage during idle is low.
- [ ] Network usage stops after playback stops.
- [ ] Temporary files from clips are cleaned or documented.
- [ ] Logs do not grow without bound during normal use.
- [ ] Repeating P0 happy path 5 times does not degrade behavior.

## Data Persistence and Cleanup

- [ ] Desktop settings persist after restart.
- [ ] Desktop paired devices persist after restart if expected.
- [ ] Desktop library persists after restart.
- [ ] Desktop favorites persist after restart.
- [ ] Desktop history persists after restart.
- [ ] Desktop playlists persist after restart.
- [ ] Desktop clips persist after restart.
- [ ] Android saved servers persist after app restart.
- [ ] Android saved servers persist after device reboot.
- [ ] Android onboarding state persists after app restart.
- [ ] Android settings persist after app restart.
- [ ] Android search history persists after app restart.
- [ ] Android local watch history persists when server unavailable.
- [ ] Clear Android app data removes saved servers and onboarding state.
- [ ] Desktop reset app data removes local database and pairing data.
- [ ] Desktop reset app data does not delete original media files.
- [ ] Android uninstall removes app data.
- [ ] Desktop uninstall behavior is documented.
- [ ] Generated clips are located in expected data directory.
- [ ] Removing library folder does not delete original files.

## Error Message Quality

- [ ] No error shows raw Rust panic/backtrace to end user.
- [ ] No error shows raw SQL error unless useful for developer build.
- [ ] No error exposes token/secret.
- [ ] Pairing errors explain whether code is invalid, expired, or network failed.
- [ ] Offline server error suggests checking desktop app/network.
- [ ] Permission denied error suggests granting permission.
- [ ] Unsupported media error identifies unsupported playback.
- [ ] Missing `ffmpeg` error is actionable.
- [ ] Clip failure includes enough detail to debug.
- [ ] Backend auth failure distinguishes invalid credentials from network failure where possible.
- [ ] Retry buttons work after transient failures.
- [ ] Error banners/toasts can be dismissed.
- [ ] Repeated errors do not stack indefinitely.

## Out of Scope or Expected Limited Behavior

Do not mark these as release blockers unless the scope changes:

- [ ] Chromecast is deferred.
- [ ] Transcode has been removed.
- [ ] Playlists and File Share are desktop-only.
- [ ] Android accounts, device chat and notifications are switched off.
- [ ] Desktop player remote is deferred.
- [ ] Screencast and remote desktop are future `tunnelwand-cast` work.
- [ ] Terminal is not part of the product.
- [ ] App launcher is not part of v1.
- [ ] Import jobs have been removed.
- [ ] Apple, GitHub and Facebook sign-in are not available.
- [ ] Media remote/MPRIS behavior is not a v1 release requirement.
- [ ] Plugin system, clipboard sync, SMS relay, gamepad passthrough, phone-as-webcam, and TWTP are future/unscoped.
