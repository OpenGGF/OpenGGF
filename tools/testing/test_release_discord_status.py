import unittest

from tools.testing.discord_issue_status import MESSAGE_LIMIT, event_message, release_messages


def issue(number=7, title="Tails is green", labels=("bug",), state="open"):
    return {"number": number, "title": title, "state": state, "labels": [{"name": name} for name in labels]}


class DiscordIssueStatusTest(unittest.TestCase):
    link = "[#7](<https://github.com/OpenGGF/OpenGGF/issues/7>)"

    def test_announces_new_issues_and_only_the_ready_label(self):
        self.assertEqual(f"🆕 New: {self.link} Tails is green",
                         event_message({"action": "opened", "issue": issue()}))
        ready = {"action": "labeled", "label": {"name": "fixed in next update"}}
        self.assertEqual(f"🔧 Fixed in the next update: {self.link} Tails is green",
                         event_message({**ready, "issue": issue()}))
        self.assertIn("Coming in the next update", event_message({**ready, "issue": issue(labels=("enhancement",))}))
        self.assertIsNone(event_message({**ready, "issue": issue(state="closed")}))
        self.assertIsNone(event_message({"action": "labeled", "label": {"name": "in progress"}, "issue": issue()}))

    def test_a_title_cannot_add_links_or_formatting(self):
        text = event_message({"action": "opened", "issue": issue(title="**Hi**\n[x](https://bad.example) @everyone")})
        self.assertNotIn("\n", text)
        self.assertNotIn("https://bad", text)
        self.assertIn(r"\*\*Hi\*\* \[x\]\(", text)

    def test_a_release_lists_every_issue_once_within_the_message_limit(self):
        issues = [issue(number, "🦔" * 90) for number in range(40, 0, -1)]
        issues.append({**issue(99), "pull_request": {}})
        messages = release_messages("0.8.20261230", issues)
        self.assertTrue(messages[0].startswith("🎉 Out now in **0.8.20261230**:\n- [#1]("))
        self.assertGreater(len(messages), 1)
        self.assertTrue(all(len(m.encode("utf-16-le")) // 2 <= MESSAGE_LIMIT for m in messages))
        joined = "\n".join(messages)
        self.assertTrue(all(joined.count(f"[#{number}](") == 1 for number in range(1, 41)))
        self.assertNotIn("#99", joined)
        self.assertEqual([], release_messages("0.8.20261230", []))
        with self.assertRaises(SystemExit):
            release_messages("next", issues)


if __name__ == "__main__":
    unittest.main()
