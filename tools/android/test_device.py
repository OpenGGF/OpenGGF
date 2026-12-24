"""Run with python3 -m unittest discover -s tools/android -p test_device.py."""

import unittest
from unittest import mock

import device


class DeviceTest(unittest.TestCase):
    def test_reads_the_app_in_front(self):
        self.assertEqual("com.openggf.android", device.foreground(
            "  topResumedActivity=ActivityRecord{88a9c61 u0 com.openggf.android/.MainActivity t18847}\n"))
        self.assertEqual("com.example.mail", device.foreground(
            "    mResumedActivity: ActivityRecord{1f u0 com.example.mail/.Inbox t3}\n"))
        self.assertEqual("", device.foreground("nothing resumed"))

    def test_only_openggf_packages_count_as_the_app(self):
        self.assertTrue(device.is_openggf("com.openggf.android"))
        self.assertTrue(device.is_openggf("com.openggf.android.dev"))
        self.assertFalse(device.is_openggf("com.openggf.androidother"))
        self.assertFalse(device.is_openggf(""))

    def test_treats_an_unknown_lock_state_as_locked(self):
        self.assertFalse(device.is_locked("User (current): trustManaged=0, deviceLocked=0", ""))
        self.assertTrue(device.is_locked("User (current): trustManaged=0, deviceLocked=1", ""))
        self.assertTrue(device.is_locked('User "A": deviceLocked=0\nUser "B" (current): deviceLocked=1', ""))
        self.assertFalse(device.is_locked("", "isKeyguardShowing=false"))
        self.assertTrue(device.is_locked("", ""))

    def test_lists_label_centres(self):
        xml = ('<node text="Use this folder" content-desc="" bounds="[100,200][300,260]" />'
               '<node text="" content-desc="More &amp; more" bounds="[0,0][10,10]" />'
               '<node text="" content-desc="" bounds="[0,0][10,10]" />')
        self.assertEqual([(200, 230, "Use this folder"), (5, 5, "More & more")], list(device.labels(xml)))

    def test_reports_crashes_but_not_ordinary_exits(self):
        info = """ApplicationExitInfo #0:
          timestamp=2026-12-24 00:50:14.401 pid=1 realUid=1
          process=com.openggf.android reason=16 (PACKAGE UPDATED) subreason=0 (UNKNOWN) status=0
          importance=400 description=stop due to installPackageLI state=empty trace=null
        ApplicationExitInfo #1:
          timestamp=2026-12-23 10:00:00.000 pid=2 realUid=1
          process=com.openggf.android reason=4 (APP CRASH(EXCEPTION)) subreason=0 (UNKNOWN) status=0
          importance=100 description=crash state=empty trace=null"""
        self.assertEqual(["2026-12-23 10:00:00.000 com.openggf.android crash: crash"], device.bad_exits(info))

    def test_slides_the_pad_before_holding_it(self):
        self.assertEqual("input motionevent DOWN 400 1000; input motionevent MOVE 350 1000; "
                         "input motionevent MOVE 300 1000; sleep 2; input motionevent UP 300 1000",
                         device.stick_script(400, 1000, "left", 2, 100))

    def test_holds_one_key_or_several_together(self):
        self.assertEqual("input keyevent --duration 150 KEYCODE_ENTER", device.key_script("enter", 150))
        self.assertEqual("input keycombination -t 900 KEYCODE_DPAD_RIGHT KEYCODE_SPACE",
                         device.key_script("right+space", 900))
        with self.assertRaises(ValueError):
            device.key_script("right; reboot", 100)

    def test_sends_and_saves_nothing_when_another_app_is_in_front(self):
        phone = device.Device.__new__(device.Device)
        phone.command = ["adb", "-s", "phone"]
        replies = {"dumpsys trust": "(current): deviceLocked=0", "dumpsys window": "",
                   "dumpsys activity activities":
                       "topResumedActivity=ActivityRecord{1 u0 com.example.mail/.Inbox t3}"}
        phone.shell = lambda command, timeout=60: replies[command]
        args = device.build_parser().parse_args(["shot", "unused.png"])
        with mock.patch("subprocess.run") as run, self.assertRaisesRegex(RuntimeError, "Nothing was sent"):
            args.run(phone, args)
        run.assert_not_called()


if __name__ == "__main__":
    unittest.main()
