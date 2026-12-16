// Compare both cartridge players with fixed Mushroom Hill, Carnival Night, Sandopolis or Death Egg inputs.
// Inputs: locked-on S3K, BK2 sync settings, route, roster and menu wait. Optional slot dump.
// Origin: December 2026 release checks. Menu entry follows the control in 355db76381.
// The CNZ1 placement is a separate positioned start. No writes occur after entry.
using System;
using System.Collections.Generic;
using System.IO;
using System.IO.Compression;
using System.Security.Cryptography;
using OpenGGF.BizHawk.Headless;

internal sealed class S3kRouteProbe
{
    private readonly Action<IGpgxHost, string, int> observe;

    internal S3kRouteProbe(Action<IGpgxHost, string, int> observe = null)
    {
        this.observe = observe;
    }

    private const string Cartridge = "CFBF98C36C776677290A872547AC47C53D2761D6";
    internal const string Key = "LogKey:#P1 Up|P1 Down|P1 Left|P1 Right|P1 Start|P1 A|P1 B|P1 C|"
                             + "#P2 Up|P2 Down|P2 Left|P2 Right|P2 Start|P2 A|P2 B|P2 C|";
    private static readonly string[] Buttons = { "Up", "Down", "Left", "Right", "Start", "A", "B", "C" };
    private const string Neutral = "........";

    private static int B(IGpgxHost h, int address) => h.ReadMainRamByte(address);
    private static int W(IGpgxHost h, int address) => (B(h, address) << 8) | B(h, address + 1);
    private static long L(IGpgxHost h, int address) => ((long)W(h, address) << 16) | (uint)W(h, address + 2);

    // The repository's controller-only movies have no core or sync metadata.
    private static List<string> ReadPad(string path)
    {
        var pad = new List<string>();
        using (var file = File.OpenRead(path))
        using (var archive = new ZipArchive(file, ZipArchiveMode.Read))
        using (var input = new StreamReader(archive.GetEntry("Input Log.txt").Open()))
        {
            if (input.ReadLine() != "[Input]" || input.ReadLine() != Key)
                throw new InvalidDataException("Expected the two-player, three-button route layout");
            string line;
            while ((line = input.ReadLine()) != "[/Input]")
            {
                if (line == null || line.Length != 19 || line[0] != '|'
                        || !line.EndsWith("|........|", StringComparison.Ordinal))
                    throw new InvalidDataException("Expected a P1 row with a neutral P2 at " + pad.Count);
                string p1 = line.Substring(1, 8);
                for (int i = 0; i < p1.Length; ++i)
                    if (p1[i] != '.' && p1[i] != "UDLRSABC"[i])
                        throw new InvalidDataException("Bad P1 button at " + pad.Count);
                pad.Add(p1);
            }
            if (pad.Count < 2 || !string.IsNullOrWhiteSpace(input.ReadToEnd()))
                throw new InvalidDataException("Missing input or trailing data");
        }
        return pad;
    }

    private static List<string> ReadMasks(string path)
    {
        var pad = new List<string>();
        foreach (string raw in File.ReadLines(path))
        {
            string line = raw.Trim();
            if (line.Length == 0 || line.StartsWith("#")) continue;
            string[] fields = line.Split((char[])null, StringSplitOptions.RemoveEmptyEntries);
            if (fields.Length != 2) throw new InvalidDataException(line);
            int ticks = int.Parse(fields[0]), mask = Convert.ToInt32(fields[1], 16);
            if (ticks < 1 || ticks > 9000 - pad.Count || (mask & ~127) != 0)
                throw new InvalidDataException(line);
            string buttons = "";
            for (int i = 0; i < 4; i++) buttons += (mask & (1 << i)) == 0 ? '.' : "UDLR"[i];
            buttons += "."; // No Start presses during play.
            for (int i = 0; i < 3; i++) buttons += (mask & (16 << i)) == 0 ? '.' : "ABC"[i];
            while (ticks-- > 0) pad.Add(buttons);
        }
        if (pad.Count == 0) throw new InvalidDataException("Empty controller stream");
        return pad;
    }

    private void Step(IGpgxHost h, string pad, int row = -1)
    {
        h.ClearButtons();
        for (int i = 0; i < Buttons.Length; ++i)
            if (pad[i] != '.') h.SetButton("P1 " + Buttons[i], true);
        h.Advance();
        observe?.Invoke(h, pad, row);
    }

    private void Wait(IGpgxHost h, uint pc)
    {
        bool seen = false;
        using (h.RegisterExecuteCallback(pc, () => seen = true))
        {
            for (int n = 0; n < 1000 && !seen; n++) Step(h, Neutral);
        }
        if (!seen) throw new InvalidOperationException("Missing menu or level boundary " + pc.ToString("X"));
    }

    internal static byte LevelEntry(string start, out int zoneAct)
    {
        // Choose Data Select, the LS_Level_Order entry and Player_option.
        byte entry;
        switch (start)
        {
            case "cnz1": entry = 6; zoneAct = 0x0300; break;
            case "mhz1": entry = 12; zoneAct = 0x0700; break;
            case "soz2": entry = 17; zoneAct = 0x0801; break;
            case "dez1": entry = 24; zoneAct = 0x0B00; break;
            default: throw new ArgumentException("Unknown start");
        }
        return entry;
    }

