// Compare map loads, linked movement and both side stages from power-on (#1866).
// Input: verified raw ROM on stdin and a route. The chaotix route uses the 32X probe (#1741).
// Record an arithmetic call, use --steps for the pair from spawn or --screens for full cartridge runs.
// Controller inputs only. This diagnostic neither writes RAM nor publishes a trace.
using System;
using System.IO;
using System.Security.Cryptography;
using BizHawk.Emulation.Common;
using BizHawk.Emulation.Cores;
using BizHawk.Emulation.Cores.Consoles.Sega.gpgx;
using OpenGGF.BizHawk.Headless;

internal static class CrackersLinkProbe
{
    internal static string Hash(byte[] bytes)
    {
        using (var sha = SHA1.Create())
            return BitConverter.ToString(sha.ComputeHash(bytes)).Replace("-", "");
    }

    private static void Main(string[] args)
    {
        bool screens = args.Length == 2 && args[0] == "--screens";
        bool steps = args.Length == 3 && args[1] == "--steps";
        bool pictures = args.Length == 3 && args[1] == "--sprites";
        string route = args.Length == 0 ? "" : args[0];
        bool island = route == "chaotix-island";
        string play = island && args.Length == 4 && args[1] == "--play" ? args[2] : null;
        bool intro = route == "chaotix-intro" && args.Length == 1;
        bool chaotix = route == "chaotix" || island || intro;
        bool basic = route == "techno-tower" || route == "speed-slider" || route == "opposed";
        bool extended = route == "pass" || route == "return" || route == "charge"
            || route == "solo" || route == "climb" || Spikes(route) || route == "jump"
            || Slider(route);
        bool valid = steps ? basic || extended || chaotix : pictures ? chaotix :
            (basic || intro || route == "chaotix") &&
            (args.Length == 1 || (args.Length == 2 && !args[1].StartsWith("--", StringComparison.Ordinal)));
        if (!valid && !screens && play == null)
            throw new ArgumentException("Expected techno-tower, opposed, speed-slider or chaotix [new file]. " +
                "Use chaotix --steps or --sprites with a new file for the five demos, or chaotix-island for the path switch. " +
                "Use chaotix-island --play <route> <new file> for controller replay through the island. " +
                "Use chaotix-intro to check Scenario Quest through the first lesson. " +
                "Crackers also accepts <route> --steps <new file>, including pass, return, charge, solo, climb, spikes, spikes-pair, spikes-return, jump, speed-jump, speed-cross, speed-steep, speed-return and speed-top. " +
                "Use --screens <checks> with the output of CrackersScreens.java.");
        byte[] rom = new BinaryReader(Console.OpenStandardInput()).ReadBytes(chaotix ? 0x300001 : 0x100001);
        string hash = Hash(rom);
        string path = args.Length == 1 ? null : args[args.Length - 1];
        if (chaotix)
        {
            ChaotixLinkProbe.Run(rom, hash, path, steps, pictures, route, play);
            return;
        }
        if (rom.Length != 0x100000 || hash != "05F460A6EBBC1F86EB40B5F762083A59FB29F3E2")
            throw new InvalidDataException("Expected the 1 MiB April Sonic Crackers prototype");

        // TraceChaser's canonical host recognises the supported games only.
        var game = new GameInfo { Name = "SONIC STUDIUM", System = VSystemID.Raw.GEN, Hash = hash };
        var load = new CoreLoadParameters<GPGX.GPGXSettings, GPGX.GPGXSyncSettings>
        {
            Game = game,
            Comm = new CoreComm(_ => {}, (_, __) => {}, new NoFirmwareProvider(),
                CoreComm.CorePreferencesFlags.None, null),
            Roms = { new RomAsset(rom, "stdin.gen", game) },
            Settings = new GPGX.GPGXSettings(),
            SyncSettings = new GPGX.GPGXSyncSettings
            {
                UseSixButton = false, ControlTypeLeft = GPGX.ControlType.Normal,
                ControlTypeRight = GPGX.ControlType.Normal, LoadBIOS = false, Region = LibGPGX.Region.Autodetect
            },
            DeterministicEmulationRequested = true
        };
        using (var core = new GPGX(load))
        using (var output = screens ? null : OpenOutput(path))
        {
            if (screens) Screens(core, path);
            else Observe(core, args[0], output, steps);
        }
    }

