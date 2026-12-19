# Tivaro Home 1.3.2

Android TV launcher for Android 8.0 and newer. Install over an earlier signed release to retain settings. An old debug build requires uninstalling first, which clears preferences. Some Shield firmware versions restrict the default Home app. Keep the system launcher installed.

## Using Home

- Press Back to return one level in Settings. The parent list keeps your selected row.

- Select the hero and press Left or Right to browse Jellyfin. Select again to resume. Ratings and estimated finish times depend on server metadata. The carousel pauses while focused.
- In Favourite apps, use + to pin apps or shortcuts. Hold Select to open, move or remove a pin.
- In Settings → Visible rows, choose a row to move it up, down or to the top, or to hide or show it. Empty feeds are skipped.
- In Settings → Favourite teams, choose any available league to load its roster. My teams shows local and player favourites. Teams marked Tivaro are managed in the player. Roster coverage and match data depend on each sports provider.
- Select the account circle for Google sign-in or the device account chooser. A photo appears when Google or the matching player account provides one. With the companion installed, Sign in with Google uses the registered player client. Choose device account supplies a name only. Google sign-in without the companion requires an Android OAuth registration for the Home package and signing certificate.

## Shield Home button

Choose Home app opens Android Home settings when Tivaro is already selected. If the Accessibility shortcut is unavailable, open Device Preferences → Accessibility from system settings. If Android Home selection is ignored, go to Settings → Default launcher → Shield Home button fallback, open Accessibility settings and enable Tivaro Home button. This optional service reacts to stock launcher window changes. It cannot read the screen or intercept keys. It leaves the stock launcher installed. A brief flash of the stock launcher is possible. Turn the service off in Accessibility to revert. Some firmware restricts accessibility for sideloaded apps.

## Fixtures

League and favourite team cards appear in kickoff order, earliest first, with undated cards last. Live games take priority when choosing which fixture to show for a club. A completed result remains for 12 hours after the reported finish or an observed transition to full time. If neither is available, Home estimates the finish at two hours after kickoff. League rows refresh from competition schedules. Favourite clubs use the earliest upcoming game across available competitions. The football feed uses ESPN's combined soccer schedule. Coverage varies by competition and feed availability.

## Player integration

Use the separate Tivaro 1.1.103-home3 build on the same TV. It shares visible favourite channels from selected live playlists without requiring the preview-channel switch. The signed companion provides current guide entries, leagues, rosters, club badges, favourite teams and Jellyfin settings. The public stock player only offers Android TV preview channels. Local settings remain available without the companion.

Both apps check package signatures. Parental lock blocks the companion feed. The selected Google account is matched against the signed-in player when it reports an email. Home reads settings from the local player, including data already synced by that player. Home does not independently download cloud backups.

If no manual session or explicit disconnect was saved, Home uses a shared Jellyfin session in memory. Settings → Jellyfin can disconnect or connect manually. Standalone discovery uses UDP 7359. Prefer HTTPS. Passwords are not stored. Manual session tokens stay in app-private preferences. Choose Use Tivaro session in Settings → Jellyfin to open the actual player for shared titles. Press Up during standalone playback for audio and subtitle options. Media3 negotiates a source, retries incompatible direct play with HLS when available and reports playback position. Transcoding requires server support and permission.

## Builds and releases

Use Gradle 8.9, JDK 17 or 21, SDK 35 and Android Build Tools 35.0.0. Run gradle assembleRelease and sign the unsigned APK with the existing release key kept outside this repository. The signed release must have a higher versionCode than the previous version.

The release workflow publishes a pre-signed TivaroHome.apk and update.json from a release-assets/vX.Y.Z branch with release-notes.md. The manifest includes versionName, versionCode, sha256, apkUrl and releaseNotes. Automatic checks are on by default. Home checks when opened or resumed and while visible, once every 24 hours after a successful check. Failed checks retry after 15 minutes while active. Use Settings → Updates to check immediately or turn off daily checks. The prompt offers Later or Download and install. Android requires installation consent.

The Java probes in tests cover fixture selection, Jellyfin LAN discovery and playback URL handling. Device checks still needed include D-pad focus, profile images, account matching, stream decoding and playback progress.
