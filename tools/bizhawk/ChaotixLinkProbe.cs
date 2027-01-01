// Observe Chaotix link segments and check terrain contacts and 32X pictures without touching game RAM (#1741).
// Inputs: one verified retail image via CrackersLinkProbe, stock BizHawk 2.11 and local 32X BIOS files.
using System;
using System.IO;
using BizHawk.Emulation.Common;
using BizHawk.Emulation.Cores.Consoles.Sega.PicoDrive;
using OpenGGF.BizHawk.Headless;

internal static class ChaotixLinkProbe
{
    // FirmwareDatabase.cs in BizHawk 2.11. PicoDrive requires all three for deterministic mode.
    private sealed class Firmware : ICoreFileProvider
    {
        public byte[] GetFirmware(FirmwareID id, string msg = null)
        {
            if (id == new FirmwareID("32X", "G")) return Read("G", 256, "DBEBD76A448447CB6E524AC3CB0FD19FC065D944");
            if (id == new FirmwareID("32X", "M")) return Read("M", 2048, "1E5B0B2441A4979B6966D942B20CC76C413B8C5E");
            if (id == new FirmwareID("32X", "S")) return Read("S", 1024, "4103668C1BBD66C5E24558E73D4F3F92061A109A");
            throw new NotSupportedException(id.ToString());
        }

        private static byte[] Read(string part, int size, string hash)
        {
            string home = Environment.GetEnvironmentVariable("BIZHAWK_HOME")
                ?? throw new InvalidOperationException("Set BIZHAWK_HOME to the stock BizHawk installation");
            string path = Path.Combine(home, "Firmware", "32X_" + part + "_BIOS.BIN");
            var bytes = File.ReadAllBytes(path);
            if (bytes.Length != size || CrackersLinkProbe.Hash(bytes) != hash)
                throw new InvalidDataException("Unexpected 32X BIOS identity at " + path);
            return bytes;
        }

        public byte[] GetFirmwareOrThrow(FirmwareID id, string msg = null) => GetFirmware(id, msg);
        public (byte[] FW, GameInfo Game) GetFirmwareWithGameInfoOrThrow(FirmwareID id, string msg = null) =>
            throw new NotSupportedException();
        public string GetRetroSaveRAMDirectory(IGameInfo game) => throw new NotSupportedException();
        public string GetRetroSystemPath(IGameInfo game) => throw new NotSupportedException();
        public string GetUserPath(string sysID, bool temp) => throw new NotSupportedException();
    }

    internal static void Run(byte[] rom, string hash, string path, bool stages, bool pictures, string route, string play)
    {
        if (rom.Length != 0x300000 || (hash != "0C2FFF7BC79ED26507C08AC47464C3AF19F7CED7" &&
            hash != "5C1A2E327A656217604D4BAE7E141764A7E59922"))
            throw new InvalidDataException("Expected retail Chaotix (Japan/USA or Europe)");

        var game = new GameInfo { Name = "Chaotix", System = VSystemID.Raw.Sega32X, Hash = hash };
        game.AddOption("32X", "true");
        var comm = new CoreComm(_ => {}, (_, __) => {}, new Firmware(), CoreComm.CorePreferencesFlags.None, null);
        using (var core = new PicoDrive(comm, game, rom, true, new PicoDrive.SyncSettings()))
        using (var output = CrackersLinkProbe.OpenOutput(path))
        {
            if (!core.DeterministicEmulation || !core.Is32XActive)
                throw new InvalidOperationException("Expected deterministic 32X mode");
            Console.WriteLine("Chaotix {0} deterministic 32X, SHA-1={1}", core.Region, hash);
            if (route == "chaotix-intro")
            {
                ObserveIntro(core);
                return;
            }
            bool island = route == "chaotix-island";
            if (play != null)
            {
                output.WriteLine("chaotix-play-v1 " + hash);
                ObservePlay(core, output, play);
                return;
            }
            if (pictures)
            {
                output.WriteLine("chaotix-sprites-v1 " + hash);
                ObservePictures(core, output, island);
                return;
            }
            if (stages)
            {
                output.WriteLine("chaotix-contacts-v1 " + hash);
                ObserveStages(core, output, island);
                return;
            }
            output?.WriteLine("segments distance marker " + hash);
            Observe(core, output);
        }
    }