    internal static TextWriter OpenOutput(string path) =>
        path == null ? null : new StreamWriter(new FileStream(path, FileMode.CreateNew, FileAccess.Write));

    private static bool Spikes(string route) =>
        route == "spikes" || route == "spikes-pair" || route == "spikes-return";

    private static bool Slider(string route) =>
        route == "speed-slider" || route == "speed-jump" || route == "speed-cross"
        || route == "speed-steep" || route == "speed-return" || route == "speed-top";

    private static int EndInput(string route)
    {
        // First update after the 64-tick clock reaches one minute.
        if (Slider(route)) return 344 + 3841;
        switch (route)
        {
            case "return": return 780;
            case "spikes": return 314 + 2070; // Same approach, release both pads after the throws.
            case "spikes-pair":
            case "spikes-return": return 314 + 2480; // Let all three bursts expire.
            case "climb": return 314 + 2812; // First summit check.
            case "pass":
            case "charge":
            case "solo": return 1100;
            default: return 1580;
        }
    }

    // Sweep the layout in 1P. Each symbol holds one pad for 14 gameplay
    // polls. Jump at entry to expose the unrefreshed top of the background,
    // then use the partner to cross the wall that stops the straight run.
    private static void CrossSlider(MutableController pad, int input)
    {
        const string ride = "JRRRJJRR.RJJJJJJURJJJJJRJJJAJ.A.JRJJJJAJJJRR"
                          + "J.JJ.LRAAA.R.AAARJRJJRJRRRRJJRJJJJJAJJJRR";
        // The first controller sample precedes the wait on the card.
        if (input < 200) return;
        int slot = Math.Max(0, input - 344) / 14;
        if (slot >= ride.Length) return;
        char key = ride[slot];
        if (key == 'R' || key == 'J' || key == 'U') pad.Set("P1 Right", true);
        if (key == 'L') pad.Set("P1 Left", true);
        if (key == 'U') pad.Set("P1 Up", true);
        if (key == 'J' || key == 'A') pad.Set("P1 A", true);
    }

    private static void Apply(MutableController pad, int input, string route)
    {
        pad.Clear();
        // Zero-based inputs from power-on. A fresh Start dismisses the stage title (sub_F538).
        if (input == 60 || input == 61 || input == 86 || input == 87)
            pad.Set("P1 Start", true);
        if (Slider(route))
        {
            if (input == 79 || input == 81 || input == 83) pad.Set("P1 Down", true);
            if (input == 92 || input == 93) pad.Set("P1 Up", true);
            if (input == 95 || input == 96 || input == 275 || input == 276) pad.Set("P1 Start", true);
            if (route == "speed-cross")
            {
                CrossSlider(pad, input);
                return;
            }
            if (input < 115) return;
            if (route == "speed-top")
            {
                // Both players go above the stored layout and drop back
                // through the first row before setting off to the right.
                int part = Math.Max(0, input - 344) / 22;
                if (part == 0 || part == 4) pad.Set("P1 Left", true);
                if (part <= 1) pad.Set("P1 Up", true);
                if (part == 4) pad.Set("P1 Down", true);
                if (part == 1 || part == 3 || part >= 5) pad.Set("P1 Right", true);
                return;
            }
            // Reverse just after the left edge or stay off screen until
            // the pair stretches far enough for a piece to wrap around.
            int left = route == "speed-steep" ? 77 : route == "speed-return" ? 400 : 0;
            pad.Set(left > 0 && input < 344 + left ? "P1 Left" : "P1 Right", true);
            if (route == "speed-jump" && input >= 437 && input < 481) pad.Set("P1 A", true);
            return;
        }

        if (route != "solo" && input == 81) pad.Set("P1 Down", true); // 2P
        if (input == 88 || input == 245 || input == 246) pad.Set("P1 Start", true);
        if (input < 110) return;
        if (route == "climb" || Spikes(route))
        {
            int run = input - 314;
            if (route == "climb" || run < 1573) Climb(pad, run);
            // Count displays from the start. A burst can take more than one.
            else if (route == "spikes-pair" && run >= 1643) pad.Set("P2 Right", true);
            else if (route == "spikes-return" && run >= 1739)
            {
                pad.Set("P1 Left", true);
                pad.Set("P1 A", true);
                pad.Set("P2 Left", true);
            }
        }
        else if (route == "pass" && input >= 314)
        {
            if (input < 349) pad.Set("P2 Right", true);
            if (input >= 348 && input < 381) pad.Set("P1 A", true);
            if (input >= 360) pad.Set("P1 Right", true);
        }
        else if (route == "return" && input >= 330)
        {
            if (input < 415 || input >= 490) pad.Set("P1 Right", true);
            if (input >= 415 && input < 470) pad.Set("P1 Left", true);
            if (input >= 390 && input < 404) pad.Set("P1 B", true);
            if (input >= 370 && input < 540) pad.Set("P2 Right", true);
            if (input >= 470 && input < 481) pad.Set("P2 A", true);
        }
        else if (route == "charge" && input >= 300 && input < 380)
        {
            pad.Set("P1 Down", true);
            if (input >= 360 && input < 375) pad.Set("P1 A", true);
        }
        else
        {
            pad.Set("P1 Right", true);
            if (route == "opposed") pad.Set("P2 Left", true);
            if (route == "jump" && input >= 360 && input <= 410) pad.Set("P1 A", true);
            if (route == "solo" && input >= 428 && input < 467) pad.Set("P1 C", true);
        }
    }

