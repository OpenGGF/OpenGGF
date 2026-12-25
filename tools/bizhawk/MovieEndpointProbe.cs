// Observe native movement, mode changes and the final input of a whole BK2.
// Inputs are a verified cartridge, a single-controller BizHawk 2.11 movie and
// a new mode CSV, optional movement CSV.gz and optional scattered-ring CSV.gz.
// Origin: 15–16 December 2026 release audit. Keep observations outside source control.
// This probe observes the original game only. It does not qualify Java replay.
using System;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Security.Cryptography;
using OpenGGF.BizHawk.Headless;

internal static class MovieEndpointProbe
{
    private static string Digest(HashAlgorithm algorithm, string file)
    {
        using (algorithm)
        using (var input = File.OpenRead(file))
            return BitConverter.ToString(algorithm.ComputeHash(input)).Replace("-", "");
    }

    // Read both slots after the completed input, independently of the trace
    // exporter. S1 and S2 share player field offsets. KiS2 uses the S2 layout.
    // A slot address alone does not imply a companion or a playable game mode.
    private static void Slot(TextWriter output, IGpgxHost host, int start, bool third)
    {
        int Byte(int offset) => host.ReadMainRamByte(start + offset);
        int Word(int offset) => (Byte(offset) << 8) | Byte(offset + 1);
        int status = Byte(third ? S3KRam.OffStatus : S2Ram.OffStatus);
        output.Write(",{0:X4},{1:X4},{2:X4},{3:X4}",
            Word(third ? S3KRam.OffXPos : S2Ram.OffXPos),
            Word(third ? S3KRam.OffYPos : S2Ram.OffYPos),
            Word(third ? S3KRam.OffXSub : S2Ram.OffXSub),
            Word(third ? S3KRam.OffYSub : S2Ram.OffYSub));
        output.Write(",{0:X4},{1:X4},{2:X4},{3:X2},{4},{5},{6:X2},{7:X2}",
            Word(third ? S3KRam.OffXVel : S2Ram.OffXVel),
            Word(third ? S3KRam.OffYVel : S2Ram.OffYVel),
            Word(third ? S3KRam.OffInertia : S2Ram.OffInertia),
            Byte(third ? S3KRam.OffAngle : S2Ram.OffAngle),
            (status >> 1) & 1, (status >> 2) & 1,
            Byte(third ? S3KRam.OffRoutine : S2Ram.OffRoutine), status);
    }

    private static void Motion(TextWriter output, IGpgxHost host, string game, int index, int mode, int zone)
    {
        bool third = game == "s3k";
        int player = third ? S3KRam.PlayerBase : game == "s1" ? S1Ram.PlayerBase : S2Ram.PlayerBase;
        int partner = third ? S3KRam.SidekickBase : S2Ram.SidekickBase;
        output.Write("{0},{1:X2},{2:X4}", index, mode, zone);
        Slot(output, host, player, third);
        bool occupied = game != "s1" && (third
            ? S3KRam.U32(host, partner + S3KRam.OffObjectCode) != 0
            : host.ReadMainRamByte(partner + S2Ram.OffId) != 0);
        output.Write(occupied ? ",1" : ",0");
        if (occupied) Slot(output, host, partner, third);
        else output.Write(",,,,,,,,,,,,");
        output.WriteLine();
    }

    // Obj_Bouncing_Ring (sonic3k.asm:35560-35571) and
    // Obj_Bouncing_Ring_Reverse_Gravity (sonic3k.asm:35574-35585).
    // This is a cartridge observation. Compare slot lifetimes separately from
    // movement. Sampling only when the ring count changes would miss bounces.
    private static void ScatteredRings(TextWriter output, IGpgxHost host, int index)
    {
        int ticks = S3KRam.U16(host, S3KRam.VblankWord);
        int level = S3KRam.U16(host, S3KRam.LevelFrameCounter);
        int count = S3KRam.U16(host, S3KRam.RingCount);
        bool present = false;
        for (int slot = 0; slot < S3KRam.TotalObjectSlots; slot++)
        {
            int address = S3KRam.SlotAddress(slot);
            uint code = S3KRam.U32(host, address + S3KRam.OffObjectCode);
            if (code != 0x0001A64A && code != 0x0001A662) continue;
            present = true;
            output.Write("{0},{1},{2},{3},", index, ticks, level, count);
            output.WriteLine("{0},{1},{2},{3},{4},{5},{6},{7},{8},{9}", slot,
                S3KRam.U16(host, address + S3KRam.OffXPos),
                S3KRam.U16(host, address + S3KRam.OffYPos),
                unchecked((short)S3KRam.U16(host, address + S3KRam.OffXVel)),
                unchecked((short)S3KRam.U16(host, address + S3KRam.OffYVel)),
                S3KRam.U16(host, address + S3KRam.OffXSub),
                S3KRam.U16(host, address + S3KRam.OffYSub),
                host.ReadMainRamByte(address + S3KRam.OffRoutine),
                host.ReadMainRamByte(address + S3KRam.OffRenderFlags), code);
        }
        if (!present) output.WriteLine("{0},{1},{2},{3},,,,,,,,,,", index, ticks, level, count);
    }

