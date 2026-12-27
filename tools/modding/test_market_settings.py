import base64
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent / "marketplace"))
import settings


def key(number):
    return base64.b64encode(settings.SPKI + bytes([number]) * 32).decode()


OPEN = (f"url=https://market.example.invalid/mods/\nlistKeys={key(1)},{key(2)}\n"
        f"codeKeys={key(3)},{key(4)}\nredirectHosts=files.example.invalid\n")


class MarketSettings(unittest.TestCase):
    def test_the_checked_in_file_is_clear(self):
        settings.load()

    def test_off_and_on(self):
        self.assertFalse(settings.parse("# off\nurl=\r\nlistKeys=\ncodeKeys=\nredirectHosts=\n")["open"])
        opened = settings.parse(OPEN)
        self.assertTrue(opened["open"])
        self.assertEqual("https://market.example.invalid/mods/", opened["url"])

    def test_anything_unclear_is_an_error(self):
        for name, text in {
            "set twice": OPEN + "url=\n",
            "set twice, off first": "url=\n" + OPEN,
            "unknown name": OPEN + "listKey=\n",
            "another separator": OPEN.replace("url=", "url:"),
            "space before the name": OPEN.replace("url=", " url="),
            "space before the value": OPEN.replace("url=", "url= "),
            "space after the value": OPEN.replace("/mods/", "/mods/ "),
            "continued line": OPEN.replace("/mods/", "/mods/\\"),
            "missing": OPEN.replace("redirectHosts=files.example.invalid\n", ""),
            "half filled in": "url=https://market.example.invalid/\nlistKeys=\ncodeKeys=\nredirectHosts=\n",
            "hosts alone": "url=\nlistKeys=\ncodeKeys=\nredirectHosts=files.example.invalid\n",
            "plain HTTP": OPEN.replace("https:", "http:"),
            "not a directory": OPEN.replace("/mods/", "/mods"),
            "credentials": OPEN.replace("//market", "//me@market"),
            "damaged key": OPEN.replace(key(1), key(1)[:-4]),
            "not a key": OPEN.replace(key(1), base64.b64encode(b"x" * 44).decode()),
            "no spare": OPEN.replace(f",{key(2)}", ""),
            "one key for two jobs": OPEN.replace(key(4), key(1)),
            "bad host": OPEN.replace("files.example.invalid", "https://files.example.invalid"),
        }.items():
            with self.subTest(name), self.assertRaises(ValueError):
                settings.parse(text)

    def test_the_builds_take_the_same_addresses_as_the_game(self):
        examples = [line.split(" ", 2) + [""] for line in (settings.ROOT / "src/test/resources/mods/market-addresses.txt")
                    .read_text(encoding="utf-8").splitlines() if not line.startswith("#")]
        self.assertGreater(len(examples), 40)
        for verdict, kind, value, *_ in examples:
            text = (f"url=https://market.example/\nlistKeys={key(1)}\ncodeKeys={key(2)}\nredirectHosts={value}" if kind == "hosts"
                    else f"url={value}\nlistKeys={key(1)}\ncodeKeys={key(2)}\nredirectHosts=")
            with self.subTest(kind=kind, value=value):
                if verdict == "good":
                    self.assertTrue(settings.parse(text, test=True)["open"])
                else:
                    self.assertRaises(ValueError, settings.parse, text, True)

    def test_a_rehearsal_needs_no_spare(self):
        text = f"url=https://localhost:8443/\nlistKeys={key(1)}\ncodeKeys={key(2)}\nredirectHosts="
        self.assertTrue(settings.parse(text, test=True)["open"])


if __name__ == "__main__":
    unittest.main()
