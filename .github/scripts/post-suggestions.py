#!/usr/bin/env python3
"""Posts the fix agent's local edits as one-click GitHub "suggested changes" (agent-pr-fix.yml,
suggest mode). Used for PRs that touch .github/workflows/, which the agent can't push: the owner
commits the suggestions from the PR page.

    post-suggestions.py <base-sha>

<base-sha> is the PR head the agent started from; the working tree holds its edits (committed or
not). Each diff hunk becomes a review comment with a ```suggestion block on the PR head's lines.
Hunks GitHub can't anchor (lines outside the PR's diff, deleted files) are posted together in one
PR comment as a diff to apply by hand.

Env: REPO, PR, GH_TOKEN, SUGGEST_PRINT_ONLY ("true": print the API calls, post nothing),
SUGGEST_DIFF (optional: a file holding `git diff -U0 <base-sha>` taken elsewhere; then there is no
working tree here, and the base file contents come from the contents API at <base-sha>).
Prints a JSON summary: {"posted": [urls], "fallback": n}.
"""
import json
import os
import re
import subprocess
import sys
import urllib.parse

MAX_SUGGESTIONS = 30
REPO = os.environ["REPO"]
PR = os.environ["PR"]
PRINT_ONLY = os.environ.get("SUGGEST_PRINT_ONLY") == "true"
DIFF_FILE = os.environ.get("SUGGEST_DIFF", "")


def run(*args, check=True, stdin=None):
    return subprocess.run(args, check=check, capture_output=True, text=True, input=stdin)


def gh_api(endpoint, fields):
    """POSTs JSON to the REST API; returns the response dict, or None on failure."""
    if PRINT_ONLY:
        print(f"would POST {endpoint}: {json.dumps(fields)}", file=sys.stderr)
        return {"html_url": f"https://github.com/{REPO}/pull/{PR}#fake"}
    res = run("gh", "api", "-X", "POST", endpoint, "--input", "-", check=False, stdin=json.dumps(fields))
    if res.returncode != 0:
        print(f"::notice::{endpoint} rejected: {res.stderr.strip()[:200]}", file=sys.stderr)
        return None
    return json.loads(res.stdout)


def base_lines(base, path):
    """The lines of `path` at the PR head the agent started from."""
    if not DIFF_FILE:
        return run("git", "show", f"{base}:{path}", check=False).stdout.splitlines()
    if path.startswith("/") or ".." in path.split("/"):
        return []   # the diff is data from the agent's job: never turn it into another API path
    res = run("gh", "api", "-H", "Accept: application/vnd.github.raw+json",
              f"repos/{REPO}/contents/{urllib.parse.quote(path)}?ref={base}", check=False)
    return res.stdout.splitlines() if res.returncode == 0 else []


def fence(lines):
    """A backtick fence longer than any run of backticks in the content."""
    longest = max((len(m) for line in lines for m in re.findall(r"`+", line)), default=0)
    return "`" * max(3, longest + 1)


def parse_hunks(diff):
    """Yields (path, old_start, old_len, new_lines, raw_hunk) for every hunk of a -U0 diff."""
    path, hunk, header = None, None, None
    for line in diff.splitlines():
        if line.startswith("diff --git"):
            if hunk:
                yield hunk
            hunk, path = None, None
        elif line.startswith("+++ "):
            path = None if line == "+++ /dev/null" else line[6:]
        elif line.startswith("@@"):
            if hunk:
                yield hunk
            m = re.match(r"@@ -(\d+)(?:,(\d+))? \+\d+(?:,\d+)? @@", line)
            old_start, old_len = int(m.group(1)), int(m.group(2) or 1)
            hunk = [path, old_start, old_len, [], [line]]
        elif hunk is not None and line[:1] in "+-\\":
            if line.startswith("+"):
                hunk[3].append(line[1:])
            hunk[4].append(line)
    if hunk:
        yield hunk


def main():
    base = sys.argv[1]
    if DIFF_FILE:
        try:
            with open(DIFF_FILE, encoding="utf-8", errors="replace") as f:
                diff = f.read()
        except OSError:
            diff = ""
    else:
        # Include new files the agent created but didn't stage.
        run("git", "add", "--intent-to-add", "--all", check=False)
        diff = run("git", "diff", "-U0", "--no-color", "--no-ext-diff", base).stdout
    posted, fallback = [], []

    for path, old_start, old_len, new_lines, raw in parse_hunks(diff):
        if len(posted) >= MAX_SUGGESTIONS or path is None:
            fallback.append((path or "(deleted file)", raw))
            continue
        original = base_lines(base, path)
        if old_len == 0:
            # Pure insertion after line old_start (0 = top of file): anchor on a neighbouring line
            # and keep it in the suggestion.
            if not original:
                fallback.append((path, raw))   # a new file: nothing on the head to anchor to
                continue
            if old_start == 0:
                start = end = 1
                body_lines = new_lines + [original[0]]
            else:
                start = end = old_start
                body_lines = [original[old_start - 1]] + new_lines
        else:
            start, end = old_start, old_start + old_len - 1
            body_lines = new_lines   # empty = delete those lines
        f = fence(body_lines)
        fields = {
            "body": f"**Suggested fix** (fix agent, suggest mode)\n\n{f}suggestion\n"
                    + "".join(l + "\n" for l in body_lines) + f"{f}",
            "commit_id": base, "path": path, "line": end, "side": "RIGHT",
        }
        if start < end:
            fields.update(start_line=start, start_side="RIGHT")
        res = gh_api(f"repos/{REPO}/pulls/{PR}/comments", fields)
        if res:
            posted.append(res.get("html_url"))
        else:
            fallback.append((path, raw))

    if fallback:
        parts = ["**Suggested changes that can't be attached to the PR's lines** (new files, or lines "
                 "outside the PR's diff). Make these edits by hand:\n"]
        for path, raw in fallback:
            body = "\n".join(raw)
            f = fence(body.splitlines())
            parts.append(f"`{path}`\n{f}diff\n{body}\n{f}")
        gh_api(f"repos/{REPO}/issues/{PR}/comments", {"body": "\n".join(parts)})

    print(json.dumps({"posted": posted, "fallback": len(fallback)}))


if __name__ == "__main__":
    main()