    // Gameplay starts at input 314. The pair takes the lower bends a
    // quarter-second apart, meets at the springs and throws twice to climb.
    // Hold the second player back in the chute to clear the upper spring.
    private static void Climb(MutableController pad, int run)
    {
        if (run < 774)
        {
            pad.Set(run >= 276 && run < 430 ? "P1 Left" : "P1 Right", true);
            if (run >= 16) pad.Set(run >= 292 && run < 446 ? "P2 Left" : "P2 Right", true);
            if (run >= 467 && run < 495) pad.Set("P1 A", true);
            if (run >= 462 && run < 490) pad.Set("P2 A", true);
        }
        else if (run < 1168 || run >= 2440)
        {
            if (run < 1168 || run >= 2514) pad.Set("P1 Left", true);
            pad.Set("P2 Left", true);
            if ((run >= 1048 && run < 1051) || (run >= 2514 && run < 2520))
            {
                pad.Set("P1 A", true);
                pad.Set("P2 A", true);
            }
        }
        else if (run < 1248 || (run >= 1400 && run < 1500))
        {
            int toss = run < 1248 ? run - 1168 : run - 1400;
            if (toss < 10) pad.Set("P2 A", true);
            else if (toss < 14) pad.Set("P2 Up", true);
        }
        else
        {
            pad.Set("P1 Right", true);
            if (run < 2100) pad.Set("P2 Right", true);
        }
    }

    // The core presents this update on the following FrameAdvance. Match
    // Arrays.hashCode over RGB, excluding the core's unused alpha byte.
    private static int FrameHash(IVideoProvider video)
    {
        int[] buffer = video.GetVideoBuffer();
        if (video.BufferWidth != 320 || video.BufferHeight != 224 || buffer.Length != 320 * 224)
            throw new InvalidDataException("Expected the 320 by 224 gameplay view");
        int hash = 1;
        foreach (int rgb in buffer) hash = unchecked(hash * 31 + (rgb & 0xFFFFFF));
        return hash;
    }