    // Scenario Quest, No Save (loc_8BEF6C). Use the same buttons in both
    // regions. Leave the lesson with Start then A (loc_8B0470). All memory
    // reads below are observations, including the return to PracticeStage.
    private static void ObserveIntro(PicoDrive core)
    {
        var pad = new MutableController(core.ControllerDefinition);
        var ram = core.ServiceProvider.GetService<IMemoryDomains>()["68K RAM"];
        int Word(int a) => ram.PeekByte(a) * 256 + ram.PeekByte(a + 1);
        int display = 0, level = -1, rings = 0, time = 0;
        bool sawMenu = false, solo = false, together = false, moving = false;
        int firstX = -1, secondX = -1;
        bool Press(int start) => display >= start && display < start + 3;

        void OnPoll()
        {
            if (Word(0xDFDE) != 0x58 || Word(0xDFF2) != 6 || ram.PeekByte(0xFDC0) == 0) return;
            int a = Word(0xE034), b = Word(0xE036);
            if (a < 0x8000 || b < 0x8000 || a > 0xFFC0 || b > 0xFFC0) return;
            int state = ram.PeekByte(b + 7);
            if (Word(0xDFF4) == 0)
            {
                if (!solo && state == 0x14)
                {
                    Console.WriteLine("Chaotix solo display={0} Knuckles=({1},{2})", display, Word(a + 8), Word(a + 12));
                    solo = true;
                }
                if (solo && !together && state == 2)
                {
                    Console.WriteLine("Chaotix rescue display={0} Espio=({1},{2})", display, Word(b + 8), Word(b + 12));
                    together = true;
                }
            }
            else if (level == 1 && Word(0xDFF4) == 1 && state == 2 && ram.PeekByte(a + 7) == 2)
            {
                if (firstX >= 0)
                {
                    moving |= Word(a + 8) > firstX && Word(b + 8) > secondX;
                    return;
                }
                firstX = Word(a + 8);
                secondX = Word(b + 8);
                Console.WriteLine("Chaotix grounded display={0} Knuckles=({1},{2}) Espio=({3},{4})",
                    display, firstX, Word(a + 12), secondX, Word(b + 12));
            }
        }

        var poll = core.ServiceProvider.GetService<IInputPollable>();
        poll.InputCallbacks.Add(OnPoll);
        try
        {
            for (display = 0; display < 6000; display++)
            {
                pad.Clear();
                if (Press(100) || Press(1240) || Press(1340) || Press(1480) || Press(1640) || Press(4900))
                    pad.Set("P1 Start", true);
                if ((display >= 1645 && display < 4360) || display >= 5520) pad.Set("P1 Right", true);
                if (display >= 1860 && display < 4350 && (display - 1860) % 160 < 80) pad.Set("P1 C", true);
                if (Press(5000)) pad.Set("P1 A", true);
                core.FrameAdvance(pad, false, false);
                int scene = Word(0xDFDE);
                if (scene == 0x60) sawMenu = true;
                if (scene != 0x58)
                {
                    if (level >= 0) throw new InvalidDataException("Left Scenario Quest early");
                    continue;
                }
                int next = Word(0xDFF4);
                if (level != next)
                {
                    if (!sawMenu || Word(0xE01C) != 0xFFFF || Word(0xDFF2) != 6 || Word(0xDFF6) != 0 ||
                        Word(0xE038) != 8 || Word(0xE03A) != 0x1C)
                        throw new InvalidDataException("Expected No Save, Knuckles and Espio");
                    int balance = (short)Word(0xE008), clock = Word(0xE010);
                    if (level == 0 && next == 5 && together)
                    {
                        rings = balance;
                        time = clock;
                    }
                    else if (level == 5 && next == 1)
                    {
                        if (balance != rings || clock != time)
                            throw new InvalidDataException("Lost rings or time on leaving the lesson");
                    }
                    else if (level != -1 || next != 0)
                        throw new InvalidDataException("Unexpected introduction stage " + next);
                    level = next;
                    Console.WriteLine("Chaotix intro display={0} stage=6/{1}/0 rings={2} time={3}", display, level, balance, clock);
                }
                if (moving)
                {
                    Console.WriteLine("Chaotix both moving after the lesson display={0}", display);
                    return;
                }
            }
            throw new InvalidDataException("Did not resume Scenario Quest with both players");
        }
        finally
        {
            poll.InputCallbacks.Remove(OnPoll);
        }
    }

