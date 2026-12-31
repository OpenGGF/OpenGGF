#!/usr/bin/env python3
"""Tell the Discord bugs channel what happened to an issue, one line each.

Run by .github/workflows/discord-issues.yml. An issue event announces a new issue or one labelled
"fixed in next update". A manual run with a version lists everything carrying that label as out now,
so run it after publishing and before moving the issues to "fixed".

Inputs: GITHUB_EVENT_NAME, GITHUB_EVENT_PATH, DISCORD_WEBHOOK_URL, and GITHUB_TOKEN for a release.
"""
import json
import os
from pathlib import Path
import re
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen

ISSUES = "https://github.com/OpenGGF/OpenGGF/issues/"
READY = "fixed in next update"
MESSAGE_LIMIT = 2000
SUPPRESS_EMBEDS = 1 << 2


def line(issue):
    """Titles come from anyone. Keep them to plain text, with only our own link clickable."""
    title = " ".join(str(issue["title"]).split())[:200]
    title = re.sub(r"([\\*_~`|<>\[\]()#])", r"\\\1", title).replace("://", ":\u200b//")
    number = int(issue["number"])
    return f"[#{number}](<{ISSUES}{number}>) {title}"


def event_message(event):
    issue = event["issue"]
    if event["action"] == "opened":
        return f"🆕 New: {line(issue)}"
    if event["action"] == "labeled" and event["label"]["name"] == READY and issue["state"] == "open":
        labels = {label["name"] for label in issue["labels"]}
        return f"🔧 {'Fixed' if 'bug' in labels else 'Coming'} in the next update: {line(issue)}"
    return None


def release_messages(version, issues):
    if not re.fullmatch(r"\d+(\.\d+){1,3}", version):
        raise SystemExit("Give the released version, such as 0.8.20261229.1.")
    issues = sorted((i for i in issues if "pull_request" not in i), key=lambda i: i["number"])
    if not issues:
        return []
    messages = [f"🎉 Out now in **{version}**:"]
    for issue in issues:
        entry = f"\n- {line(issue)}"
        # Discord counts UTF-16 units.
        if len((messages[-1] + entry).encode("utf-16-le")) // 2 > MESSAGE_LIMIT:
            messages.append(entry.lstrip())
        else:
            messages[-1] += entry
    return messages


def ready_issues(token):
    found, page = [], 1
    while True:
        query = urlencode({"labels": READY, "state": "all", "per_page": 100, "page": page})
        request = Request(f"https://api.github.com/repos/OpenGGF/OpenGGF/issues?{query}", headers={
            "Accept": "application/vnd.github+json", "Authorization": f"Bearer {token}",
            "User-Agent": "OpenGGF issue notifier"})
        with urlopen(request, timeout=15) as response:
            batch = json.load(response)
        found += batch
        if len(batch) < 100:
            return found
        page += 1


def post(webhook, message):
    endpoint = urlsplit(webhook)
    if (endpoint.scheme != "https" or endpoint.netloc != "discord.com"
            or not endpoint.path.startswith("/api/webhooks/")):
        raise SystemExit("Set DISCORD_FEEDBACK_WEBHOOK_URL to the Discord channel webhook URL.")
    payload = {"username": "OpenGGF", "content": message, "flags": SUPPRESS_EMBEDS,
               "allowed_mentions": {"parse": []}}
    request = Request(webhook, data=json.dumps(payload).encode(), headers={
        "Content-Type": "application/json", "User-Agent": "OpenGGF issue notifier"})
    try:
        with urlopen(request, timeout=15):
            pass
    except HTTPError as error:
        raise SystemExit(f"Discord rejected the notification (HTTP {error.code}).")
    except (URLError, TimeoutError):
        raise SystemExit("Could not deliver the Discord notification.")


def main():
    event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    if os.environ["GITHUB_EVENT_NAME"] == "workflow_dispatch":
        messages = release_messages(event["inputs"]["version"], ready_issues(os.environ["GITHUB_TOKEN"]))
    else:
        messages = [message for message in [event_message(event)] if message]
    for message in messages:
        post(os.environ["DISCORD_WEBHOOK_URL"], message)
    print(f"Sent {len(messages)} message(s).")


if __name__ == "__main__":
    main()