    // Compare output checksums from the independent Java runner. The only
    // values that reach the core are the pad states, including during loads.
    private static void Screens(GPGX core, string path)
    {
        var pad = new MutableController(core.ControllerDefinition);
        var video = core.ServiceProvider.GetService<IVideoProvider>();
        string[] names = { "Up", "Down", "Left", "Right", "B", "C", "A", "Start" };
        var counts = new System.Collections.Generic.Dictionary<string, int[]>();
        int frame = 0;
        using (var input = File.OpenText(path))
        {
            if (input.ReadLine() != "buttons scene rgb") throw new InvalidDataException("Expected CrackersScreens output");
            for (string line; (line = input.ReadLine()) != null; frame++)
            {
                string[] fields = line.Split(' ');
                if (fields.Length != 3) throw new InvalidDataException("Malformed screen sample at " + frame);
                int bits = UInt16.Parse(fields[0]);
                pad.Clear();
                for (int button = 0; button < names.Length; button++)
                {
                    if ((bits & (1 << button)) != 0) pad.Set("P1 " + names[button], true);
                    if ((bits & (0x100 << button)) != 0) pad.Set("P2 " + names[button], true);
                }
                core.FrameAdvance(pad, true, false);
                string scene = fields[1];
                if (scene == "-") continue;
                if (!counts.TryGetValue(scene, out var count)) counts[scene] = count = new int[3];
                count[1]++;
                if (Int32.Parse(fields[2]) == FrameHash(video)) count[0]++;
                else if (count[2] == 0) count[2] = frame;
            }
        }
        if (counts.Count == 0) throw new InvalidDataException("No screen comparisons");
        foreach (var entry in counts)
        {
            int[] c = entry.Value;
            Console.WriteLine("Crackers {0} {1}/{2}{3}", entry.Key, c[0], c[1],
                c[0] == c[1] ? "" : " first difference at " + c[2]);
            if (c[0] != c[1]) Environment.ExitCode = 1;
        }
    }