    // Controller input only. Enter the colour test from Options and set the
    // first two colours to the values checked in loc_887A46. Return to the title,
    // choose Level Select and move right to Isolated Island 1.
    private static void IslandInput(MutableController pad, int frame)
    {
        bool Press(int start) => frame >= start && frame < start + 3;
        if (Press(1240) || Press(1340) || Press(1480) || Press(1570) ||
            Press(1730) || Press(2400) || Press(2540) || Press(2670) || Press(2740))
            pad.Set("P1 Start", true);
        if (Press(1440) || Press(1460) || Press(1530) || Press(1550) ||
            Press(2640) || Press(2650) || Press(2660))
            pad.Set("P1 Down", true);
        int step = (frame - 1630) / 4;
        if (frame >= 1630 && step < 22 && (frame - 1630) % 4 < 2)
        {
            if (step < 17)
            {
                pad.Set("P1 Right", true);
                pad.Set("P1 A", step < 6);
                pad.Set("P1 B", step < 11);
                pad.Set("P1 C", true);
            }
            else if (step == 17)
            {
                pad.Set("P1 Down", true);
            }
            else
            {
                pad.Set("P1 Left", true);
                pad.Set("P1 B", true);
            }
        }
        if ((frame >= 2690 && frame < 2715 && (frame - 2690) % 5 < 2) || frame >= 2760)
            pad.Set("P1 Right", true);
    }

    // From the ordinary title choose Training, first slot and default pair.
    // The poll overlap at launch differs from Level Select. These display
    // numbers author button presses only. The game never sees the route.
    private static void TrainingInput(MutableController pad, int frame)
    {
        bool Press(int start) => frame >= start && frame < start + 3;
        if (Press(1240) || Press(1340) || Press(1480) || Press(1640) ||
            Press(1733) || Press(1826) || Press(1919))
            pad.Set("P1 Start", true);
        if (Press(1440)) pad.Set("P1 Down", true);
        if (frame >= 1925) pad.Set("P1 Right", true);
    }

    private static bool RunsToTitle(string route) => route == "goal" || route == "training";

    private static int EndDisplay(string route)
    {
        if (RunsToTitle(route)) return -1;
        switch (route)
        {
            case "run": return 4200;
            case "brace": case "glide": return 4650;
            case "throw": return 4100;
            case "charge": return 4580;
            case "up": return 4540;
            case "shoes": return 5280;
            case "jump": return 5750;
            case "rail": return 6850;
            case "hop": return 6190;
            case "post": return 6200;
            default: throw new ArgumentException(
                "Expected run, brace, glide, throw, charge, up, jump, rail, hop, post, shoes, goal or training");
        }
    }

