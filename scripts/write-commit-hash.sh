#!/bin/sh
# Writes the short hash of HEAD to app/commit-hash.txt, where the build picks it up for the About dialog.
set -eu
cd "$(git rev-parse --show-toplevel)"
git rev-parse --short HEAD > app/commit-hash.txt
