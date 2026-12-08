You are releasing a new version of dari. Arguments: $ARGUMENTS
- `<version>` (e.g. `2.3.0`): a full release. The library and the Gradle plugin go to Maven Central and the desktop app ships with the same number.
- `desktop <version>` (e.g. `desktop 2.2.2`): a desktop-only release. Nothing goes to Maven Central.
- `ios <version>` (e.g. `ios 3.1.0`): an iOS-only release. Only the tag ships it, through SPM; no Maven Central, no desktop installers.
- No version: read it from `gradle/libs.versions.toml`, using `dari` for a full release and `dariDesktop` for `desktop`. For `ios`, ask.
- `flutter <version>` or `react-native <version>`: a wrapper package release to pub.dev or npm. Skip Steps 1–5 and follow **Wrapper packages** at the end.

All releases share one number line: `dari` (library) and `dariDesktop` (desktop app) in `gradle/libs.versions.toml`, and `Dari.version` in `dari-ios/Sources/Dari/Dari.swift` (iOS SDK). SPM versions the root `Package.swift` by git tag, so every tag is also an iOS release.
The desktop updater, `install-desktop.sh` and the download page all read GitHub's `/releases/latest`, so every release marked Latest needs the desktop installers, a plain semver tag, and must not be a draft or prerelease. An iOS-only release has no installers, so it is never marked Latest. Apps keep working on any library version from 2.0.0 because compatibility is decided by `InspectorProtocol.VERSION`, not by these numbers.

## Step 1: Pick the mode and verify the version
- Everything going into the release must already be merged to `main` with CI green. If a feature PR is still open, verify it (and wait for its checks) and merge it first.
- Run `gh release list --limit 3` and note the highest tag, including an iOS-only release that isn't Latest. The new version must be higher, or installed desktop apps never see it and SPM rejects the duplicate.
- **Every mode**: set `Dari.version` to the version, so iOS apps report the tag SPM resolved.
- **Full release**: set both `dari` and `dariDesktop` to the version.
- **Desktop-only release**: set only `dariDesktop`; leave `dari` alone.
  - First run `git diff --stat <latest_tag>..HEAD -- dari dari-core dari-noop dari-runtime dari-kmp dari-inspector-protocol dari-gradle-plugin`. If it lists anything, stop and ask the user: library or protocol changes need a full release, or apps never get them.
- **iOS-only release**: leave `dari` and `dariDesktop` alone.
  - First run `git diff --stat <latest_tag>..HEAD -- dari dari-core dari-noop dari-runtime dari-kmp dari-inspector-protocol dari-gradle-plugin dari-desktop-app`. If it lists anything, stop and ask the user: those need a full or desktop release.
- Make the bump in a PR: branch `chore/bump-desktop-<version>` (`chore/bump-ios-<version>` for iOS-only, `chore/bump-version-<version>` for a full release) from `origin/main`, commit `chore: bump the desktop app to <version>`, open the PR, wait for CI, then merge it.
- The bump must be on `main` before tagging, because `desktop-release.yml` checks out the tag and fails when `dariDesktop` doesn't match it.

## Step 2: Publish to Maven Central (full release only)
- Skip this step for a desktop-only or iOS-only release; publishing would put an unchanged library and plugin on Maven Central under a new number.
- Run `./gradlew clean publishAllPublicationsToMavenCentralRepository` for the library modules.
- Then publish the Gradle plugin in its own run: `./gradlew -p dari-gradle-plugin clean publishAllPublicationsToMavenCentralRepository`
  - Keep the runs separate. `:sample` applies the plugin, so a root run builds the plugin jar while configuring, and a root `clean` would delete it before upload. In 2.6.0 that left Central with "Bundle has no files".
  - It uploads the plugin jar and its marker, versioned by `dari`.
- Verify both runs succeed.
- Verify the plugin reached Central, because a missing marker breaks `plugins { id("io.github.easyhooon.dari") version "<version>" }`. Each URL must return 200. Central can take up to ~30 minutes, so retry before calling it failed:
  - `curl -sI https://repo1.maven.org/maven2/io/github/easyhooon/dari-gradle-plugin/<version>/dari-gradle-plugin-<version>.pom`
  - `curl -sI https://repo1.maven.org/maven2/io/github/easyhooon/dari/io.github.easyhooon.dari.gradle.plugin/<version>/io.github.easyhooon.dari.gradle.plugin-<version>.pom`

## Step 3: Create GitHub Release
- Run `git log --oneline <latest_tag>..HEAD` to get the commits since last release.
- Run `gh release view <latest_tag>` to reference the existing release note style.
- For each PR merged since the previous tag (the `Merge pull request #N` commits), run `gh pr view <N> --json body` and look for a **Behavior change** note. Commit messages don't carry these, so skipping this step drops changed defaults from the notes.
- Create a release note following the same format:
  - Title: version number (e.g., "1.3.1"). Desktop-only: `<version> (Desktop only)`. iOS-only: `<version> (iOS only)`
  - Tag: version number, with no prefix
  - Body structure:
    ```
    ## Behavior changes
    * <what changed for existing users, and how to get the old behavior> (<PR link>)

    ## What's Changed
    * <PR/feature title> by @easyhooon in <PR link>
      * <bullet points describing key changes>

    **Full Changelog**: https://github.com/easyhooon/dari/compare/<prev_tag>...<new_tag>
    ```
  - Desktop-only: start the body with `Desktop app only. The library stays at <dari>, so there is no <version> on Maven Central and apps don't need to update.`
  - iOS-only: start the body with `iOS SDK only. Android stays at <dari> on Maven Central and the desktop app at <dariDesktop>; neither needs to update.`