    private static void PlayInput(MutableController pad, int frame, string route, bool ntsc)
    {
        bool training = route == "training";
        if (frame < (training ? 1925 : 2760)) return;
        bool Hold(int from, int until) => frame >= from && frame < until;
        int elapsed = frame - (training ? (ntsc ? 2357 : 2328) : (ntsc ? 3176 : 3151));
        switch (route)
        {
            case "brace":
            case "glide":
                pad.Set("P1 Right", Hold(3310, 3585) || frame >= 3750);
                pad.Set("P1 Left", Hold(3600, 3700));
                pad.Set(route == "brace" ? "P1 B" : "P1 C",
                    Hold(3360, 3388) || Hold(3565, 3576) || Hold(3880, 3900));
                break;
            case "throw":
                pad.Set("P1 B", Hold(3210, 3270) || Hold(3370, 3400));
                pad.Set("P1 C", Hold(3260, 3280) || Hold(3450, 3465));
                pad.Set("P1 A", Hold(3590, 3601));
                break;
            case "charge":
                pad.Set("P1 Right", frame >= 3330);
                pad.Set("P1 Down", Hold(3210, 3330) || Hold(3440, 3500));
                pad.Set("P1 C", (Hold(3240, 3320) && frame % 13 < 5) || Hold(3530, 3550));
                break;
            case "up":
                pad.Set("P1 Right", frame >= 3280);
                pad.Set("P1 B", Hold(3190, 3260) || Hold(3610, 3660));
                pad.Set("P1 Up", Hold(3190, 3261));
                pad.Set("P1 C", Hold(3240, 3255) || Hold(3640, 3680) || Hold(3690, 3760));
                break;
            case "jump":
                pad.Set("P1 C", Hold(3870, 3890) || Hold(3905, 4020) || Hold(4150, 4180) || Hold(4200, 4330));
                break;
            case "rail":
            case "hop":
            case "post":
                int start = route == "post" && elapsed >= 1407 ? 1407 : 440;
                pad.Set("P1 C", elapsed >= start && (elapsed - start) % 112 < (route == "rail" ? 16 : 10));
                break;
            case "shoes":
                // Reverse at the vertical spring, then jump and glide back
                // across the seam to the monitor over the first loop.
                int reverse = ntsc ? 3529 : 3504;
                pad.Set("P1 Right", frame < reverse);
                pad.Set("P1 Left", frame >= reverse);
                pad.Set("P1 C", Hold(reverse + 98, reverse + 103) || Hold(reverse + 109, reverse + 236));
                break;
            case "training":
            case "goal":
                int gate = ntsc ? 1281 : 1302;
                pad.Set("P1 C", elapsed < gate ? elapsed >= 440 && (elapsed - 440) % 112 < 10
                    : (elapsed - gate) % (ntsc ? 65 : 112) < (ntsc ? 28 : 16));
                break;
        }
    }

    private static int PhysicalButtons(MutableController pad)
    {
        return (pad.IsPressed("P1 Up") ? 1 : 0) | (pad.IsPressed("P1 Down") ? 2 : 0)
            | (pad.IsPressed("P1 Left") ? 4 : 0) | (pad.IsPressed("P1 Right") ? 8 : 0)
            | (pad.IsPressed("P1 B") ? 16 : 0) | (pad.IsPressed("P1 C") ? 32 : 0)
            | (pad.IsPressed("P1 A") ? 64 : 0);
    }

    private static void ObservePlay(PicoDrive core, TextWriter output, string route)
    {
        var ram = core.ServiceProvider.GetService<IMemoryDomains>()["68K RAM"];
        int Byte(int a) => ram.PeekByte(a);
        int Word(int a) => Byte(a) * 256 + Byte(a + 1);
        int Long(int a) => Word(a) << 16 | Word(a + 2);
        string Player(int q, int pad)
        {
            int body = Word(q + 58);
            if (body < 0x8000 || body > 0xFFC0) throw new InvalidDataException("Invalid player body");
            return string.Join(" ", new[] {
                Byte(q + 7), Long(q + 8), Long(q + 12), Long(q + 24), Long(q + 28),
                (short)Word(q + 44), Word(q + 46), Byte(q + 42), Byte(q + 43), Word(q + 36),
                Word(q + 38), Word(q + 40), Word(q + 32), Word(q + 34), Word(q + 60),
                Word(q + 62), Long(q + 16), Byte(pad + 2), Byte(pad + 3), Word(pad + 6), Word(body + 52)
            });
        }

        int inputs = 0, updates = 0;
        bool playing = false, reached = false;
        void Record(int input, int tick, int buttons)
        {
            // The poll observes the result of the *preceding* physical
            // input. Neither locked controllers nor delayed CPU buttons
            // are ever used as that input. Count the opening spin from
            // the first controller poll with an allocated pair.
            int a = Word(0xE034), b = Word(0xE036);
            if (a < 0x8000 || b < 0x8000 || a > 0xFFC0 || b > 0xFFC0)
                throw new InvalidDataException("Invalid player pair");
            if (!playing)
            {
                if (Word(0xFCEE) != 0) throw new InvalidDataException("Missed the opening");
                if (Byte(0xFDC0) != 0)
                {
                    playing = true;
                    output.WriteLine("start {0} {1} {2}", input, tick, buttons);
                }
                else
                {
                    output.WriteLine("spin {0} {1}", input, tick);
                }
            }
            else
            {
                if (Word(0xFCEE) == 0) throw new InvalidDataException("Lost the stage");
                reached |= Word(0xFDE0) != 0;
                output.WriteLine(string.Join(" ", new[] {
                    input, tick, buttons, Word(0xDFE8), Word(0xDFEA), (short)Word(0xE008),
                    Word(0xE010), Word(0xFDE0)
                }) + " " + Player(a, 0xE04C) + " " + Player(b, 0xE05C));
                updates++;
            }
            inputs++;
        }

        RunStages(core, true, false, null, () => {}, route, Record);
        if (updates == 0 || RunsToTitle(route) && !reached) throw new InvalidDataException("Incomplete run");
        output.WriteLine("end {0} {1}", inputs, updates);
        Console.WriteLine("Chaotix {0} inputs={1} updates={2} sign={3}", route, inputs, updates, reached);
    }