    private static void Observe(GPGX core, string route, TextWriter output, bool steps)
    {
        var pad = new MutableController(core.ControllerDefinition);
        var ram = core.ServiceProvider.GetService<IMemoryDomains>()["68K RAM"];
        if (ram == null || ram.Size != 65536) throw new InvalidDataException("Missing 68K RAM");
        int Word(int a) => ram.PeekByte(a) * 256 + ram.PeekByte(a + 1);
        int Position(int a) => (Word(a) << 16) | Word(a + 2);
        // Observe the calculation itself. Later sensor correction can move the player again.
        int player = 0, x = 0, y = 0;
        string pending = null;
        var video = steps ? core.ServiceProvider.GetService<IVideoProvider>() : null;
        var debug = core.ServiceProvider.GetService<IDebuggable>();
        void At(uint pc, Action sample) => debug.MemoryCallbacks.Add(new MemoryCallback(
            "M68K BUS", MemoryCallbackType.Execute, "Crackers observation",
            (address, value, flags) => { sample(); return null; }, pc, null));

        if (steps)
        {
            string Player(int p) => string.Join(" ", new int[] {
                Position(p + 8), Position(p + 12), Position(p + 0x18), Position(p + 0x1C),
                (short)Word(p + 0x2C), Word(p + 0x2E), ram.PeekByte(p + 0x2A), ram.PeekByte(p + 0x2B),
                ram.PeekByte(p + 0x25) & 0x8B, ram.PeekByte(p + 7), Word(p + 0x26), Word(p + 0x28)
            });
            output.WriteLine("p1 p2 distance cameraX cameraY backX backY " +
                "one.x one.y one.vx one.vy one.speed one.pull one.angle one.linkAngle one.flags one.state one.animation one.phase " +
                "two.x two.y two.vx two.vy two.speed two.pull two.angle two.linkAngle two.flags two.state two.animation two.phase ended rings ringHash rgb");
            int one = 0, two = 0;
            // sub_AA76 can consume the action bit during a pickup.
            At(0xCCCA, () =>
            {
                one = ram.PeekByte(0xD89E) & 0x7F;
                two = ram.PeekByte(0xD8AE) & 0x7F;
            });
            // Finish the sprite list before pairing the update with a
            // picture. A spike hit can span more than one display frame.
            void Record(bool ended)
            {
                if (pending != null) throw new InvalidDataException("Multiple updates in one display frame");
                int[] inputs = { one, two, Word(0xFAE0), Word(0xC9DE), Word(0xC9EE), Word(0xCA1E), Word(0xCA2E) };
                int count = 0, hash = 1, remaining = 64;
                for (int a = Word(0xD858); a != 0; a = Word(a))
                {
                    if (--remaining < 0) throw new InvalidDataException("Invalid placement list");
                    if (Word(a + 6) != 0x28) continue;
                    // loc_E2BE. Hash centres, velocities and lifetime in list order.
                    count++;
                    unchecked
                    {
                        hash = hash * 31 + Position(a + 8);
                        hash = hash * 31 + Position(a + 12);
                        hash = hash * 31 + Position(a + 24);
                        hash = hash * 31 + Position(a + 28);
                        hash = hash * 31 + Word(a + 38);
                    }
                }
                pending = string.Format("{0} {1} {2} {3} {4} {5}", string.Join(" ", inputs),
                    Player(Word(0xD862)), Player(Word(0xD864)), ended ? 1 : 0, count, hash);
            }
            At(0x8A38, () => Record(false)); // loc_89E0 returns after sub_1640.
            At(0xEC20, () => Record(true));  // Time or summit ends the loop before sub_1640.
        }
        else if (output != null)
        {
            output.WriteLine("vx vy ground angle flags linkAngle pull dx dy");
            At(0xCBC0, () =>
            {
                player = (int)(debug.GetCpuFlagsAndRegisters()["M68K A6"].Value & 0xFFFF);
                x = Position(player + 8);
                y = Position(player + 12);
                output.Write("{0} {1} {2} {3} {4} {5} {6} ",
                    Position(player + 0x18), Position(player + 0x1C), (short)Word(player + 0x2C),
                    ram.PeekByte(player + 0x2A), ram.PeekByte(player + 0x25),
                    ram.PeekByte(player + 0x2B), (short)Word(player + 0x2E));
            });
            At(0xCC5A, () =>
            {
                output.WriteLine("{0} {1}", Position(player + 8) - x, Position(player + 12) - y);
                player = 0;
            });
        }
        bool mapped = false, stretched = false, capped = false;
        int frames = steps ? EndInput(route) : 730;
        int recorded = 0;
        for (int input = 0; input < frames + (steps ? 1 : 0); input++)
        {
            Apply(pad, input, route);
            string previous = pending;
            pending = null;
            core.FrameAdvance(pad, steps, false);
            if (previous != null)
            {
                output.WriteLine("{0} {1}", previous, FrameHash(video));
                recorded++;
            }
            if (input == frames) break;
            if (Word(0xD822) != 0x18) continue;

            // loc_967C / loc_9898: wait for both planes to finish loading.
            if (!mapped && Word(0xD82C) == 4)
            {
                if (Word(0xD834) != (Slider(route) ? 0 : 1) || Word(0xD836) != 1)
                    throw new InvalidDataException("Wrong stage");
                int start = Word(0xCA08), end = Word(0xFBC2);
                if (start != 0x0D08 || end <= start) throw new InvalidDataException("Invalid map extent");
                var bytes = new byte[0x800 + end - start];
                for (int i = 0; i < 0x800; i++) bytes[i] = ram.PeekByte(0x200 + i);
                for (int i = start; i < end; i++) bytes[0x800 + i - start] = ram.PeekByte(i);
                Console.WriteLine("Crackers {0} banks + maps SHA-1={1}", route, Hash(bytes));
                mapped = true;
            }
            if (!mapped || Word(0xD82C) != 8) continue;

            // sub_CCCA stores distance before clamping the lookup and moving either player.
            int distance = Word(0xFAE0);
            if ((!stretched && distance >= 128) || (!capped && distance >= 255))
            {
                int first = Word(0xD862), second = Word(0xD864);
                Console.WriteLine("Crackers input={0} distance={1} pull={2},{3} x={4:X8},{5:X8} y={6:X8},{7:X8}",
                    input, distance, Word(first + 0x2E), Word(second + 0x2E),
                    Position(first + 8), Position(second + 8), Position(first + 12), Position(second + 12));
                stretched = true;
                capped = distance >= 255;
            }
        }
        if (player != 0) throw new InvalidDataException("Incomplete sub_CBC0 observation");
        if (steps && recorded == 0) throw new InvalidDataException("No gameplay updates");
        if (!mapped || (!steps && !stretched) || (route == "opposed" && !capped))
            throw new InvalidDataException("Route did not reach its observation points");
    }
}
