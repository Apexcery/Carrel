# Development

Setting up, running, and building Carrel's API, website, and Android app, and how database migrations deploy.

## Structure

- `api/` – ASP.NET Core minimal API (.NET 10). Solution: `api/Carrel.slnx`.
- `web/` – React + TypeScript single-page app (Vite).
- `android/` – Android app (Kotlin, Jetpack Compose), for Android 8 and later.

## Prerequisites

- .NET 10 SDK
- Node.js 20.19+ or 22.12+ (24 LTS recommended)
- For the app: JDK 21 and the Android SDK (Android Studio's own is fine). The SDK path goes in `android/local.properties` (`sdk.dir=…`), which Studio writes for you.

## Running locally

The API reads secrets from .NET user secrets (`dotnet user-secrets set <key> <value> --project api/Carrel.Api`):

- `ConnectionStrings:Carrel` – Supabase session pooler connection string, in Npgsql format
- `Hardcover:ApiToken` – Hardcover API token with the `read:catalog` scope, without the `Bearer ` prefix
- `BookSources:ContactEmail` – contact address sent in the User-Agent to book data sources
- `GoogleBooks:ApiKey` – Google Books API key, restricted to the Books API; without it, descriptions come from Hardcover and Open Library only
- `Supabase:SecretKey` – Supabase secret key (`carrel_api`), used to check passwords and delete accounts; only account deletion fails without it

Local development uses a separate Supabase project, `carrel-dev`: its address is in `appsettings.Development.json` and `web/.env.development`, and the user secrets above should point at it. Production's settings live only in Cloud Run (secrets and `appsettings.json`) and in Cloudflare's build variables.

Restore local tools (EF Core migrations) with `dotnet tool restore`.

API (http://localhost:5155, health check at `/health`):

```bash
dotnet run --project api/Carrel.Api
```

Frontend (http://localhost:5173):

```bash
cd web
npm install
npm run dev
```

## Link previews

When a chat app or social site fetches a link, a small Cloudflare script (`web/worker/index.ts`) fills in the page's preview tags from the API's `/previews` endpoints. Modern browsers opening a page skip the script and get the static page. The Vite dev server doesn't run it, so try it with Wrangler, pointed at the local API (without `--var`, it asks production's):

```bash
cd web
npm run build
npx wrangler dev --port 8789 --var API_URL:http://localhost:5155
curl http://localhost:8789/books/1
```

Delete `web/.wrangler/` afterwards. The picture for links without their own is `web/public/link-preview.png` (1200×630).

## Android app

Two builds install side by side:

- **Carrel Dev** (`./gradlew assembleDebug`, package `uk.co.zenithal.carrel.debug`) uses the dev Supabase project and the local API. A phone or emulator connected over USB reaches the API through `adb reverse tcp:5155 tcp:5155`.
- **Carrel** (`./gradlew assembleRelease`, package `uk.co.zenithal.carrel`) uses production, signed with the release key.

Run Gradle with JDK 21 (`JAVA_HOME`). `./gradlew testDebugUnitTest` runs the unit tests. Install a build with `adb install -r app/build/outputs/apk/<debug|release>/app-<debug|release>.apk`.

The release key lives outside the repo, and its settings are in `~/.gradle/gradle.properties` (`carrel.release.storeFile`, `storePassword`, `keyAlias`, and `keyPassword`). Keep a backup of both: an app signed with a different key can't update the installed one, so it has to be uninstalled first, losing what it had saved. Without those settings, `assembleRelease` builds an unsigned APK.

Each merge into `main` that changes `android/` publishes the release APK as a GitHub release, `android-v<versionCode>`, with the file as `carrel.apk` (`.github/workflows/android.yml`). It runs the unit tests first, and fails if the APK isn't signed with the key in `assetlinks.json`. Bump `versionCode` and `versionName` in `android/app/build.gradle.kts` in the PR from `dev` into `main`: that PR's check fails if `versionCode` isn't above the latest release's. The workflow signs with the release key from four Actions secrets, set once with:

```bash
base64 -w0 ~/.carrel/carrel-release.jks | gh secret set CARREL_RELEASE_KEYSTORE
gh secret set CARREL_RELEASE_STORE_PASSWORD
gh secret set CARREL_RELEASE_KEY_ALIAS
gh secret set CARREL_RELEASE_KEY_PASSWORD
```

Each password command asks for its value (from `~/.gradle/gradle.properties`). In PowerShell, which has no `base64`, set the key with:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.carrel\carrel-release.jks")) | gh secret set CARREL_RELEASE_KEYSTORE
```

The release's notes list the pull requests since the last release that changed `android/`, by their squash commits' titles. The app updates itself from these releases: each launch checks GitHub for a higher `android-v<versionCode>`, and offers it with those notes, to update now, at the next launch, or skip that version (Settings can check again at any time). It downloads `carrel.apk` and installs it, and Android reopens Carrel afterwards. Android asks to confirm the first update the app installs; after that, only Play Protect may ask to scan it. Versions before 0.2.0 have no updater, so install that one by hand.

To try the updater, Carrel Dev reads a test list of releases from `http://localhost:8765/releases.json` instead. Build a second Carrel Dev with a higher `versionCode`, serve it and a `releases.json` (in GitHub's format, tagged `android-v<versionCode>`, with the APK as `carrel.apk`) from a folder with `npx http-server -p 8765`, and run `adb reverse tcp:8765 tcp:8765`.

Links in Carrel's emails (`/auth/confirm`) open the app when it's installed. Android checks this against `web/public/.well-known/assetlinks.json`, which lists the release key's SHA-256 fingerprint: update it if the key ever changes. Carrel Dev handles the dev project's links (`http://localhost:5173/auth/confirm…`) only when they're sent to it directly, e.g. `adb shell am start -a android.intent.action.VIEW -d "<link>" uk.co.zenithal.carrel.debug`.

## Screenshots

The app's screenshots on the website's `/android` page (`web/public/android-screens/`) and the website's in the README (`docs/images/`) are taken automatically, in both themes. A pull request into `dev` that changes the app's or the website's screens takes them again (`.github/workflows/app-screenshots.yml` and `website-screenshots.yml`) and commits any that changed to its branch, so pull before pushing more. Those runs are the ones to keep: emulators and browsers on Windows draw slightly differently, so shots taken locally are for checking, not committing.

Both use the same made-up reader and library, `web/screenshots/fixtures.ts`: the API's responses, typed against `web/src/types.ts` (so `npx tsc -b` notices when the API's shapes change), with public-domain covers in `web/screenshots/images/`. Nothing reaches the real API or Supabase: the API is mocked, and the reader's session is made up and never refreshed. Change the fixtures when a screen needs something they don't have.

- **Website:** `npm run screenshots` in `web` (`web/screenshots/readme.spec.ts`). It starts its own dev server on port 5174.
- **App:** `./gradlew updateScreenshots` in `android`, with one emulator running (or `ANDROID_SERIAL` set to the one to use). It runs `ScreenshotsTest` (in `android/app/src/androidTest/`) in a build of its own (`uk.co.zenithal.carrel.screenshots`), so it never touches Carrel Dev's sign-in. The test sets the screen to 1080×2400 for the phone shots and 1840×2208 for the two-page spread, uses SystemUI's demo mode for a clean status bar, and puts the emulator's settings back afterwards. It needs Node, which writes the fixtures for it. Start the emulator with `-gpu swiftshader_indirect`: with the computer's own GPU, its colours come out tinted.

## Releasing

A release is a pull request from `dev` into `main`, merged with a merge commit. It adds an entry to `web/src/changelog.ts`, which the website shows at `/changelog`: what changed, written for readers. If `android/` changed, it also bumps the app's version (see above).

## Database migrations

The API applies any pending migrations when it starts, before it takes requests: locally that's the dev database (the user secret), and in production it happens as each new version deploys. If a migration fails, the new version doesn't start and Cloud Run keeps serving the old one; the failure is in the new revision's logs.

The running site keeps using the old code until the new version has started, so a migration must not break it: add columns and tables rather than renaming or dropping ones the deployed code still reads. To drop or rename, first deploy code that no longer uses the old column, then remove it in a later release.

To apply migrations without starting the API, `dotnet ef database update --project api/Carrel.Api` still works against the dev database.