    private static void RunStages(PicoDrive core, bool island, bool render, Action<int, int> record, Action finish,
        string play = null, Action<int, int, int> movement = null)
    {
        var pad = new MutableController(core.ControllerDefinition);
        var ram = core.ServiceProvider.GetService<IMemoryDomains>()["68K RAM"];
        int Word(int a) => ram.PeekByte(a) * 256 + ram.PeekByte(a + 1);
        int input = 0, demos = 0, last = -1;
        int scene = island ? 0x18 : 0x38;
        bool switched = false;
        int previous = 0;
        int end = play == null ? 4200 : EndDisplay(play);
        bool ntsc = core.Region.ToString() == "NTSC";

        void OnPoll()
        {
            if (Word(0xDFDE) != scene) return;
            if (play == null ? Word(0xFCEE) == 0 :
                Word(0xDFF2) != 5 || Word(0xDFF4) != 1 || Word(0xE034) < 0x8000 || Word(0xE036) < 0x8000) return;
            if (last < 0 && RunsToTitle(play))
            {
                // loc_8BF472 marks Training as 'TA'. Level Select leaves
                // the no-save slot $FFFF. Both here use Knuckles and Mighty.
                if (Word(0xE01C) != (play == "training" ? 0x5441 : 0xFFFF)
                    || Word(0xE038) != 8 || Word(0xE03A) != 0)
                    throw new InvalidDataException("Unexpected Island entry or team");
                Console.WriteLine("Chaotix {0} entry display={1} time_of_day={2}", play, input, Word(0xDFF6));
            }
            if (island && Word(0xFCEE) == 0x3000) switched = true;
            int tick = Word(0xE004);
            if (last == tick) return;
            if (last < 0) demos++;
            else if (tick != ((last + 1) & 0xFFFF)) throw new InvalidDataException("Missing poll after " + last);
            if (play == null) record(input, tick);
            else
            {
                movement(input, tick, previous);
                previous = PhysicalButtons(pad);
            }
            last = tick;
        }

        var poll = core.ServiceProvider.GetService<IInputPollable>();
        poll.InputCallbacks.Add(OnPoll);
        try
        {
            for (input = 0; input < 30000; input++)
            {
                pad.Clear();
                if (input >= 100 && input <= 102) pad.Set("P1 Start", true);
                if (play == "training") TrainingInput(pad, input);
                else if (island) IslandInput(pad, input);
                if (play != null) PlayInput(pad, input, play, ntsc);
                core.FrameAdvance(pad, render, false);
                if (island && input == end)
                {
                    if (last < 0 || (play == null && !switched) || Word(0xDFF2) != 5 || Word(0xDFF4) != 1)
                        throw new InvalidDataException("Missed the Isolated Island path switch");
                    finish();
                    return;
                }
                if (last < 0 || Word(0xDFDE) == scene) continue;
                if (RunsToTitle(play))
                {
                    // sub_888D00 ends the run by requesting TitleScreen.
                    if (Word(0xDFDE) != 8) throw new InvalidDataException("Expected return to title");
                    Console.WriteLine("Chaotix {0} title display={1}", play, input);
                    return;
                }
                if (island) throw new InvalidDataException("Left Isolated Island early");
                finish();
                last = -1;
                if (demos == 5) return;
            }
            throw new InvalidDataException(island ? "Did not finish the Island run" : "Did not finish the five attract demos");
        }
        finally
        {
            poll.InputCallbacks.Remove(OnPoll);
        }
    }

