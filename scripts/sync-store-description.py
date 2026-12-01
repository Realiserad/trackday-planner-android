#!/usr/bin/env python3
"""Writes the English store description for F-Droid from README.md.

fastlane/metadata/android/en-US/full_description.txt is generated from README.md: paragraphs stay paragraphs,
"- " lists become <ul>, and links, `code`, *italics* and **bold** become the HTML that F-Droid allows. The Swedish
description in sv-SE/full_description.txt is a translation of it and is kept up to date by hand.

Usage:
  scripts/sync-store-description.py               Write the English description.
  scripts/sync-store-description.py --check       Fail if the English description doesn't match README.md.
  scripts/sync-store-description.py --pre-commit  Write the English description, and fail if README.md is staged
                                                  without the Swedish description.
"""

import html
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
README = ROOT / "README.md"
ENGLISH = ROOT / "fastlane/metadata/android/en-US/full_description.txt"
SWEDISH = ROOT / "fastlane/metadata/android/sv-SE/full_description.txt"


def inline(text):
    text = html.escape(text, quote=False)
    text = re.sub(r"\[([^\]]+)\]\(([^)\s]+)\)", r'<a href="\2">\1</a>', text)
    text = re.sub(r"`([^`]+)`", r"\1", text)
    text = re.sub(r"\*\*([^*]+)\*\*", r"<b>\1</b>", text)
    text = re.sub(r"(?<![*\w])[*_]([^*_]+)[*_](?![*\w])", r"<i>\1</i>", text)
    return text


def render(markdown):
    blocks = []
    for block in re.split(r"\n\s*\n", markdown.strip()):
        lines = [line.strip() for line in block.splitlines() if line.strip()]
        if lines and all(re.match(r"[-*] ", line) for line in lines):
            items = "\n".join(f"<li>{inline(line[2:].strip())}</li>" for line in lines)
            blocks.append(f"<ul>\n{items}\n</ul>")
        else:
            blocks.append(inline(" ".join(re.sub(r"^#+\s*", "", line) for line in lines)))
    return "\n\n".join(blocks) + "\n"


def staged():
    output = subprocess.run(
        ["git", "diff", "--cached", "--name-only"], cwd=ROOT, check=True, capture_output=True, text=True
    ).stdout
    return set(output.split())


def main():
    mode = sys.argv[1] if len(sys.argv) > 1 else None
    if mode not in (None, "--check", "--pre-commit"):
        sys.exit(__doc__)
    description = render(README.read_text(encoding="utf-8"))
    current = ENGLISH.read_text(encoding="utf-8") if ENGLISH.exists() else None
    if mode == "--check":
        if current != description:
            sys.exit(f"{ENGLISH.relative_to(ROOT)} doesn't match README.md; run scripts/sync-store-description.py.")
        return
    if current != description:
        ENGLISH.write_text(description, encoding="utf-8")
        print(f"Updated {ENGLISH.relative_to(ROOT)} from README.md.")
    if mode == "--pre-commit":
        files = staged()
        if "README.md" in files and str(SWEDISH.relative_to(ROOT)) not in files:
            sys.exit(
                f"README.md has changed: update the Swedish translation in {SWEDISH.relative_to(ROOT)} "
                "and commit it together with README.md."
            )


if __name__ == "__main__":
    main()
