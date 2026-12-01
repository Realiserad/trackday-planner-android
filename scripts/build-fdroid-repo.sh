#!/bin/sh
# Builds the app's F-Droid repository, as published on GitHub Pages.
#
# Usage: scripts/build-fdroid-repo.sh APK_DIR OUT_DIR
#
#   APK_DIR  Directory with the signed APKs of every release to put in the repository.
#   OUT_DIR  Directory to write the website to; it must not exist. The repository is OUT_DIR/repo.
#
# Needs fdroidserver (`fdroid`), a JDK and the Android SDK (ANDROID_HOME), and the environment variables
#
#   REPO_KEYSTORE           Path to the PKCS12 keystore with the repo signing key, alias trackday-planner-repo.
#   REPO_KEYSTORE_PASSWORD  Its password.
set -eu

if [ $# -ne 2 ]; then
    echo "Usage: $0 APK_DIR OUT_DIR" >&2
    exit 2
fi
apk_dir=$(realpath "$1")
out_dir=$(realpath -m "$2")
: "${REPO_KEYSTORE:?REPO_KEYSTORE must be the path to the repo keystore}"
: "${REPO_KEYSTORE_PASSWORD:?REPO_KEYSTORE_PASSWORD must be set}"
if [ -e "$out_dir" ]; then
    echo "$out_dir already exists" >&2
    exit 1
fi

root=$(cd "$(dirname "$0")/.." && pwd)
app_id=org.stormhub.trackdayplanner
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

mkdir -p "$work/repo" "$work/metadata/$app_id"
cp "$apk_dir"/*.apk "$work/repo/"
cp "$root/fdroid/config.yml" "$work/"
chmod 600 "$work/config.yml"
cp "$root/fdroid/metadata/$app_id.yml" "$work/metadata/"
cp -R "$root/fastlane/metadata/android/." "$work/metadata/$app_id/"
cp "$root/fastlane/metadata/android/en-US/images/icon.png" "$work/icon.png"
cp "$REPO_KEYSTORE" "$work/repo.p12"

(cd "$work" && fdroid update --pretty)

mkdir -p "$out_dir"
cp -R "$work/repo" "$out_dir/repo"
# fdroidserver also makes a web page for the repository; only the repository is published.
rm "$out_dir/repo/index.html" "$out_dir/repo/index.css" "$out_dir/repo/index.png"
