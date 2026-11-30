"""Unit tests for the pure parts of contributors.py. Run: python3 scripts/test_contributors.py"""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import contributors as c  # noqa: E402

API = [
    {"login": "Giack", "type": "User", "contributions": 35},
    {"login": "dependabot[bot]", "type": "Bot", "contributions": 6},
    {"login": "SantiagoAgudelo369", "type": "User", "contributions": 1},
    {"login": "other", "type": "User", "contributions": 4},
    {"login": "ghost-bot[bot]", "type": "User", "contributions": 9},
    {"type": "Anonymous", "contributions": 2},
]


class BotFilter(unittest.TestCase):
    def test_bots_and_anonymous_dropped(self):
        logins = [p[0] for p in c.people(API)]
        self.assertEqual(sorted(logins), ["Giack", "SantiagoAgudelo369", "other"])

    def test_bot_by_type_without_suffix(self):
        self.assertTrue(c.is_bot({"login": "x", "type": "Bot"}))


class Hardening(unittest.TestCase):
    def test_invalid_logins_and_junk_entries_dropped(self):
        junk = [None, "x", 3, {"login": "bad login", "contributions": 1},
                {"login": "-lead", "contributions": 1}, {"login": "a" * 40, "contributions": 1},
                {"login": "ok", "contributions": "NaN"}, {"login": ["x"]}]
        self.assertEqual(c.people(junk), [("ok", 0)])

    def test_valid_login(self):
        self.assertTrue(c.valid_login("a-b1"))
        self.assertFalse(c.valid_login("a[bot]"))
        self.assertFalse(c.valid_login(""))
        self.assertFalse(c.valid_login(None))


class LoginDiff(unittest.TestCase):
    def test_counts_only_is_no_change(self):
        self.assertEqual(c.login_diff(["a", "Giack"], ["a", "Giack"]), ([], []))

    def test_added_and_removed(self):
        self.assertEqual(c.login_diff(["a", "Giack"], ["b", "Giack"]), (["b"], ["a"]))

    def test_order_change_is_no_change(self):
        self.assertEqual(c.login_diff(["a", "b"], ["b", "a"]), ([], []))


class Ordering(unittest.TestCase):
    def test_maintainer_last_others_by_contributions(self):
        self.assertEqual(
            c.ordered(c.people(API)),
            [("other", 4), ("SantiagoAgudelo369", 1), ("Giack", 35)],
        )

    def test_maintainer_match_is_case_insensitive(self):
        self.assertEqual(c.ordered([("giack", 3), ("a", 1)])[-1][0], "giack")

    def test_ties_sorted_by_name(self):
        self.assertEqual([p[0] for p in c.ordered([("b", 1), ("a", 1)])], ["a", "b"])


class Block(unittest.TestCase):
    TEXT = "# T\n\n{0}\nold\n{1}\n\nafter\n".format(c.START, c.END)

    def test_render(self):
        self.assertEqual(
            c.render_block([("a", 2)]), "- [@a](https://github.com/a) · 2"
        )

    def test_replace_only_between_markers(self):
        out = c.replace_block(self.TEXT, "NEW")
        self.assertEqual(out, "# T\n\n{0}\nNEW\n{1}\n\nafter\n".format(c.START, c.END))

    def test_replace_is_idempotent(self):
        once = c.replace_block(self.TEXT, "NEW")
        self.assertEqual(c.replace_block(once, "NEW"), once)

    def test_noop_when_markers_missing(self):
        self.assertIsNone(c.replace_block("no markers here\n", "NEW"))
        self.assertIsNone(c.replace_block("{0}\nonly start\n".format(c.START), "NEW"))

    def test_noop_when_markers_reversed(self):
        self.assertIsNone(c.replace_block("{0}\nx\n{1}\n".format(c.END, c.START), "NEW"))

    def test_logins_roundtrip(self):
        block = c.render_block([("a", 2), ("Giack", 5)])
        text = c.replace_block(self.TEXT, block)
        self.assertEqual(c.logins_in_block(text), ["a", "Giack"])
        self.assertEqual(c.logins_in_block("nothing"), [])


if __name__ == "__main__":
    unittest.main()
