<div align="center">

# Loadify

### Save a video or a song.

An Android app that saves video and audio from links: copy a link, pick a quality, keep the
file. Everything runs on the phone. No accounts, no servers, no ads, no tracking.

[![CI](https://github.com/PN-Projects/Loadify_android/actions/workflows/ci.yml/badge.svg)](https://github.com/PN-Projects/Loadify_android/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/PN-Projects/Loadify_android?sort=semver)](https://github.com/PN-Projects/Loadify_android/releases/latest)
[![License: AGPL v3](https://img.shields.io/badge/License-AGPL_v3-blue.svg)](LICENSE)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84)

</div>

<p align="center">
  <img src=".github/screenshots/home.png" width="190" alt="Home: a copied link with one Use this link button">
  <img src=".github/screenshots/quality.png" width="190" alt="Choosing a quality, with everyday names and file sizes">
  <img src=".github/screenshots/downloads.png" width="190" alt="Downloads, each with a large percentage and its own Pause and Cancel">
  <img src=".github/screenshots/guide.png" width="190" alt="The practice guide, with a ring around the button to tap">
  <img src=".github/screenshots/settings.png" width="190" alt="Settings, grouped into three cards">
</p>

## How it works

1. **Copy a link** in any app, or share it straight to Loadify.
2. **Open Loadify.** It finds the copied link; tap **Use this link**.
3. **Pick a quality** and tap **Download**. The file lands in your Movies or Music folder.

New to this? The **Help** button on every screen opens a short practice guide. It walks through
the steps on pretend screens, shows which button to tap, and can read each step aloud. Nothing is
downloaded while you practise.

## Features

- **Made to be read.** Large text, labelled buttons, plain words, and one clear action per screen.
- **Most sites.** Works with most sites yt-dlp supports, including short links and direct media files.
- **Video or sound only.** Qualities from "Small" to 4K with real file sizes, or just the audio.
- **Playlists and several links.** Tick the items you want, or paste a handful of links at once.
- **Downloads you can leave.** Pause, resume, Wi-Fi only, and automatic resume after a restart.
- **Your folders.** Saves to Movies/Loadify and Music/Loadify, or any folder you pick.
- **Saved list.** Search what you have kept, play it, send it, or download it again.
- **Accessible.** TalkBack labels, 200 % font support, and WCAG AA contrast for every text colour.
- **Updates itself.** When a new release is out, Loadify offers it, downloads it from GitHub, checks it
  and asks Android to install it. "Later" waits a few days; **Settings > Check for updates** works any time.

## Download

Get the latest APK from **[Releases](https://github.com/PN-Projects/Loadify_android/releases/latest)**:

| File | For |
|---|---|
| `Loadify-X.Y.Z-arm64-v8a.apk` | Almost all Android phones and tablets (64-bit ARM) |
| `Loadify-X.Y.Z-armeabi-v7a.apk` | Older 32-bit ARM phones |
| `Loadify-X.Y.Z-x86_64.apk` | Emulators and x86 Chromebooks |

Each release lists SHA-256 checksums in `SHA256SUMS.txt`. Verify before installing:

```sh
sha256sum -c SHA256SUMS.txt --ignore-missing
```

Requires Android 8.0 (API 26) or newer. Every APK is built and signed by CI from a tagged commit;
updates install over the previous version because the signing key never changes.

Installed Loadify updates itself from this page. Before an update reaches Android's installer it must
match the published SHA-256, carry Loadify's package name and the release's version, and be signed
with the same key as the installed app. Android asks you to allow installs from Loadify once, and to
confirm every update. If you would rather not allow that, download the new APK here instead.

## Responsible use

Loadify is a general-purpose tool. Only download what you have the right to save: your own
content, openly licensed or public-domain works, or where the law and the site's terms allow it.
Loadify does not sign in to sites, does not use cookies, does not break copy protection and does
not bypass paywalls. When a site requires a login, Loadify says so instead of working around it.

## Privacy

- No accounts, analytics, ads, crash reporting or remote configuration.
- History, settings and logs stay on the phone. Backups and device transfer are disabled for app data.
- Loadify connects only to: the links you give it and the servers they lead to; GitHub, to update
  the yt-dlp engine and to check for and download Loadify updates (each can be turned off); and the
  thumbnails of items you open.
- Logs never contain query strings or tokens, and are exported only when you choose a file.

The full permission list and the reason for each one is in
[DEVELOPMENT.md](DEVELOPMENT.md#permissions).

## For developers

Build steps, architecture, algorithms, testing, releases and the contribution workflow live in
**[DEVELOPMENT.md](DEVELOPMENT.md)**.

Quick start: JDK 17 and the Android SDK, then `./gradlew :app:assembleDebug`.

## Contributing

Bug reports, fixes, features, tests and translations are welcome. Every change arrives through a
reviewed pull request; the full workflow is in [DEVELOPMENT.md](DEVELOPMENT.md#contributing).

## Code of Conduct

This project follows the [Contributor Covenant 2.1](https://www.contributor-covenant.org/version/2/1/code_of_conduct/).
Be respectful and constructive; harassment, personal attacks and discriminatory language are not
tolerated anywhere in the project. Maintainers may remove comments, commits, issues or contributors
that break these rules. Report problems privately to the maintainers through a
[security advisory](https://github.com/PN-Projects/Loadify_android/security/advisories/new)
if they are sensitive.

## Security

Please report vulnerabilities **privately** through
[GitHub security advisories](https://github.com/PN-Projects/Loadify_android/security/advisories/new),
never in a public issue.

The protections in each layer are listed in [DEVELOPMENT.md](DEVELOPMENT.md#security-model).

## Third-party components

| Component | License |
|---|---|
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) | The Unlicense |
| [youtubedl-android](https://github.com/yausername/youtubedl-android) | GPL-3.0 |
| [FFmpeg](https://ffmpeg.org/) (as built by youtubedl-android) | LGPL-2.1+ / GPL-2.0+ |
| [aria2](https://aria2.github.io/) | GPL-2.0+ |
| [Python](https://www.python.org/) | PSF License |
| [QuickJS](https://bellard.org/quickjs/) | MIT |
| [Bricolage Grotesque](https://fonts.google.com/specimen/Bricolage+Grotesque), [Figtree](https://fonts.google.com/specimen/Figtree) | SIL Open Font License 1.1 |
| AndroidX, Jetpack Compose, Room, Hilt, Dagger, OkHttp, Coil, Kotlin and kotlinx libraries | Apache-2.0 |

The app's About screen lists the same components.

## License

Loadify is free software: you can redistribute it and/or modify it under the terms of the
[GNU Affero General Public License](LICENSE) as published by the Free Software Foundation, either
version 3 of the License, or (at your option) any later version.