    // sub_890438 reads the controllers just before sub_8910BA. A display can end
    // between the two calls or even between the writes to the three lengths.
    // Sample each poll once using the game's update counter (VInt_StageInit).
    private static void ObserveStages(PicoDrive core, TextWriter output, bool island)
    {
        var ram = core.ServiceProvider.GetService<IMemoryDomains>()["68K RAM"];
        int Word(int a) => ram.PeekByte(a) * 256 + ram.PeekByte(a + 1);
        int samples = 0;
        string previous = null;

        string MapHash()
        {
            // LoadStageCollision, loc_8B1B3C. When both planes share blocks,
            // the foreground layout immediately follows the shared group.
            int blocks = Word(0xC204), back = Word(0xC244);
            int layout = Word(0xC200), end = Word(0xC240);
            int after = blocks == back ? layout : back;
            if (blocks == 0 || blocks >= after || after > layout || layout >= end)
                throw new InvalidDataException("Invalid foreground extent");
            using (var bytes = new MemoryStream())
            {
                void Read(int start, int stop)
                {
                    for (int i = start; i < stop; i++) bytes.WriteByte(ram.PeekByte(i));
                }
                Read(0x200, 0xA00);
                Read(blocks, after);
                Read(layout, end);
                return CrackersLinkProbe.Hash(bytes.ToArray());
            }
        }

        void Record(int input, int tick)
        {
            int a = Word(0xE034), b = Word(0xE036);
            if (a < 0x8000 || b < 0x8000 || a > 0xFF80 || b > 0xFF80)
                throw new InvalidDataException("Missing player at poll " + tick);
            if (previous == null)
            {
                string stage = string.Join(" ", Word(0xDFF2), Word(0xDFF4), Word(0xDFF6), MapHash());
                output.WriteLine("stage " + stage);
                Console.WriteLine("Chaotix stage " + stage);
            }
            else
            {
                // The call made after the previous read has now completed. This is
                // an isolated calculation. Read the held buttons after sub_890438
                // updated them and the results once both players have run.
                output.WriteLine(previous + " " + string.Join(" ", new[] {
                    ram.PeekByte(0xE04E), Word(0xE052), ram.PeekByte(0xE05E), Word(0xE062),
                    Word(0xFCF0), Word(0xFCF2), Word(0xFCF4),
                    Word(0xFCF6), Word(0xFCF8), Word(0xFCFA),
                    Word(0xFCDE), Word(0xFCDA), Word(0xFCDC), Word(0xFCE0), Word(0xFCE2),
                    Word(0xDFEC), Word(0xDFEE), ram.PeekByte(a + 0x2B), ram.PeekByte(b + 0x2B),
                    Word(a + 0x2E), Word(b + 0x2E)
                }));
                samples++;
            }
            previous = string.Join(" ", new[] {
                input, tick, Word(a + 8), Word(a + 12), ram.PeekByte(a + 0x25),
                Word(b + 8), Word(b + 12), ram.PeekByte(b + 0x25),
                ram.PeekByte(b + 7), ram.PeekByte(0xFCEA), ram.PeekByte(0xFCCF),
                Word(a + 0x26), Word(b + 0x26), ram.PeekByte(a + 0x24), ram.PeekByte(a + 7),
                ram.PeekByte(a + 0x2A), ram.PeekByte(b + 0x2A), ram.PeekByte(0xE04D), ram.PeekByte(0xE05C)
            });
        }

        RunStages(core, island, false, Record, () => previous = null);
        output.WriteLine("end " + samples);
        Console.WriteLine("Chaotix checked {0} poll intervals", samples);
    }