    // S1, S2 and KiS2 all use $37 for dropped rings, and share the fields,
    // clock addresses and 128-slot count. S1 starts at $D000, S2 at $B000.
    // RLoss_Count (docs/s1disasm/_incObj/25, 37 Rings.asm:234-254)
    // and Obj37_Init (s2.asm:25125-25147) allocate the fan on the owner's turn.
    private static void ClassicSpill(TextWriter output, IGpgxHost host, int index, bool first)
    {
        int ticks = S2Ram.U16(host, S2Ram.VblankWord);
        int level = S2Ram.U16(host, S2Ram.FrameCount);
        int count = S2Ram.U16(host, S2Ram.RingCount);
        bool present = false;
        for (int slot = 0; slot < S2Ram.TotalObjectSlots; slot++)
        {
            int address = first ? S1Ram.SlotAddress(slot) : S2Ram.SlotAddress(slot);
            int code = host.ReadMainRamByte(address + S2Ram.OffId);
            if (code != 0x37) continue;
            present = true;
            output.Write("{0},{1},{2},{3},", index, ticks, level, count);
            output.WriteLine("{0},{1},{2},{3},{4},{5},{6},{7},{8},{9}", slot,
                S2Ram.U16(host, address + S2Ram.OffXPos),
                S2Ram.U16(host, address + S2Ram.OffYPos),
                unchecked((short)S2Ram.U16(host, address + S2Ram.OffXVel)),
                unchecked((short)S2Ram.U16(host, address + S2Ram.OffYVel)),
                S2Ram.U16(host, address + S2Ram.OffXSub),
                S2Ram.U16(host, address + S2Ram.OffYSub),
                host.ReadMainRamByte(address + S2Ram.OffRoutine),
                host.ReadMainRamByte(address + S2Ram.OffRenderFlags), code);
        }
        if (!present) output.WriteLine("{0},{1},{2},{3},,,,,,,,,,", index, ticks, level, count);
    }

    private static StreamWriter Compressed(string path) =>
        new StreamWriter(new GZipStream(
            new FileStream(path, FileMode.CreateNew, FileAccess.Write), CompressionMode.Compress));

