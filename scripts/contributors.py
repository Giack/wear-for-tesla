#!/usr/bin/env python3
"""Refresh the contributors list from the GitHub Contributors API.

Rewrites only the block between ``<!-- contributors:start -->`` and
``<!-- contributors:end -->`` in README.md and docs/contributors.md. Bots are left out, external
contributors come first and the maintainer last. Standard library only.

The token comes from GITHUB_TOKEN or GH_TOKEN (optional for a public repository, but it lifts the
rate limit). If the API cannot be reached the committed files stay as they are and the exit code is 0,
so a site build never breaks because of it.

Usage: contributors.py [--summary FILE]
  --summary FILE  write a Markdown note of the logins added and removed (used for the PR body).
                  The file is written only when the set of logins changed, not for new counts.
"""
from __future__ import annotations

import json
import os
import re
import sys
import urllib.error
import urllib.request

REPO = os.environ.get("GITHUB_REPOSITORY") or "Giack/wear-for-tesla"
MAINTAINER = "Giack"
START = "<!-- contributors:start -->"
END = "<!-- contributors:end -->"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
API = "https://api.github.com/"
MAX_PAGES = 20
LOGIN_RE = re.compile(r"[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})")
TARGETS = ("README.md", os.path.join("docs", "contributors.md"))


def valid_login(login):
    return isinstance(login, str) and LOGIN_RE.fullmatch(login) is not None


def is_bot(entry):
    login = entry.get("login") or ""
    return entry.get("type") == "Bot" or login.endswith("[bot]")


def people(entries):
    """Keep (login, contributions) for real accounts: no bots, no anonymous entries."""
    out = []
    for e in entries:
        if not isinstance(e, dict):
            continue
        login = e.get("login")
        if not valid_login(login) or is_bot(e):
            continue
        n = e.get("contributions")
        out.append((login, n if isinstance(n, int) and not isinstance(n, bool) else 0))
    return out


def login_diff(old, new):
    """(added, removed) between two login lists, each in order, ignoring counts."""
    old_set, new_set = set(old), set(new)
    added = [l for l in new if l not in old_set]
    removed = [l for l in old if l not in new_set]
    return added, removed


def ordered(pairs):
    """Everyone but the maintainer first (most contributions, then name), the maintainer last."""
    others = [p for p in pairs if p[0].lower() != MAINTAINER.lower()]
    owner = [p for p in pairs if p[0].lower() == MAINTAINER.lower()]
    others.sort(key=lambda p: (-p[1], p[0].lower()))
    return others + owner


def render_block(pairs):
    lines = ["- [@{0}](https://github.com/{0}) · {1}".format(login, n) for login, n in pairs]
    return "\n".join(lines)


def replace_block(text, block):
    """Return text with the marked block replaced, or None when the markers are missing."""
    start = text.find(START)
    end = text.find(END)
    if start == -1 or end == -1 or end < start:
        return None
    head = text[: start + len(START)]
    tail = text[end:]
    return "{0}\n{1}\n{2}".format(head, block, tail)


def logins_in_block(text):
    """Logins listed in the marked block, in order. Empty if there are no markers."""
    start = text.find(START)
    end = text.find(END)
    if start == -1 or end == -1 or end < start:
        return []
    found = []
    for line in text[start + len(START): end].splitlines():
        line = line.strip()
        if line.startswith("- [@") and "]" in line:
            found.append(line[len("- [@"): line.index("]")])
    return found


def fetch(token):
    entries = []
    for page in range(1, MAX_PAGES + 1):
        url = "{0}repos/{1}/contributors?per_page=100&page={2}".format(API, REPO, page)
        if not url.startswith(API):
            raise ValueError("unexpected URL")
        req = urllib.request.Request(url, headers={
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "wear-for-tesla-contributors-script",
        })
        if token:
            req.add_header("Authorization", "Bearer " + token)
        with urllib.request.urlopen(req, timeout=20) as resp:
            batch = json.load(resp)
        if not isinstance(batch, list):
            raise ValueError("unexpected API response")
        entries.extend(batch)
        if len(batch) < 100:
            break
    return entries


def warn(message):
    if os.environ.get("GITHUB_ACTIONS"):
        print("::warning::" + message)
    else:
        print("warning: " + message, file=sys.stderr)


def main(argv):
    summary_path = None
    if "--summary" in argv:
        i = argv.index("--summary")
        if i + 1 >= len(argv):
            print("--summary needs a file", file=sys.stderr)
            return 2
        summary_path = argv[i + 1]

    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    try:
        pairs = ordered(people(fetch(token)))
    except (urllib.error.URLError, OSError, ValueError, TypeError, AttributeError) as exc:
        # Never print the request: only the exception class, which cannot hold the token.
        warn("contributors API unavailable ({0}); keeping the committed lists".format(type(exc).__name__))
        return 0
    if not pairs:
        warn("contributors API returned nobody; keeping the committed lists")
        return 0

    block = render_block(pairs)
    new_logins = [p[0] for p in pairs]
    added, removed = [], []
    for rel in TARGETS:
        path = os.path.join(ROOT, rel)
        try:
            with open(path, encoding="utf-8") as fh:
                text = fh.read()
        except OSError:
            warn("{0} not found; skipped".format(rel))
            continue
        updated = replace_block(text, block)
        if updated is None:
            warn("{0} has no contributors markers; skipped".format(rel))
            continue
        old = logins_in_block(text)
        add, rem = login_diff(old, new_logins)
        added += [l for l in add if l not in added]
        removed += [l for l in rem if l not in removed]
        if updated != text:
            with open(path, "w", encoding="utf-8") as fh:
                fh.write(updated)
            print("updated " + rel)
        else:
            print("unchanged " + rel)

    # The summary exists only when the set of logins changed: a count-only change is not worth a PR.
    if summary_path and (added or removed):
        lines = []
        if added:
            lines.append("Added: " + ", ".join("`{0}`".format(l) for l in added))
        if removed:
            lines.append("Removed: " + ", ".join("`{0}`".format(l) for l in removed))
        with open(summary_path, "w", encoding="utf-8") as fh:
            fh.write("\n\n".join(lines) + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