    private sealed class PageRange : BizHawk.Common.Range<long>
    {
        public long Start { get; set; }
        public long EndInclusive { get; set; }
    }

    // DrawObjects (main.asm:898-1045) has just projected these objects. Record
    // its inputs, including generated pieces and geometry, never a command list,
    // decoded sprite, framebuffer, SH-2 state dump or a copy of the ROM.
    private static string Actors(MemoryDomain ram, int input, int tick)
    {
        int Word(int a) => ram.PeekByte(a) * 256 + ram.PeekByte(a + 1);
        int Long(int a) => (Word(a) << 16) | Word(a + 2);
        var objects = new System.Collections.Generic.List<string>();
        int score = -1, timer = 0, rings = 0, powers = 0, items = 0;
        for (int head = 0xE028; head < 0xE030; head += 2)
        {
            int budget = 512;
            for (int q = Word(head); q >= 0x8000; q = Word(q))
            {
                if (q > 0xFFC0 || --budget < 0) throw new InvalidDataException("Invalid object chain");
                int layer = ram.PeekByte(q + 4);
                // Bit 6 flags a distant origin. A piece can still reach into view.
                if ((layer & 1) != 0 || (ram.PeekByte(q + 5) & 0x80) == 0) continue;
                int sprite = Long(q + 16), animation = Word(q + 32);
                if ((sprite >> 16) != 0 && (sprite >> 16) <= 0x100) continue;
                int mode = sprite >> 8;
                if (mode == 8)
                {
                    // sub_881176 uses the HUD object's snapshot. A hit can change
                    // the live ring count between that snapshot and DrawObjects.
                    score = Long(q + 56);
                    timer = Word(q + 60);
                    rings = Word(q + 62);
                    continue;
                }
                if (mode == 13)
                {
                    powers = animation;
                    items = sprite & 255;
                    continue;
                }
                var fields = new System.Collections.Generic.List<int> {
                    layer, Word(q + 8), Word(q + 12), sprite, animation, Word(q + 60), Word(q + 62)
                };
                if (mode == 2 || mode == 3 || mode == 4)
                {
                    // Endpoints, polygon vertices or the transformation of a solid face.
                    int start = mode == 2 ? 56 : mode == 3 ? 64 - 4 * ((animation & 7) + 1) : 54;
                    for (int p = start; p < 60; p += 2) fields.Add(Word(q + p));
                }
                else if ((sprite & 0xFF0000) == 0xFF0000)
                {
                    // Generated mappings store y, x, frame and flags for each piece.
                    for (int p = sprite & 0xFFFF; ; p += 4)
                    {
                        if (p > 0xFFFC || fields.Count >= 39)
                            throw new InvalidDataException("Invalid generated pieces");
                        fields.Add(Word(p));
                        fields.Add(Word(p + 2));
                        if ((ram.PeekByte(p + 3) & 128) != 0) break;
                    }
                }
                objects.Add(string.Join(" ", fields));
            }
        }
        if (score < 0) throw new InvalidDataException("Missing HUD in stage");
        return string.Join(" ", new[] { input, tick, Word(0xDFE8), Word(0xDFEA),
            Word(0xE038), Word(0xE03A), score, timer, rings,
            powers, items, objects.Count }) + (objects.Count == 0 ? "" : " " + string.Join(" ", objects));
    }