- Omit `## Behavior changes` when no PR has one.
- Push the tag first; a draft release doesn't create it, and the workflow checks it out: `git fetch origin && git tag <version> origin/main && git push origin <version>`
- **iOS-only**: publish right away without installers and without taking Latest, then skip Step 4: `gh release create <version> --verify-tag --latest=false --title "<title>" --notes "<release notes>"`
- Otherwise create the release as a **draft**, so `/releases/latest` doesn't point installed apps at a release with no installers yet: `gh release create <version> --draft --verify-tag --title "<title>" --notes "<release notes>"`

## Step 4: Attach the desktop installers, then publish (not for iOS-only)
- Run `gh workflow run desktop-release.yml -f tag=<version>` and wait for it with `gh run watch`.
- Run `gh release view <version> --json assets` and confirm every installer and its `.sha256` is there: `Dari-<version>-arm64.dmg`, `Dari-<version>-x64.dmg`, `Dari-<version>-x64.exe`, `Dari-<version>-x64.msi`, `dari_<version>_amd64.deb`, `Dari-<version>-linux-x64.tar.gz`.
- If the workflow fails or a file is missing, stop and leave the release as a draft.
- Publish: `gh release edit <version> --draft=false --latest`

## Step 5: Report
- Print the release URL and confirm completion.

## Wrapper packages (`flutter` / `react-native`)
`dari_flutter` (pub.dev, `dari-flutter/`) and `@easyhooon/react-native-dari` (npm, `dari-react-native/`) have their own semver from `0.1.0`, off the `dari` number line. They wrap the native SDKs from Maven Central and SPM, so a native release doesn't need a wrapper release unless the wrapper must require the new minimum.

| | Flutter | React Native |
|---|---|---|
| Version | `version:` in `dari-flutter/pubspec.yaml`, `version` in `android/build.gradle` | `version` in `dari-react-native/package.json` |
| Changelog | `dari-flutter/CHANGELOG.md` | `dari-react-native/CHANGELOG.md` |
| Native minimum | `dariVersion` in `android/build.gradle`, `from:` in `ios/dari_flutter/Package.swift` | `dariVersion` in `android/build.gradle`, `minimumVersion` in `DariReactNative.podspec` |
| Tag | `dari_flutter-v<version>` | `react-native-dari-v<version>` |
| Workflow | `flutter-publish.yml` | `react-native-publish.yml` |

Tags carry a prefix because SPM reads every plain semver tag as an iOS release. SPM ignores these.

### W1: Verify it works before tagging
A published version can't be replaced, so check the code on `origin/main` first. Don't tag until every item passes.
- Package checks: Flutter `flutter analyze`, `flutter test`, `flutter pub publish --dry-run` in `dari-flutter/`. React Native `npm run typecheck`, `npm run lint`, `npm test`, `npm pack --dry-run` in `dari-react-native/`; the file list must hold `lib/`, `android/`, `ios/` and the podspec, and no tests or build output.
- The native minimum must already be released: the Maven POM returns 200 and the git tag exists.
- Run the sample (`sample-flutter/`, `sample-react-native/`) on an Android emulator and an iOS simulator in a debug build. Trigger every bridge call the sample offers, both directions, and confirm each one shows up paired (request with its response) in the in-app inspector and in the Desktop App. Check a release build of each sample too: it must build and capture nothing.
- Report what was checked on which device and OS, and stop if anything fails.

### W2: Bump and tag
- Bump the version and changelog in a PR (`chore/bump-flutter-<version>` or `chore/bump-react-native-<version>`), wait for CI, merge.
- Tag and push: `git fetch origin && git tag <tag> origin/main && git push origin <tag>`. The workflow checks the tag against the package version, reruns the package checks and publishes. Watch it with `gh run watch`.
- `gh` writes to this repo need the `easyhooon` account. If `gh auth status` shows another active account, prefix each write with `GH_TOKEN=$(gh auth token --user easyhooon)` instead of switching the user's account.
- If the publish run fails, fix it in a PR, merge, then move the tag: `git push origin :refs/tags/<tag> && git tag -f <tag> origin/main && git push origin <tag>`. Only do this when the registry doesn't have the version yet. Example: stable Flutter's `pub get` rewrites `analysis_options.yaml` to exclude build and platform folders, and `pub publish` then refuses the dirty tree; keep those excludes in the file.
- First release only: pub.dev and npm can't trust a workflow for a package that doesn't exist yet, so the first version is published from the user's machine, then trusted publishing is set up:
  - Login and 2FA are the user's: ask them to run `npm login` (browser sign-in). Then run `npm publish --access public` in `dari-react-native/` with `run_in_terminal`, not Bash, because it stops for a browser 2FA step the user finishes in that tab. Flutter is the same with `flutter pub publish` in `dari-flutter/`.
  - pub.dev: package Admin → Automated publishing → GitHub Actions, repository `easyhooon/dari`, tag pattern `dari_flutter-v{{version}}`, environment `pub.dev`.
  - npm: package Settings → Trusted publishing → GitHub Actions, repository `easyhooon/dari`, workflow `react-native-publish.yml`, environment `npm`.
  - Push the `0.1.0` tag anyway, so later releases have a base. Its workflow run fails at the publish step because the version exists; that's expected.

### W3: GitHub release and report
- `gh release create <tag> --verify-tag --latest=false --title "<package> <version>" --notes "<changelog entry>"`. Never Latest: the desktop updater reads `/releases/latest`.
- Confirm the version is live: `https://pub.dev/packages/dari_flutter/versions/<version>` or `npm view @easyhooon/react-native-dari@<version> version`, then report the URL.
