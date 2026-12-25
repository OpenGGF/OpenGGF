// December 2026 beta audit. Read the response list and object slots after
// selected inputs of a local S3K power-on BK2. Supply the player's cartridge,
// the movie, a new absolute .csv.gz path and disjoint start:end:low:high ranges.
// For use with the pinned headless recorder only. See tools/bizhawk/README.md.
using System;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Security.Cryptography;
using OpenGGF.BizHawk.Headless;

internal static class S3kSlotWindow
{
    private static string Digest(HashAlgorithm algorithm, string file)
    {
        using (algorithm)
        using (var input = File.OpenRead(file))
            return BitConverter.ToString(algorithm.ComputeHash(input)).Replace("-", "");
    }

    private static void Main(string[] args)
    {
        if (args.Length < 4 || !Path.IsPathRooted(args[2]))
            throw new ArgumentException("ROM BK2 NEW_CSV_GZ START:END:SLOT_FROM:SLOT_TO [...]");
        const int slotCount = S3KRam.TotalObjectSlots;
        var windows = new int[args.Length-3][];
        int last = -1;
        for (int i = 3; i < args.Length; i++) {
            var w = Array.ConvertAll(args[i].Split(':'), int.Parse);
            if (w.Length != 4 || w[0] < 0 || w[0] <= last || w[1] < w[0] || w[2] < 0 || w[3] < w[2] || w[3] >= slotCount)
                throw new ArgumentException("Expected sorted, disjoint inclusive input and slot windows");
            windows[i-3] = w;
            last = w[1];
        }
        BizHawkInstallation.Validate(Environment.GetEnvironmentVariable("BIZHAWK_HOME"));
        var rom = File.ReadAllBytes(args[0]);
        var game = RomIdentity.DetectGame(rom);
        if (game != "s3k")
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
        if (last >= movie.FrameCount) throw new InvalidDataException("Window exceeds movie");
        using (var host = GpgxHost.Open(args[0], movie.SyncSettings))
        using (var file = new FileStream(args[2], FileMode.CreateNew, FileAccess.Write))
        using (var output = new StreamWriter(new GZipStream(file, CompressionMode.Compress)))
        {
            int Byte(int location) => host.ReadMainRamByte(location);
            int Word(int location) => (Byte(location) << 8) | Byte(location + 1);
            int input = -1;
            int index = 0;
            var bytes = new byte[S3KRam.ObjectSlotSize];
            // _unkF66C is the Super Tails bird search cursor. Record it for
            // comparison only, including when no bird is active.
            const int birdCursor = 0xF66C;
            output.WriteLine("input,level_frame,vint,cam_x,cam_y,seed,cursor,response,slots");
            foreach (var frame in movie.OpenFrameStream())
            {
                if (frame.P2Active) throw new InvalidDataException("Expected a single input stream");
                apply(frame, host);
                host.Advance();
                ++input;
                if (host.CompletedFrame != input + 1) throw new InvalidDataException("Unexpected frame count");
                int[] w = windows[index];
                if (input < w[0]) continue;
                output.Write("{0},{1},{2},{3},{4},{5:X4}{6:X4},{7},", input, Word(S3KRam.LevelFrameCounter),
                    Word(S3KRam.VblankWord), Word(S3KRam.CameraXCopy), Word(S3KRam.CameraYCopy),
                    Word(S3KRam.RngSeed), Word(S3KRam.RngSeed + 2), Byte(birdCursor));
                int count = Math.Min(Word(S3KRam.CollisionResponseList), S3KRam.CollisionResponseCountClamp);
                for (int j=0; j<count; j+=2)
                {
                    if (j != 0) output.Write(' ');
                    output.Write(Word(S3KRam.CollisionResponseEntries + j).ToString("X4"));
                }
                output.Write(',');
                for (int s=w[2]; s<=w[3]; s++)
                {
                    int address=S3KRam.PlayerBase + s*S3KRam.ObjectSlotSize;
                    if ((Word(address) | Word(address+2)) == 0) continue;
                    for (int j=0; j<bytes.Length; ++j) bytes[j]=(byte)Byte(address+j);
                    output.Write("{0}:{1} ", s, BitConverter.ToString(bytes).Replace("-", ""));
                }
                output.WriteLine();
                if (input == w[1]) {
                    Console.WriteLine("Inputs {0}..{1}, slots {2}..{3}",w[0],w[1],w[2],w[3]);
                    if (++index == windows.Length) break;
                }
            }
            if (index != windows.Length) throw new EndOfStreamException();
        }
    }
}
