// Check the April prototype's map loads and first stretch from power-on (#1866).
// Input: verified raw ROM on stdin and a route. The chaotix route uses the 32X probe (#1741).
// Optionally record the arguments and result of sub_CBC0 for the Java arithmetic check.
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
        if (args.Length < 1 || args.Length > 2 ||
            (args[0] != "speed-slider" && args[0] != "techno-tower" && args[0] != "opposed" && args[0] != "chaotix"))
            throw new ArgumentException("Expected speed-slider, techno-tower, opposed or chaotix and optional new output path");
        bool chaotix = args[0] == "chaotix";
        byte[] rom = new BinaryReader(Console.OpenStandardInput()).ReadBytes(chaotix ? 0x300001 : 0x100001);
        string hash = Hash(rom);
        string path = args.Length == 2 ? args[1] : null;
        if (chaotix)
        {
            ChaotixLinkProbe.Run(rom, hash, path);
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
        using (var output = OpenOutput(path))
            Observe(core, args[0], output);
    }

    internal static TextWriter OpenOutput(string path) =>
        path == null ? null : new StreamWriter(new FileStream(path, FileMode.CreateNew, FileAccess.Write));

    private static void Apply(MutableController pad, int input, string route)
    {
        pad.Clear();
        // Zero-based completed inputs from power-on. A fresh Start dismisses the stage title (sub_F538).
        if (input == 60 || input == 61 || (input >= 86 && input <= 87))
            pad.Set("P1 Start", true);
        if (route == "speed-slider")
        {
            if (input == 79 || input == 81 || input == 83) pad.Set("P1 Down", true);
            if (input == 92 || input == 93) pad.Set("P1 Up", true);
            if (input == 95 || input == 96 || input == 275 || input == 276) pad.Set("P1 Start", true);
            if (input >= 115) pad.Set("P1 Right", true);
        }
        else
        {
            if (input == 81) pad.Set("P1 Down", true); // 2P
            if (input == 88 || input == 245 || input == 246) pad.Set("P1 Start", true);
            if (input >= 110) pad.Set("P1 Right", true);
            if (route == "opposed" && input >= 110) pad.Set("P2 Left", true);
        }
    }

    private static void Observe(GPGX core, string route, TextWriter output)
    {
        var pad = new MutableController(core.ControllerDefinition);
        var ram = core.ServiceProvider.GetService<IMemoryDomains>()["68K RAM"];
        if (ram == null || ram.Size != 65536) throw new InvalidDataException("Missing 68K RAM");
        int Word(int a) => ram.PeekByte(a) * 256 + ram.PeekByte(a + 1);
        int Position(int a) => (Word(a) << 16) | Word(a + 2);
        // Observe the calculation itself. Later sensor correction can move the player again.
        int player = 0, x = 0, y = 0;
        if (output != null)
        {
            var debug = core.ServiceProvider.GetService<IDebuggable>();
            void At(uint pc, Action sample) => debug.MemoryCallbacks.Add(new MemoryCallback(
                "M68K BUS", MemoryCallbackType.Execute, "Crackers motion",
                (address, value, flags) => { sample(); return null; }, pc, null));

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
        for (int input = 0; input < 730; input++)
        {
            Apply(pad, input, route);
            core.FrameAdvance(pad, false, false);
            if (Word(0xD822) != 0x18) continue;

            // loc_967C / loc_9898: wait for both planes to finish loading.
            if (!mapped && Word(0xD82C) == 4)
            {
                if (Word(0xD834) != (route == "speed-slider" ? 0 : 1) || Word(0xD836) != 1)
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
        if (!mapped || !stretched || (route == "opposed" && !capped))
            throw new InvalidDataException("Route did not reach its observation points");
    }
}