    private static void ObservePictures(PicoDrive core, TextWriter output, bool island)
    {
        var domains = core.ServiceProvider.GetService<IMemoryDomains>();
        var ram = domains["68K RAM"];
        var mars = domains["32X RAM"];
        var fb = domains["32X FB"];
        int Word(int a) => ram.PeekByte(a) * 256 + ram.PeekByte(a + 1);
        int Draw(int a) => mars.PeekByte(a) * 256 + mars.PeekByte(a + 1);
        byte[] page = new byte[0x20000], pixels = null;
        int counter = 0, bank = 0, samples = 0, submitted = 0;
        string last = null, pending = null;
        var held = new System.Collections.Generic.List<string>();

        void ReadPage()
        {
            int start = bank * page.Length;
            fb.BulkPeekByte(new PageRange { Start = start, EndInclusive = start + page.Length - 1 }, page);
            for (int y = 0; y < pixels.Length / 320; y++)
            {
                int row = (page[2 * y] * 256 + page[2 * y + 1]) * 2;
                Buffer.BlockCopy(page, row, pixels, y * 320, 320);
            }
        }

        void Publish()
        {
            if (pending != null)
            {
                output.WriteLine(CrackersLinkProbe.Hash(pixels) + " " + pending);
                pending = null;
                submitted++;
            }
            foreach (string row in held) output.WriteLine(row);
            held.Clear();
        }

        void Record(int input, int tick)
        {
            int turn = Draw(0x3826);
            if (last == null)
            {
                int height = mars.PeekByte(0x383E) + 1;
                if (height != 224 && height != 240) throw new InvalidDataException("Unknown picture height");
                pixels = new byte[320 * height];
                string stage = string.Join(" ", new[] { Word(0xDFF2), Word(0xDFF4), Word(0xDFF6), height });
                output.WriteLine("stage " + stage);
                Console.WriteLine("Chaotix stage " + stage);
            }
            else
            {
                // SH2Program+$984 exchanges the list pointers and advances the draw count.
                // Capture at the last poll for this draw. The next draw can
                // already have cleared the top of the previous page at its poll.
                if (turn == counter)
                {
                    held.Add("held " + turn + " " + last);
                }
                else
                {
                    if (turn != ((counter + 1) & 0xFFFF)) throw new InvalidDataException("Missing draw");
                    Publish();
                    int list = Draw(0x3816);
                    if (list != 0x4B10 && list != 0x4F10) throw new InvalidDataException("Unknown draw list");
                    bank = list == 0x4B10 ? 0 : 1;
                    pending = turn + " " + last;
                }
                ReadPage();
                samples++;
            }
            last = Actors(ram, input, tick);
            counter = turn;
        }

        void Finish()
        {
            Publish();
            last = null;
        }

        RunStages(core, island, true, Record, Finish);
        output.WriteLine("end {0} {1}", samples, submitted);
        Console.WriteLine("Chaotix {0} pictures in {1} polls", submitted, samples);
    }

    private static void Observe(PicoDrive core, TextWriter output)
    {
        var pad = new MutableController(core.ControllerDefinition);
        var ram = core.ServiceProvider.GetService<IMemoryDomains>()["68K RAM"];
        int Word(int a) => ram.PeekByte(a) * 256 + ram.PeekByte(a + 1);
        bool stretched = false, bent = false, capped = false;
        for (int input = 0; input < 3600; input++)
        {
            pad.Clear();
            if (input >= 100 && input <= 102) pad.Set("P1 Start", true);
            core.FrameAdvance(pad, false, false);
            // GameLoop scene $38 is Demo. Read both live player pointers after the level loads.
            if (Word(0xDFDE) != 0x38) continue;
            int first = Word(0xE034), second = Word(0xE036);
            if (first == 0 || second == 0) continue;

            // loc_891370 adds the three lengths before sub_891BDA can cap the stored distance.
            int middle = Word(0xFCDA), last = Word(0xFCDC), initial = Word(0xFCDE);
            if ((middle | last | initial) == 0) continue;
            int distance = Word(0xFCE0), marker = Word(0xFCE2);
            output?.WriteLine("{0} {1} {2} {3} {4}", initial, middle, last, distance, marker);
            bool bend = last != 0 && Word(0xFCF0) != 0;
            if ((!stretched && marker != 0) || (!bent && bend) || (!capped && marker == 0xFFFF))
            {
                Console.WriteLine("Chaotix input={0} lengths={1},{2},{3} distance={4} marker={5} pull={6},{7}",
                    input, initial, middle, last, distance, marker, Word(first + 0x2E), Word(second + 0x2E));
            }
            stretched |= marker != 0;
            bent |= bend;
            capped |= marker == 0xFFFF;
        }
        if (!stretched) throw new InvalidDataException("The first demo did not reach a stretch");
    }
}
