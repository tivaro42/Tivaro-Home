# Tivaro Home 1.1.0

Independent Android TV launcher for Android 8.0 and newer. Verified at build and packaging level only. Uninstall the earlier debug APK before installing this signed release. This clears preferences.

## Try on a Shield

Sideload TivaroHome.apk and open Tivaro Home from Apps. With ADB connected you can use:

    adb install TivaroHome.apk
    adb shell am start -n tv.tivaro.home/.Home

The first launch offers to open Android’s Home chooser. You can retry from Settings → Default launcher. Some Shield firmware pins the system launcher. Keep it installed and enabled.

* Press + to pin apps and Tivaro shortcuts. Hold Select on a favourite to open, shift or remove it. Hold Select in Apps to pin.
* The gear opens background colours, Jellyfin sign-in, league and team selection, row visibility and Android settings. The circle beside it opens the Google account chooser if available. The initial reflects the chosen account, not a synced profile photo.
* For Jellyfin use the server base URL including scheme and any base path. Prefer HTTPS. A session token is stored in private app preferences. Disconnect removes it locally. Passwords are not saved. The carousel cycles every nine seconds and pauses when focused. Select to direct-play a file from its saved position. No transcoding, subtitle selection or progress write-back yet.
* Enable launcher favourites in Tivaro. The launcher reads accessible Android TV preview channels. Device permissions and provider publishing determine what appears. No private Netflix, Prime or YouTube feeds are accessed. Provider links open in their own app.
* Follow leagues before choosing teams. Hold Select on a match to follow either team. Names come from the current fixture list. ESPN public scoreboard requests refresh about once a minute while visible. The default schedule is used if the upcoming week query fails. Feeds may be delayed or unavailable. Search covers loaded cards and TV apps.
* Tivaro 1.1.102 uses explicit MainActivity intents to tivaro://widget/channels (Live), tivaro://widget/scores (Sports) and com.tivaro.player.OPEN_NEW_EPISODES. The player handles its own channel intent URIs. These are version-dependent. No verified full-screen guide, per-match or Jellyfin item route was found. Local sports preferences apply when the companion integration is unavailable.

## Build and device checks

Use Android Studio with JDK 17, SDK 35 and Gradle 8.9, or run gradle assembleDebug in this directory. The project uses platform APIs only.

Check D-pad movement from Home through the hero and all rows. Pin, move and remove a shortcut, then relaunch. Confirm a published Tivaro channel opens the expected stream. Try a Jellyfin episode with a saved position. Check a followed team's game before and after a refresh. Confirm Back returns from the player and that system Settings remains reachable.

## Updates

[Download the latest signed APK](https://github.com/tivaro42/Tivaro-Home/releases/latest/download/TivaroHome.apk). Open Settings → Updates to check manually or disable automatic checks. By default the launcher checks GitHub on resume at most once per day. Android requires permission to install unknown apps from Tivaro Home. After enabling it, check again and confirm installation.

Each release needs a vX.Y.Z tag, a higher versionCode, a TivaroHome.apk signed with the same private key and an update.json asset containing versionName, versionCode, sha256 and releaseNotes. The launcher checks the signed package identity, version and SHA-256 before requesting installation. Keep the signing key and its password outside the repository.

## Home rows in 1.1.0

Favourite apps appear first, then Favourite TV programmes, one row for each followed league, Favourite teams, Jellyfin and other apps. Empty rows are omitted. TV programmes use the current guide entry for each eligible favourite channel when shared by Tivaro. Enable launcher favourites in the player.

The standard Tivaro 1.1.103 release offers preview channels only. A separate compatible player build is required to share guide entries, followed leagues, team snapshots and Jellyfin settings. Both apps check signing certificates. The companion disables sharing when parental lock is on. To reuse a shared session choose Settings → Jellyfin → Use Tivaro session. This grants the launcher Jellyfin access in memory. Disconnect to stop using it.

Without a shared server, opening Jellyfin setup searches the local network via UDP port 7359. Choose your server before entering credentials. This can be blocked by network isolation or a disabled discovery service. Manual entry remains available.
