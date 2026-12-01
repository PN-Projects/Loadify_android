# Developing Loadify

Technical reference for people building, testing or changing Loadify. For what the app does and
how to get it, see the [README](README.md).

## Contents

- [Build from source](#build-from-source)
- [Project structure](#project-structure)
- [Architecture](#architecture)
- [Algorithms](#algorithms)
- [Quality and testing](#quality-and-testing)
- [Versioning and releases](#versioning-and-releases)
- [Permissions](#permissions)
- [Security model](#security-model)
- [Contributing](#contributing)

## Build from source

| Tool | Version |
|---|---|
| JDK | 17 |
| Android SDK | platform 37.1 (downloaded automatically by the build) |
| Gradle | 9.9.3 (wrapper, checksum-pinned) |

```sh
./gradlew :app:assembleDebug -Pabi=arm64-v8a   # one ABI, faster; omit -Pabi for all three
./gradlew check                                # everything CI runs on the JVM
./gradlew connectedDebugAndroidTest            # needs an emulator or device
python3 tools/versioning/version.py selftest   # release-policy tests
```

Signed release builds come from CI. To build one locally (Windows), run
`tools\release\build-release.ps1 [-Abi arm64-v8a]`. It keeps the signing key outside the
repository in `%USERPROFILE%\.loadify-signing`, with its password encrypted by Windows DPAPI.
Signing values reach Gradle only through `LOADIFY_RELEASE_*` environment variables; nothing
secret is ever committed.

## Project structure

```
Loadify_android/
├── app/                   application shell: navigation, share intake, DI root
├── feature/
│   ├── get/               Get, Analyzing, Options, Playlist picker, Batch review
│   ├── queue/             Active downloads
│   ├── history/           History
│   └── settings/          Settings and About
├── core/
│   ├── algo/              pure algorithms (no Android)
│   ├── model/             domain types and the error taxonomy
│   ├── engine/            yt-dlp integration and the link resolver
│   ├── storage/           MediaStore, SAF and legacy saving
│   ├── data/              Room, DataStore, local logs
│   ├── download/          coordinator, job runner, foreground service
│   ├── update/            in-app updates from GitHub Releases: check, download, verify, install
│   ├── ui/                design system: tokens, fonts, icons, components
│   └── testing/           fakes shared by tests
├── build-logic/           Gradle convention plugins and module rules
├── config/detekt/         static-analysis rules
├── tools/
│   ├── ci/                Gradle wrapper with a retry for transient download errors
│   ├── release/           local signed builds and signing-secret upload
│   └── versioning/        version.py: the release policy and its self-tests
├── .github/               CI, release workflows, Dependabot, issue templates, code owners
└── version.properties     the major version line (see Versioning)
```

## Architecture

Kotlin, Jetpack Compose and Material 3, Hilt, Room with FTS4, DataStore, Paging 3, Coil 3 and
coroutines. The download engine is [youtubedl-android](https://github.com/yausername/youtubedl-android),
which bundles yt-dlp, Python, FFmpeg, aria2c and a JavaScript runtime.

```mermaid
flowchart TB
    app[":app<br/>navigation, intents, DI root"]
    subgraph features["Features"]
        get[":feature:get<br/>Get, Analyze, Options,<br/>Playlist, Batch"]
        queue[":feature:queue<br/>Active"]
        history[":feature:history<br/>History"]
        settings[":feature:settings<br/>Settings, About"]
    end
    subgraph core["Core"]
        download[":core:download<br/>coordinator, runner, service"]
        engine[":core:engine<br/>yt-dlp, resolver"]
        storage[":core:storage<br/>MediaStore, SAF"]
        data[":core:data<br/>Room, DataStore, logs"]
        algo[":core:algo<br/>pure algorithms"]
        ui[":core:ui<br/>design system"]
        model[":core:model<br/>domain types"]
    end
    app --> features
    features --> download & data & ui & algo
    download --> engine & storage & data
    engine & storage & data --> algo --> model
```

Features never depend on each other, and never on the engine or storage directly. These rules are
enforced by the build: a forbidden module dependency fails Gradle configuration.

**A download, end to end**

```mermaid
sequenceDiagram
    participant U as You
    participant G as Get / Options
    participant R as Link resolver
    participant C as Coordinator
    participant E as yt-dlp + FFmpeg
    participant S as Storage
    U->>G: paste or share a link
    G->>R: probe (cancellable, cached 10 min)
    R-->>G: formats, sizes, thumbnail
    U->>G: pick quality, Download
    G->>C: enqueue (Room row, QUEUED)
    C->>E: run when network, Wi-Fi rule and per-site caps allow
    E-->>C: progress, merge, convert
    C->>S: verified copy to the destination, fsync, then publish
    S-->>U: notification "Saved · Open", History entry
```

- **Single source of truth:** Room holds every job; live progress lives in memory and Room is
  checkpointed at most every 2 s, so the UI is smooth and storage writes stay low.
- **State machine:** every job transition goes through one pure table; illegal transitions are
  impossible, and database updates are compare-and-set.
- **Process death:** on start, jobs that were in flight become *interrupted*, keep their partial
  files and resume automatically when conditions allow.
- **Cancellation:** stopping a job kills the whole engine process tree; nothing keeps running.
- **Errors:** engine output is mapped to specific, plain-language errors (login required, removed,
  geo-blocked, DRM, rate-limited, no space, folder access lost, ...) with one suggested fix each.

## Algorithms

| Problem | Approach | Cost |
|---|---|---|
| Find links in pasted text | Single linear regex scan, bracket-aware trimming, canonical-key de-duplication | O(L) |
| Quality ladder | One classification pass, hash de-duplication by (resolution, fps, container, codec), one sort | O(n log n) |
| Best video + audio under a size budget | Prefix maximum over sorted audio, binary search per video format | O((V + A) log A) |
| Fit a playlist into free space | 0/1 knapsack DP with round-up size quantisation and bitset reconstruction; exact fast paths; greedy fallback for very large inputs | O(n · C) |
| Fair scheduling | Per-site priority heaps plus a ready heap with lazy deletion; per-site connection caps | O(log n) per event |
| Download speed | Time-weighted exponential moving average, robust to bursty progress under rate limits; ETA from a ring buffer | O(1) per sample |
| Playlist ranges | Interval merge into a bitset; canonical re-formatting so selections round-trip | O(k log k + n/64) |
| Waiting-list reorder | Midpoint of the priority gap, renumbering only when no integer fits | Amortised O(1) writes |
| Probe cache | LRU with time-to-live | O(1) |
| Retries | Full-jitter exponential backoff, honouring `Retry-After` | O(1) |
| Safe file names | Normalisation to a fixed point, byte-length bound, collision suffixes | O(L) |

Every algorithm has property-based tests against a naive reference implementation.

## Quality and testing

| Layer | What it covers | Run with |
|---|---|---|
| Unit | Algorithms (property-based), URL fixtures, error mapping against captured yt-dlp output, command building, state machine | `./gradlew check` |
| Integration (JVM) | Room DAOs, FTS search, keyset paging, settings corruption, the download core with fakes (retries, pause/resume, process death, Wi-Fi parking) | `./gradlew check` |
| UI | ViewModels and Compose screens, component screenshot, WCAG contrast for every token pair | `./gradlew check` |
| Instrumented | MediaStore and SAF storage on a device or emulator | `./gradlew connectedDebugAndroidTest` |
| Live | Real sites through the real engine, and one full download through the app | `./gradlew liveSmoke` (manual, never CI) |
| Static analysis | detekt, ktlint, Android lint (warnings as errors), Kotlin warnings as errors, module dependency rules, 90 % line-coverage gate on the algorithms module | `./gradlew check` |
| Release hygiene | Only the permissions listed above; no planning files in any APK | `./gradlew :app:verifyApkHygieneDebug` |

## Versioning and releases

Releases are fully automated: **nobody edits version numbers by hand.**

```mermaid
flowchart LR
    PR["Pull request"] --> CHK{"5 required checks<br/>+ code-owner review"}
    CHK -->|pass| MERGE["Squash-merge to main"]
    MERGE --> PLAN{"Plan version"}
    PLAN -->|Dependabot PR or skip-release label| NONE["No release:<br/>ships with the next one"]
    PLAN -->|major bump pending| WAIT["Wait for the manual<br/>Major release workflow"]
    PLAN -->|otherwise| NEXT["Next version from tags<br/>patch +1 or semver:minor"]
    NEXT --> BUILD["Clean-room build<br/>arm64-v8a, armeabi-v7a, x86_64"]
    BUILD --> SIGN["Sign with the release key<br/>(encrypted secrets)"]
    SIGN --> PUB["Tag vX.Y.Z + GitHub Release<br/>APKs, SHA256SUMS, notes"]
```

| Event | Result |
|---|---|
| A pull request is merged | Next **patch** (`1.4.6 → 1.4.7`) |
| The merged PR has the `semver:minor` label | Next **minor** (`1.4.6 → 1.5.0`) |
| Patch reaches 99 | Rolls over (`1.4.99 → 1.5.0`); minor and patch are each limited to 0–99 |
| Version reaches `x.99.99` | Automatic releases stop: a **major release** is required |
| A Dependabot PR is merged, or the PR has `skip-release` | **No release**; the change ships with the next real release |

Android's version code always increases: `versionCode = 10000 × major + 100 × minor + patch`.

**The versioning file.** [`version.properties`](version.properties) holds only the major line
(`major=1`). It is required, and the **Version guard** check fails a pull request when:

- the file is missing or malformed (anything other than one `major=<integer>`);
- `major` is anything except the released major or exactly +1 (no skipping, no downgrades);
- a major bump is mixed with any other change;
- a version number is hard-coded in `app/build.gradle.kts`.

Gradle also refuses to build a version outside the file's major line.

**Major release** (maintainers only):

1. Open a PR titled `release: major X.0.0` that changes **only** `version.properties` to
   `major=X`. Once it is merged, automatic releases pause.
2. Go to *Actions → Major release → Run workflow* on `main` and type `X.0.0` to confirm.
3. The workflow checks your permission (admin or maintain), re-validates the file against the
   released tags, builds and signs the APKs, and publishes `vX.0.0`.

## Permissions

Permissions, and nothing else (checked by CI on every build):

| Permission | Why |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Downloading; the Wi-Fi-only rule |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Long downloads continue with the screen off |
| `POST_NOTIFICATIONS` | Progress and completion (asked in context, once) |
| `WAKE_LOCK` | Held only while downloading |
| `WRITE_EXTERNAL_STORAGE` | Android 8 and 9 only, for the public Movies and Music folders |
| `REQUEST_INSTALL_PACKAGES` | Hands Loadify's own verified update to Android's installer; Android still asks the person to allow it and to confirm each install |

## Security model

How to report a vulnerability is in the [README](README.md#security).

| Layer | Protection |
|---|---|
| **App** | Least-privilege permissions (verified by CI); only `http`/`https` links accepted from other apps; the only exported component is the main activity; no backups of app data |
| **Network** | No cookies or logins; private and loopback addresses are refused when Loadify itself follows links (SSRF guard); engine updates only from GitHub, verified against published SHA-256 checksums with rollback; app updates only over HTTPS from GitHub's release hosts, size-capped, matched against `SHA256SUMS.txt` and GitHub's asset digest, and checked for package name, versionCode and the installed signing key before Android's installer sees them |
| **Engine** | Arguments are passed as lists, never shell strings; links come after `--`; untrusted output is parsed with size limits on every field |
| **Storage** | Files are written to a private staging area, verified, synced, then published; picked folders keep only the access they need and grants are released when unused |
| **Release** | R8 shrinking, APK Signature Scheme v2/v3 only, signing key held only in encrypted repository secrets, clean-room CI builds without a shared cache |
| **CI** | Read-only token by default; no `pull_request_target`, so code from forks never sees secrets; third-party actions pinned to commit SHAs |
| **Repository** | Protected `main` (code-owner review, required checks, linear history, no force-push or deletion); immutable release tags |

## Contributing

Contributions are welcome: bug reports, fixes, features, tests and translations of the UI text.
`main` is protected: **nobody, maintainers included, can push to it directly**. Every change
arrives through a reviewed pull request.

1. **Branch from the latest `main`:** `git fetch upstream && git switch -c fix/short-name upstream/main`.
   Prefixes: `feat/`, `fix/`, `perf/`, `refactor/`, `test/`, `docs/` (README and DEVELOPMENT.md, the only two
   Markdown files in this repository), `build/`, `ci/`. Never reuse a branch after its PR is merged.
2. **Write the change** in the existing style: immutable UI state, no blocking work on the main
   thread, typed errors instead of exceptions crossing layers, comments that explain *why*.
3. **Test before you push:** `./gradlew check`, plus `connectedDebugAndroidTest` for storage or
   service changes. Behaviour changes need tests; performance claims need measurements.
4. **Open the pull request** with a [Conventional Commits](https://www.conventionalcommits.org/)
   title, because it becomes the squash commit and the release-note line, for example
   `feat(get): add batch paste` or `fix: crash on empty link`. Allowed types: `feat`, `fix`,
   `perf`, `refactor`, `docs`, `test`, `build`, `ci`, `chore`, `revert`, `style`, `release`.

**PR checklist**
- [ ] Branched from the latest `main`, and kept up to date before merge
- [ ] One logical change; no unrelated reformatting
- [ ] Tests added or updated; all checks green
- [ ] No new permissions, logins, cookies, ads, tracking or network destinations
- [ ] `version.properties`, release workflows and signing are untouched (maintainer-only)
- [ ] No secrets, keystores, personal data or copyrighted media
- [ ] Screenshots attached for UI changes

**Required checks:** PR title · Version guard · Static analysis and unit tests · Build (debug APK) ·
Integration tests (emulator). A code-owner approval is required, and all review conversations must
be resolved.

| Label | Meaning |
|---|---|
| `semver:minor` | Merging releases a minor version |
| `skip-release` | Merging releases nothing (README, CI tweaks) |
| `needs-triage` | Waiting for a moderator |
| `good first issue` / `help wanted` | Good places to start |
| `bug` / `enhancement` / `question` | Issue type |
| `dependencies` / `release` | Dependency updates / release engineering |

**Licensing of contributions:** by opening a pull request you agree that your contribution is
licensed under the project's license (AGPL-3.0-or-later), and you confirm you have the right to
submit it.