    private static void Main(string[] args)
    {
        if ((args.Length < 3 || args.Length > 5) || !Array.TrueForAll(args, Path.IsPathRooted))
            throw new ArgumentException("Supply absolute ROM, movie, new mode CSV, optional movement CSV.gz and optional scattered-ring CSV.gz paths");
        BizHawkInstallation.Validate(Environment.GetEnvironmentVariable("BIZHAWK_HOME"));
        var rom = File.ReadAllBytes(args[0]);
        var game = RomIdentity.DetectGame(rom);
        if (game != "s1" && game != "s2" && game != "kis2" && game != "s3k")
            throw new InvalidDataException("Unsupported cartridge");
        var movie = Bk2Reader.Read(args[1]);
        // The 2.11 Genplus-gx headers in these recordings use MD5 in the SHA1 field.
        // DetectGame has already checked the cartridge's own SHA-1.
        var sha = RomIdentity.ComputeSha1(rom);
        if (movie.FrameCount <= 0 || movie.Core != "Genplus-gx" ||
                movie.EmulatorVersion != "Version 2.11" ||
                !(String.Equals(movie.Sha1, sha, StringComparison.OrdinalIgnoreCase) ||
                  String.Equals(movie.Sha1, Digest(MD5.Create(), args[0]), StringComparison.OrdinalIgnoreCase)))
            throw new InvalidDataException("Movie does not match the core, version or cartridge");
        Console.WriteLine("{0} ROM SHA1 {1} BK2 SHA256 {2} inputs {3}", game, sha,
            Digest(SHA256.Create(), args[1]), movie.FrameCount);

        // Reuse the recorder's exact input mapping. Fail if the pinned interface changes.
        var mapping = typeof(S1TraceCaptureRunner)
            .GetMethod("ApplyFrame", BindingFlags.NonPublic | BindingFlags.Static)
            ?? throw new MissingMethodException("TraceChaser input mapping changed");
        var apply = (Action<Bk2Frame, IGpgxHost>)mapping.CreateDelegate(typeof(Action<Bk2Frame, IGpgxHost>));
        int inputs = 0, lastMode = -1, lastZone = -1, lastSonicId = -1;
        using (var host = GpgxHost.Open(args[0], movie.SyncSettings))
        using (var output = new StreamWriter(new FileStream(args[2], FileMode.CreateNew, FileAccess.Write)))
        using (var motion = args.Length >= 4 ? Compressed(args[3]) : null)
        using (var rings = args.Length == 5 ? Compressed(args[4]) : null)
        {
            motion?.WriteLine("input_index,mode_hex,zone_act_hex,x,y,x_sub,y_sub,x_speed,y_speed,g_speed,angle," +
                "air,rolling,routine,status,partner_occupied,p2_x,p2_y,p2_x_sub,p2_y_sub,p2_x_speed,p2_y_speed," +
                "p2_g_speed,p2_angle,p2_air,p2_rolling,p2_routine,p2_status");
            rings?.WriteLine("input_index,vblank_counter,gameplay_frame_counter,rings,slot,x,y,x_speed,y_speed,x_sub,y_sub,routine,render_flags,object_code");
            output.WriteLine("input_index,completed,mode_hex,zone_act_hex,emeralds,final");
            foreach (var frame in movie.OpenFrameStream())
            {
                if (frame.P2Active)
                    throw new InvalidDataException("Two-controller input requires another observer");
                apply(frame, host);
                host.Advance();
                inputs++;
                if (host.CompletedFrame != inputs || inputs > movie.FrameCount)
                    throw new InvalidDataException("Movie and host counters differ");
                // S1Ram, S2Ram and S3KRam share these offsets, including KiS2's S2 layout.
                int mode = host.ReadMainRamByte(S1Ram.GameMode);
                int zone = (host.ReadMainRamByte(S1Ram.Zone) << 8) | host.ReadMainRamByte(S1Ram.Act);
                if (motion != null) Motion(motion, host, game, inputs - 1, mode, zone);
                if (rings != null) {
                    if (game == "s3k") ScatteredRings(rings, host, inputs - 1);
                    else ClassicSpill(rings, host, inputs - 1, game == "s1");
                }
                // Flash_Collect (_incObj/4B, 7C Giant Ring and Flash.asm:110-135) clears the
                // first word of Sonic's slot. The motion words can outlive the actor.
                if (motion != null && game == "s1")
                {
                    int id = host.ReadMainRamByte(S1Ram.PlayerBase);
                    if (id != lastSonicId)
                        Console.WriteLine("S1 player slot input {0} id {1:X2}", inputs - 1, id);
                    lastSonicId = id;
                }
                bool final = inputs == movie.FrameCount;
                if (mode != lastMode || zone != lastZone || final)
                {
                    // Match S2RunCaptureRunner.AddrEmeralds in both stock and lock-on.
                    // The S3K field is the Chaos count. Leave S1 blank.
                    string emeralds = game == "s1" ? "" : host.ReadMainRamByte(
                        game == "s3k" ? S3KRam.EmeraldCount : 0xFFB1).ToString();
                    output.WriteLine("{0},{1},{2:X2},{3:X4},{4},{5}", inputs - 1, inputs,
                        mode, zone, emeralds, final ? 1 : 0);
                    lastMode = mode;
                    lastZone = zone;
                }
            }
            if (inputs != movie.FrameCount)
                throw new InvalidDataException("Truncated input stream");
        }
        // Only announce success after the CSV and gzip trailers are on disk.
        if (args.Length >= 4)
            Console.WriteLine("Movement SHA256 {0}", Digest(SHA256.Create(), args[3]));
        if (args.Length == 5)
            Console.WriteLine("Rings SHA256 {0}", Digest(SHA256.Create(), args[4]));
        Console.WriteLine("Completed {0} inputs, last mode 0x{1:X2}", inputs, lastMode);
    }
}