    internal static void Select(GpgxHost h, byte entry, int player)
    {
        h.WriteMainRamByte(0xFF82, 0);
        h.WriteMainRamByte(0xFF83, entry);
        h.WriteMainRamByte(0xFF0A, 0);
        h.WriteMainRamByte(0xFF0B, (byte)player);
    }

    private void Enter(GpgxHost h, int player, string start, int menuWait)
    {
        Wait(h, 0x41D4);
        byte entry = LevelEntry(start, out int zoneAct);
        for (int n = 0; n < 120 && B(h, S3KRam.GameMode) != 0x28; n++)
        {
            if ((n & 1) == 0) h.WriteMainRamByte(0xFF86, 2);
            Step(h, (n & 1) == 0 ? "....S..." : Neutral);
        }
        if (B(h, S3KRam.GameMode) != 0x28)
            throw new InvalidOperationException("Data Select was not reached");
        for (int n = 0; n < menuWait; n++) Step(h, Neutral);
        Select(h, entry, player);
        if (start == "cnz1") PositionAtThirdPost(h, player);
        else
        {
            Step(h, "....S...");
            Wait(h, 0x650C);
        }
        if (W(h, S3KRam.Zone) != zoneAct || W(h, S3KRam.PlayerMode) != player
                || W(h, S3KRam.LevelFrameCounter) != 0)
            throw new InvalidOperationException("Unexpected level, roster or first update");
    }

    private static void SetWord(GpgxHost h, int address, int value)
    {
        h.WriteMainRamByte(address, (byte)(value >> 8));
        h.WriteMainRamByte(address + 1, (byte)value);
    }

    private void PositionAtThirdPost(GpgxHost h, int player)
    {
        bool placed = false;
        // Return from Get_LevelSizeStart. Knuckles' introductory run reads the
        // original act start before the fixture applies the late placement.
        using (h.RegisterExecuteCallback(0x1BFAE, () =>
        {
            if (placed || W(h, S3KRam.Zone) != 0x0300) return;
            if (player != 3)
            {
                SetWord(h, S3KRam.PlayerBase + S3KRam.OffXPos, 0x2CC0);
                SetWord(h, S3KRam.PlayerBase + S3KRam.OffYPos, 0x02A8);
            }
            SetWord(h, S3KRam.CameraX, 0x2C20);
            SetWord(h, S3KRam.CameraY, 0x0248);
            SetWord(h, 0xEE60, 0x2C20);
            SetWord(h, 0xEE64, 0x0248);
            placed = true;
        }))
        {
            Step(h, "....S...");
            Wait(h, 0x650C);
        }
        if (!placed) throw new InvalidOperationException("Missing CNZ1 placement");
        // Match the fresh, grounded test inlet. It never restores a checkpoint.
        SetWord(h, S3KRam.PlayerBase + S3KRam.OffXPos, 0x2CC0);
        SetWord(h, S3KRam.PlayerBase + S3KRam.OffYPos, player == 2 ? 0x02B0 : 0x02AC);
        SetWord(h, S3KRam.CameraX, 0x2C20);
        SetWord(h, S3KRam.CameraY, 0x0248);
        h.WriteMainRamByte(S3KRam.LastStarPostHit, 0);
        // Bypass the opening airlift for both Sonic rosters. No P2 position writes.
        if (player <= 1) h.WriteMainRamByte(0xF746, 1);
    }

    internal static string State(IGpgxHost h, int row, int lag)
    {
        var data = new List<long>(37) {
            row, lag, W(h, S3KRam.LevelFrameCounter), W(h, S3KRam.CameraX),
            W(h, S3KRam.CameraY), W(h, S3KRam.RingCount)
        };
        for (int slot = 0; slot < 2; slot++)
        {
            int p = S3KRam.PlayerBase + slot * S3KRam.ObjectSlotSize;
            data.Add(W(h, p + S3KRam.OffXPos));
            data.Add(W(h, p + S3KRam.OffYPos));
            data.Add(W(h, p + S3KRam.OffXSub));
            data.Add(W(h, p + S3KRam.OffYSub));
            data.Add((short)W(h, p + S3KRam.OffXVel));
            data.Add((short)W(h, p + S3KRam.OffYVel));
            data.Add((short)W(h, p + S3KRam.OffInertia));
            int status = B(h, p + S3KRam.OffStatus);
            data.Add((status >> 1) & 1);
            data.Add((status >> 2) & 1);
            data.Add(B(h, p + S3KRam.OffObjectControl));
            data.Add(B(h, p + S3KRam.OffAngle));
        }
        data.Add(W(h, S3KRam.Zone));
        data.Add(B(h, S3KRam.GameMode));
        data.Add(h.CompletedFrame);
        data.Add(L(h, S3KRam.VIntRunCount));
        data.Add(L(h, S3KRam.RngSeed));
        data.Add(B(h, S3KRam.PlayerBase + S3KRam.OffStatus));
        data.Add(B(h, S3KRam.PlayerBase + S3KRam.ObjectSlotSize + S3KRam.OffStatus));
        return string.Join(",", data);
    }

