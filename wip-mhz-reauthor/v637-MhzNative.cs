using System;
using System.Collections.Generic;
using System.IO;
using OpenGGF.BizHawk.Headless;

internal static class MhzNativeCold {
    private static int Byte(IGpgxHost h, int offset) { return h.ReadMainRamByte(offset); }
    private static int Word(IGpgxHost h, int offset) {
        return (Byte(h, offset) << 8) | Byte(h, offset + 1);
    }
    private static uint Long(IGpgxHost h, int offset) {
        return ((uint)Word(h, offset) << 16) | (uint)Word(h, offset + 2);
    }
    private static void Press(IGpgxHost h, string name) {
        h.ClearButtons();
        if (name != null) h.SetButton("P1 " + name, true);
        h.Advance();
    }
    private static void Input(IGpgxHost h, string row) {
        string[] keys = { "Up", "Down", "Left", "Right", "Start", "A", "B", "C" };
        if (row.Length != keys.Length) throw new InvalidDataException(row);
        h.ClearButtons();
        for (int i = 0; i < keys.Length; i++) {
            if (row[i] != '.') h.SetButton("P1 " + keys[i], true);
        }
    }
    private static void WaitFor(IGpgxHost h, Func<bool> ready, int budget, string boundary) {
        for (int i = 0; i < budget && !ready(); i++) Press(h, null);
        if (!ready()) throw new InvalidOperationException("Unreached " + boundary);
    }
    private static string Point(IGpgxHost h) {
        int p = S3KRam.PlayerBase;
        return String.Format("hw={0} zoneAct={1:X4} mode={2:X2} char={3} levelFrame={4} P1={5:X4},{6:X4} routine={7:X2} control={8:X2} cam={9:X4},{10:X4} rings={11} lives={12} rng={13:X8}",
            h.CompletedFrame, Word(h, S3KRam.Zone), Byte(h, S3KRam.GameMode),
            Word(h, S3KRam.PlayerMode), Word(h, S3KRam.LevelFrameCounter),
            Word(h, p + S3KRam.OffXPos), Word(h, p + S3KRam.OffYPos),
            Byte(h, p + S3KRam.OffRoutine), Byte(h, p + S3KRam.OffObjectControl),
            Word(h, S3KRam.CameraX), Word(h, S3KRam.CameraY), Word(h, S3KRam.RingCount),
            Byte(h, 0xFE12), Long(h, S3KRam.RngSeed));
    }
    private static int Hp(IGpgxHost h, uint objectRoutine) {
        for (int i = S3KRam.FirstDynamicSlot;
             i < S3KRam.FirstDynamicSlot + S3KRam.DynamicSlotCount; i++) {
            int slot = S3KRam.PlayerBase + i * S3KRam.ObjectSlotSize;
            if (Long(h, slot) == objectRoutine) return Byte(h, slot + S3KRam.OffCollisionProperty);
        }
        return -1;
    }
    private static void Observe(IGpgxHost h, int row, int lag) {
        var a = new List<int> { row, lag, Word(h,S3KRam.LevelFrameCounter), Word(h,S3KRam.CameraX), Word(h,S3KRam.CameraY), Word(h,S3KRam.RingCount) };
        for (int i=0; i<2; i++) {
            int p = S3KRam.PlayerBase + i*S3KRam.ObjectSlotSize;
            foreach (int off in new[] { 0x10,0x14,0x12,0x16 }) a.Add(Word(h,p+off));
            foreach (int off in new[] { 0x18,0x1A,0x1C }) a.Add((short)Word(h,p+off));
            int status=Byte(h,p+0x2A);
            a.Add((status>>1)&1); a.Add((status>>2)&1);
            a.Add(Byte(h,p+0x2E)); a.Add(Byte(h,p+0x26));
        }
        Console.WriteLine("DATA " + string.Join(",",a));
    }
    private static int Main(string[] args) {
        var sync = Bk2Reader.Read(args[1]).SyncSettings;
        var route = File.ReadAllLines(args[2]);
        int character = int.Parse(args[3]);
        using (var h = GpgxHost.Open(args[0], sync)) {
            bool title = false;
            using (h.RegisterExecuteCallback(0x41D4, () => title = true)) {
                WaitFor(h, () => title, 1000, "native title loop loc_41D4");
            }
            // Menu-only diagnostic setup: select Data Select without walking
            // through AIZ to unlock it. The ROM runs all level initialization.
            for (int i = 0; i < 120 && Byte(h, S3KRam.GameMode) != 0x28; i++) {
                if (i % 2 == 0) h.WriteMainRamByte(0xFF86, 2); // Title_screen_option, ROM loc_4254
                Press(h, i % 2 == 0 ? "Start" : null);
            }
            if (Byte(h, S3KRam.GameMode) != 0x28) {
                throw new InvalidOperationException("Native Data Select not reached: " + Point(h));
            }
            for (int i = 0; i < 80; i++) Press(h, null);
            h.WriteMainRamByte(0xFF82, 0);
            h.WriteMainRamByte(0xFF83, 12); // LS_Level_Order slot $C = MHZ1
            h.WriteMainRamByte(0xFF0A, 0);
            h.WriteMainRamByte(0xFF0B, (byte)character); // Player_option, ROM loc_7CA0
            Press(h, "Start");
            bool enteredLevelLoop = false;
            using (h.RegisterExecuteCallback(0x650C, () => enteredLevelLoop = true)) {
                WaitFor(h, () => enteredLevelLoop, 1000, "native initial LevelLoop");
            }
            if (Word(h, S3KRam.Zone) != 0x0700 || Word(h, S3KRam.PlayerMode) != character
                    || Word(h, S3KRam.LevelFrameCounter) != 0) {
                throw new InvalidOperationException("Wrong native route inlet: " + Point(h));
            }
            Console.WriteLine("ENTRY " + Point(h));
            Observe(h, 0, 0);
            int lastZoneAct = 0x0700, lastMini = -1, lastBoss = -1, lag = 0, maxX = 0;
            var milestones = new HashSet<string>();
            int actTwoEntryX = -1, observedMiniSlot = -1, nearFlames = 0;
            var marks = new HashSet<int> {232, 863, 3518, 5410, 7241, 8182, 8617, 9260, 9470,
                10329, 24120, 26151, 26152, 27984, 33840, 35814, 36000, 44003};
            int neutralTail = Path.GetFileName(args[2]).Contains("incoming") ? 600 : 0;
            for (int row = 1; row < route.Length + neutralTail; row++) {
                Input(h, row < route.Length ? route[row] : "........");
                int previousLag = Word(h, S3KRam.LagFrameCount);
                h.Advance();
                int state = Word(h, S3KRam.Zone);
                if (Word(h, S3KRam.LagFrameCount) == ((previousLag + 1) & 0xFFFF)) {
                    if (++lag > 10000) throw new InvalidOperationException("Too many native lag frames");
                    row--;
                    continue;
                }
                Observe(h, row, lag);
                int player = S3KRam.PlayerBase;
                int x = Word(h, player + S3KRam.OffXPos);
                if (state == 0x0700) maxX = Math.Max(maxX, x);
                int mini = -1;
                bool defeated = false;
                if (state == 0x0700) {
                    for (int slot = S3KRam.FirstDynamicSlot;
                         slot < S3KRam.FirstDynamicSlot + S3KRam.DynamicSlotCount; slot++) {
                        int owner = S3KRam.PlayerBase + slot * S3KRam.ObjectSlotSize;
                        uint code = Long(h, owner);
                        if (code == 0x751CA) {
                            observedMiniSlot = slot;
                            mini = Byte(h, owner + S3KRam.OffCollisionProperty);
                        }
                        if (slot == observedMiniSlot && code == 0x85668 && lastMini == 1)
                            defeated = true; // loc_75DCC installs Wait_FadeToLevelMusic in place.
                        int flameParent = Word(h, owner + 0x46);
                        if (code == 0x757D6 && (Byte(h, flameParent + 0x38) & 0x40) == 0
                                && Math.Abs(x - Word(h, owner + 0x10)) <= 24
                                && Math.Abs(Word(h, player + 0x14) - Word(h, owner + 0x14)) <= 32) {
                            nearFlames++;
                            Console.WriteLine("FLAME MARGIN row={0} slot={1} {2}", row, slot, Point(h));
                        }
                    }
                }
                int boss = state == 0x0701 ? Hp(h, 0x75FD4) : -1; // MHZ2 phase dispatch
                int y = Word(h, player + S3KRam.OffYPos);
                bool controlled = Byte(h, player + 0x2E) != 0;
                bool air = (Byte(h, player + 0x2A) & 2) != 0;
                bool spindash = (Byte(h, player + 0x3D) & 1) != 0;
                if (state == 0x0701 && actTwoEntryX < 0) actTwoEntryX = x;
                var checks = new Dictionary<string,bool> {
                    {"early-traversal", state == 0x0700 && row == 1500},
                    {"swing-bars", state == 0x0700 && controlled && x > 6400 && x < 6460 && y > 1500},
                    {"pulley", state == 0x0700 && controlled && x > 6250 && x < 6350 && y < 1600},
                    {"sticky-vine", state == 0x0700 && spindash && x > 9100 && x < 9300},
                    {"upper-launch", state == 0x0700 && air && x > 14030 && x < 14140 && y < 1320},
                    {"first-hit", state == 0x0700 && mini == 5},
                    {"last-hit-approach", state == 0x0700 && mini == 1},
                    {"defeat", defeated},
                    {"act-two-released", state == 0x0701 && !controlled && x > 700},
                    {"act-two-movement", state == 0x0701 && x > actTwoEntryX + 300}
                };
                foreach (var check in checks)
                    if (check.Value && milestones.Add(check.Key))
                        Console.WriteLine("MILESTONE {0} {1} {2}", row, check.Key, Point(h));
                if (state != lastZoneAct || mini != lastMini || boss != lastBoss
                    || marks.Contains(row) || row == route.Length - 1) {
                    Console.WriteLine("ROW {0} mini={1} boss={2} {3}", row, mini, boss, Point(h));
                }
                lastZoneAct = state;
                lastMini = mini;
                lastBoss = boss;
                if (Byte(h, player + S3KRam.OffRoutine) == S3KRam.RoutineDeath) {
                    Console.WriteLine("DEATH row={0} lag={1} maxAct1X={2} {3}", row, lag, maxX, Point(h));
                    return 0;
                }
            }
            Console.WriteLine("FLAME MARGIN total={0}", nearFlames);
            Console.WriteLine("END lag={0} maxAct1X={1} {2}", lag, maxX, Point(h));
        }
        return 0;
    }
}
