#!/usr/bin/env python3
"""Did a Claude run stop on the subscription's usage limit? Reads claude-code-action's execution file.

    claude-limit.py <execution_file> [--now EPOCH]

When the run hit the limit, prints one compact JSON line and exits 0:

    {"message": "You've hit your 5-hour limit · resets 5:50pm (UTC)", "reset": 1798307400}

`reset` is the epoch second after which a retry should work: the time in the message plus a
5-minute margin, or 5 hours from now when the message has no time this script can read. Otherwise
prints nothing and exits 1 (also for a missing or unreadable file).

At the limit the CLI makes no API call: it ends the session with a synthetic assistant message
(model "<synthetic>") and a result with is_error true, 0 tokens and terminal_reason "api_error".
claude-code-action then fails with "--json-schema was provided but Claude did not return
structured_output", which says nothing about the cause. See .github/README.md ("Claude usage limit").
"""
import json
import re
import sys
import time
from datetime import datetime, timedelta, timezone

try:
    from zoneinfo import ZoneInfo
except ImportError:  # Python < 3.9: only UTC is understood
    ZoneInfo = None

LIMIT = re.compile(r"hit your [\w -]*limit", re.IGNORECASE)
RESETS = re.compile(r"resets\s+(?P<when>[^()]+?)\s*(?:\((?P<tz>[^)]+)\))?\s*$", re.IGNORECASE)
MARGIN = 5 * 60
FALLBACK = 5 * 3600
TIME_FORMATS = ["%I:%M%p", "%I%p", "%H:%M"]
# The year goes in front before parsing: Python 3.15 refuses a day of month without a year.
DATE_FORMATS = ["%Y %b %d, %I:%M%p", "%Y %b %d, %I%p", "%Y %b %d at %I:%M%p", "%Y %b %d at %I%p", "%Y %b %d %I:%M%p", "%Y %b %d %I%p"]


def texts(entries):
    """Result texts of failed runs and synthetic assistant messages: what the CLI says at the limit."""
    for e in entries:
        if not isinstance(e, dict):
            continue
        if e.get("type") == "result" and e.get("is_error") and isinstance(e.get("result"), str):
            yield e["result"]
        msg = e.get("message") if e.get("type") == "assistant" else None
        if isinstance(msg, dict) and msg.get("model") == "<synthetic>":
            for c in msg.get("content") or []:
                if isinstance(c, dict) and c.get("type") == "text" and isinstance(c.get("text"), str):
                    yield c["text"]


def zone(name):
    name = (name or "UTC").strip()
    if name.upper() in ("UTC", "GMT", "Z"):
        return timezone.utc
    if ZoneInfo is None:
        return None
    try:
        return ZoneInfo(name)
    except Exception:
        return None


def reset_epoch(message, now):
    """When the limit resets, from 'resets 5:50pm (UTC)' or 'resets Dec 24, 5pm (Europe/Warsaw)'."""
    m = RESETS.search(message.split("\n")[0])
    tz = zone(m.group("tz")) if m else None
    if not m or tz is None:
        return None
    when = re.sub(r"\s+", " ", m.group("when").strip()).replace(".", "")
    local_now = datetime.fromtimestamp(now, tz)
    for fmt in TIME_FORMATS:
        try:
            t = datetime.strptime(when.upper(), fmt)
        except ValueError:
            continue
        at = local_now.replace(hour=t.hour, minute=t.minute, second=0, microsecond=0)
        if at.timestamp() < now - MARGIN:  # already past today: tomorrow
            at += timedelta(days=1)
        return int(at.timestamp())
    for fmt in DATE_FORMATS:
        try:
            t = datetime.strptime(f"{local_now.year} " + when.title().replace(" At ", " at "), fmt)
        except ValueError:
            continue
        at = datetime(local_now.year, t.month, t.day, t.hour, t.minute, tzinfo=tz)
        if at.timestamp() < now - 86400:  # "Jan 2" read on Dec 30: next year
            at = at.replace(year=local_now.year + 1)
        return int(at.timestamp())
    return None


def main(argv):
    if not argv:
        print(__doc__.strip().split("\n")[2].strip(), file=sys.stderr)
        return 2
    now = int(time.time())
    if "--now" in argv:
        now = int(argv[argv.index("--now") + 1])
    try:
        with open(argv[0], encoding="utf-8") as f:
            entries = json.load(f)
    except (OSError, ValueError):
        return 1
    if isinstance(entries, dict):
        entries = [entries]
    if not isinstance(entries, list):
        return 1
    for text in texts(entries):
        line = text.strip().split("\n")[0]
        if LIMIT.search(line):
            reset = reset_epoch(line, now)
            reset = reset + MARGIN if reset is not None else now + FALLBACK
            print(json.dumps({"message": line[:200], "reset": reset}, ensure_ascii=False, separators=(",", ":")))
            return 0
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