    private static void Emit(IGpgxHost h, int row, int lag, bool slots)
    {
        Console.WriteLine("DATA " + State(h, row, lag));
        if (!slots) return;
        for (int slot = S3KRam.FirstDynamicSlot;
                slot < S3KRam.FirstDynamicSlot + S3KRam.DynamicSlotCount; slot++)
        {
            int p = S3KRam.PlayerBase + slot * S3KRam.ObjectSlotSize;
            long code = L(h, p);
            if (code == 0) continue;
            Console.WriteLine("SLOT " + string.Join(",", new long[] {
                row, slot, code, B(h, p + S3KRam.OffRoutine), B(h, p + S3KRam.OffCollisionFlags),
                W(h, p + S3KRam.OffXPos), W(h, p + S3KRam.OffYPos),
                W(h, p + S3KRam.OffXSub), W(h, p + S3KRam.OffYSub),
                (short)W(h, p + S3KRam.OffXVel), (short)W(h, p + S3KRam.OffYVel),
                B(h, p + S3KRam.OffStatus), B(h, p + S3KRam.OffCollisionProperty),
                B(h, p + S3KRam.OffMappingFrame)
            }));
        }
    }

    private static int Main(string[] args) => new S3kRouteProbe().Run(args);

    internal static void VerifyCartridge(string path)
    {
        using (var sha = SHA1.Create())
        using (var file = File.OpenRead(path))
            if (BitConverter.ToString(sha.ComputeHash(file)).Replace("-", "") != Cartridge)
                throw new InvalidDataException("Unexpected cartridge");
    }

    internal int Run(string[] args, bool includeLastUpdate = false)
    {
        if (args.Length != 7 && args.Length != 9)
            throw new ArgumentException("ROM SYNC_BK2 ROUTE PLAYER NEUTRAL_TAIL mhz1|cnz1|soz2|dez1 MENU_WAIT [FIRST_SLOT_ROW LAST_SLOT_ROW]");
        VerifyCartridge(args[0]);
        var sync = Bk2Reader.Read(args[1]).SyncSettings;
        bool primeFirst = args[5] == "mhz1";
        if (!primeFirst && args[5] != "cnz1" && args[5] != "soz2" && args[5] != "dez1")
            throw new ArgumentException("Expected mhz1, cnz1, soz2 or dez1");
        int menuWait = int.Parse(args[6]);
        bool bk2 = primeFirst || args[5] == "soz2"
                || (args[5] == "dez1" && Path.GetExtension(args[2]).Equals(".bk2", StringComparison.OrdinalIgnoreCase));
        var pad = bk2 ? ReadPad(args[2]) : ReadMasks(args[2]);
        int player = int.Parse(args[3]), tail = int.Parse(args[4]);
        int first = args.Length == 9 ? int.Parse(args[7]) : 0;
        int last = args.Length == 9 ? int.Parse(args[8]) : -1;
        if (player < 0 || player > 3 || tail < 0 || tail > 600
                || menuWait < 0 || menuWait > 600
                || (args.Length == 9 && (first < 0 || last < first || last >= pad.Count + tail)))
            throw new ArgumentOutOfRangeException("Check player, tail length and observation window");

        using (var h = GpgxHost.Open(args[0], sync))
        {
            Enter(h, player, args[5], menuWait);
            Console.WriteLine("ENTRY {0} player={1} inputs={2} tail={3} wait={4}",
                args[5], player, pad.Count, tail, menuWait);
            // Only the Mushroom Hill BK2 primes input. All other streams begin with a live pad.
            int lag = 0;
            Emit(h, primeFirst ? 0 : -1, 0, primeFirst && first == 0 && last >= 0);
            for (int row = primeFirst ? 1 : 0; row < pad.Count + tail; )
            {
                int before = W(h, S3KRam.LagFrameCount);
                Step(h, row < pad.Count ? pad[row] : Neutral, row);
                if (W(h, S3KRam.LagFrameCount) == ((before + 1) & 0xFFFF))
                {
                    if (++lag > 10000) throw new InvalidOperationException("Lag limit exceeded");
                    continue;
                }
                Emit(h, row, lag, row >= first && row <= last);
                if (B(h, S3KRam.PlayerBase + S3KRam.OffRoutine) == S3KRam.RoutineDeath)
                {
                    Console.WriteLine("DEATH row={0} lag={1}", row, lag);
                    // CompleteRun samples before input exhaustion. One extra
                    // neutral poll makes the state after the fatal input observable.
                    if (includeLastUpdate) Step(h, Neutral);
                    return 2;
                }
                row++;
            }
            Console.WriteLine("END zoneAct={0:X4} levelFrame={1} lag={2}",
                W(h, S3KRam.Zone), W(h, S3KRam.LevelFrameCounter), lag);
            if (includeLastUpdate) Step(h, Neutral);
            return 0;
        }
    }
}
