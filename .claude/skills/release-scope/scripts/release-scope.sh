#!/usr/bin/env bash
# Classifies changes since the last release and prints which version(s) the next release must bump.
# Usage: release-scope.sh [base_tag] [ref]   (defaults: latest x.y.z tag, origin/main)
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"
git fetch -q origin --tags 2> /dev/null || echo "warning: git fetch failed; using local refs" >&2

base="${1:-$(git tag --sort=-v:refname | grep -E '^[0-9]+\.[0-9]+\.[0-9]+$' | head -n 1)}"
ref="${2:-origin/main}"
[ -n "$base" ] || { echo "No x.y.z release tag found" >&2; exit 2; }
git rev-parse -q --verify "$base^{commit}" > /dev/null || { echo "Unknown base: $base" >&2; exit 2; }
git rev-parse -q --verify "$ref^{commit}" > /dev/null || { echo "Unknown ref: $ref" >&2; exit 2; }

# Order matters: the first matching rule wins.
classify() {
  case "$1" in
    */src/test/* | */src/*Test/* | */src/androidTest/*) echo test ;;
    dari-ios/Tests/*) echo test ;;
    # Wrapper packages ship on their own tags; reported separately below.
    dari-flutter/* | dari-react-native/*) echo wrapper ;;
    # SPM resolves the root manifest from git tags, so every tag is an iOS release.
    dari-ios/Sources/* | Package.swift) echo ios ;;
    dari/* | dari-core/* | dari-noop/* | dari-runtime/* | dari-kmp/*) echo library ;;
    # The plugin ships to Maven Central with the library, under the same `dari` version.
    dari-gradle-plugin/src/main/* | dari-gradle-plugin/build.gradle.kts | dari-gradle-plugin/settings.gradle.kts) echo library ;;
    dari-inspector-protocol/*) echo protocol ;;
    dari-desktop-app/*) echo desktop ;;
    scripts/package-desktop-app.sh | scripts/smoke-test-desktop-app.sh | scripts/verify-macos-signature.sh \
      | scripts/test-macos-packaging.py | .github/workflows/desktop-*.yml) echo desktop-tooling ;;
    gradle/libs.versions.toml) echo version-catalog ;;
    build.gradle.kts | settings.gradle.kts | gradle.properties | gradle/* | detekt-config.yml | stability_config.conf) echo shared-build ;;
    *) echo no-release ;;
  esac
}

# One file per area; macOS ships bash 3.2, which has no associative arrays.
areas_dir="$(mktemp -d)"
trap 'rm -rf "$areas_dir"' EXIT
files() { cat "$areas_dir/$1" 2> /dev/null || true; }

git diff --name-only "$base" "$ref" | while IFS= read -r path; do
  [ -n "$path" ] && echo "$path" >> "$areas_dir/$(classify "$path")"
done

# Version-only and comment edits to the catalog (the release bump itself) don't count as a change.
catalog_other="$(git diff -U0 "$base" "$ref" -- gradle/libs.versions.toml \
  | grep -E '^[+-][^+-]' | grep -vE '^[+-][[:space:]]*#' | grep -vE '^[+-](dari|dariDesktop) *= *"' || true)"
if [ -n "$catalog_other" ]; then echo "gradle/libs.versions.toml (dependency versions)" >> "$areas_dir/shared-build"; fi

protocol_version_change="$(git diff "$base" "$ref" -- dari-inspector-protocol \
  | grep -E '^[+-].*const val VERSION *=' || true)"

version_of() {
  git show "$ref:gradle/libs.versions.toml" | sed -n "s/^$1 *= *\"\\(.*\\)\"/\\1/p"
}
dari_version="$(version_of dari)"
desktop_version="$(version_of dariDesktop)"
ios_version="$(git show "$ref:dari-ios/Sources/Dari/Dari.swift" 2> /dev/null \
  | sed -n 's/.*static let version = "\(.*\)".*/\1/p' || true)"

echo "Range: $base..$ref ($(git rev-list --count --no-merges "$base..$ref") commits)"
echo "On $ref: dari=$dari_version dariDesktop=${desktop_version:-<not split yet, follows dari>} Dari.version=${ios_version:-<no iOS SDK>}"
echo

for area in library protocol desktop ios desktop-tooling shared-build wrapper test no-release; do
  list="$(files "$area")"
  [ -n "$list" ] || continue
  count="$(printf '%s\n' "$list" | grep -c .)"
  echo "## $area ($count files)"
  printf '%s\n' "$list" | sed -n '1,8s/^/  /p'
  [ "$count" -le 8 ] || echo "  … $((count - 8)) more"
done
echo

echo "## Commits (no merges)"
# -n instead of `| head`: head exiting early kills git log with SIGPIPE, which pipefail turns into an exit.
git log --no-merges -n 40 --format='  %h %s' "$base..$ref"
echo

if [ -n "$(files library)" ] || [ -n "$(files protocol)" ]; then
  verdict=full
  reason="library or protocol code changed; apps only get it from Maven Central"
elif [ -n "$(files desktop)" ]; then
  verdict=desktop
  reason="only the desktop app changed; no library change to publish"
elif [ -n "$(files ios)" ]; then
  verdict=ios
  reason="only the iOS SDK changed; the tag ships it through SPM, so skip Maven and the desktop installers"
elif [ -n "$(files shared-build)" ]; then
  verdict=review
  reason="shared build files changed; check whether they alter the published library or the desktop app"
else
  verdict=none
  reason="docs, sample, tests, CI, packaging tooling or wrapper packages only; no native SDK or desktop change"
fi

echo "VERDICT: $verdict"
echo "Reason: $reason"
if [ "$verdict" != review ] && [ -n "$(files shared-build)" ]; then
  echo "Check: shared build files changed too; confirm they don't change the published library."
fi
if [ "$verdict" != ios ] && [ -n "$(files ios)" ]; then
  echo "Note: the iOS SDK changed too; it ships with the tag, so mention it in the notes."
fi
if [ -n "$protocol_version_change" ]; then
  echo "WARNING: InspectorProtocol.VERSION changed:"
  printf '%s\n' "$protocol_version_change" | sed 's/^/  /'
  echo "  Apps and the desktop app must both update; say so under Behavior changes."
fi

# Wrappers have their own semver and prefixed tags, so compare each against its own last tag.
echo
echo "## Wrapper packages"
wrapper() { # name dir tag_prefix version
  last="$(git tag --sort=-v:refname | grep -E "^$3[0-9]+\.[0-9]+\.[0-9]+$" | head -n 1 || true)"
  if [ -z "$last" ]; then
    echo "  $1 $4: never released (/release $1 $4)"
    return
  fi
  count="$(git diff --name-only "$last" "$ref" -- "$2" | grep -c . || true)"
  if [ "$count" -eq 0 ]; then
    echo "  $1: no change since $last"
  else
    echo "  $1: $count files changed since $last; package version on $ref is $4 (/release $1 <version>)"
  fi
}
flutter_version="$(git show "$ref:dari-flutter/pubspec.yaml" 2> /dev/null | sed -n 's/^version: *//p' || true)"
rn_version="$(git show "$ref:dari-react-native/package.json" 2> /dev/null | sed -n 's/^  "version": "\(.*\)",/\1/p' || true)"
[ -z "$flutter_version" ] || wrapper flutter dari-flutter dari_flutter-v "$flutter_version"
[ -z "$rn_version" ] || wrapper react-native dari-react-native react-native-dari-v "$rn_version"

# No grep -q for the same reason: it stops reading at the first match.
if [ "$verdict" != none ] && git log --no-merges --format='%s' "$base..$ref" | grep -iE '^feat(\(|:|!)' > /dev/null; then
  echo "Note: feat commits present; consider a minor bump instead of a patch."
fi
