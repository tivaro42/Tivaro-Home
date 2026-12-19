# Tivaro Home 1.2.0

Android TV launcher for Android 8.0 and newer. Install over an earlier signed release to retain settings. An old debug build requires uninstalling first, which clears preferences. Some Shield firmware versions restrict the default Home app. Keep the system launcher installed.

## Using Home

- Select the hero and press Left or Right to browse Jellyfin. Select again to resume. Ratings and estimated finish times depend on server metadata. The carousel pauses while focused.
- In Favourite apps, use + to pin apps or shortcuts. Hold Select to open, move or remove a pin.
- In Settings → Visible rows, choose a row to move it up, down or to the top, or to hide or show it. Empty feeds are skipped.
- In Settings → Favourite teams, choose any available league to load its roster. My teams shows local and player favourites. Teams marked Tivaro are managed in the player. Roster coverage and match data depend on each sports provider.
- Select the account circle for Google sign-in or the device account chooser. A photo appears when Google or the matching player account provides one. The Android OAuth client for direct sign-in needs package tv.tivaro.home and the SHA-1 of the installed signing certificate registered with Google. The device account picker supplies an account name only.

## Player integration

Use the separate Tivaro 1.1.103-home2 build on the same TV. It shares visible favourite channels from selected live playlists without requiring the preview-channel switch. The signed companion provides current guide entries, leagues, rosters, club badges, favourite teams and Jellyfin settings. The public stock player only offers Android TV preview channels. Local settings remain available without the companion.

Both apps check package signatures. Parental lock blocks the companion feed. The selected Google account is matched against the signed-in player when it reports an email. Home reads settings from the local player, including data already synced by that player. Home does not independently download cloud backups.

If no manual session or explicit disconnect was saved, Home uses a shared Jellyfin session in memory. Settings → Jellyfin can disconnect or connect manually. Standalone discovery uses UDP 7359. Prefer HTTPS. Passwords are not stored. Manual session tokens stay in app-private preferences. Media3 negotiates a source, retries incompatible direct play with HLS when available and reports playback position. Transcoding requires server support and permission.

## Builds and releases

Use Gradle 8.9, JDK 17 or 21, SDK 35 and Android Build Tools 35.0.0. Run gradle assembleRelease and sign the unsigned APK with the existing release key kept outside this repository. The signed release must have a higher versionCode than the previous version.

The release workflow publishes a pre-signed TivaroHome.apk and update.json from a release-assets/vX.Y.Z branch with release-notes.md. The manifest includes versionName, versionCode, sha256, apkUrl and releaseNotes. The app checks the latest GitHub release on resume at most once a day or manually in Settings → Updates. Android requires installation consent.

The Java probes in tests exercise Jellyfin LAN discovery and playback URL handling. Device checks still needed include D-pad focus, profile images, account matching, stream decoding and playback progress.
