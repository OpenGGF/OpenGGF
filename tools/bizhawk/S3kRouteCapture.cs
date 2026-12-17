// Build a local V5 reference from the physical inputs actually applied by S3kRouteProbe.
// Inputs: the probe's ROM, sync movie, route, roster, tail, level and menu wait, plus a new directory.
// Origin: December 2026 cold-start checks of the Sandopolis ring bounce and Mushroom Hill exit.
// The movie requires this host's menu selection. It is not a standalone power-on recording.
using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using OpenGGF.BizHawk.Headless;

internal sealed class S3kRouteCapture : IGpgxHost, ICpuRegisterReader
{
    private sealed class Sample
    {
        internal int Row;
        internal string Buttons;
        internal string State;
    }

    private readonly GpgxHost core;
    private readonly List<Sample> samples;
    private readonly IDisposable title;
    private readonly byte entry;
    private readonly int player, wait;
    private bool seenTitle, selected;
    private int pulses, waits;

    private S3kRouteCapture(GpgxHost core, List<Sample> samples, string[] args)
    {
        this.core = core;
        this.samples = samples;
        entry = S3kRouteProbe.LevelEntry(args[5], out _);
        player = int.Parse(args[3]);
        wait = int.Parse(args[6]);
        title = core.RegisterExecuteCallback(0x41D4, () => seenTitle = true);
    }

    public int CompletedFrame => core.CompletedFrame;
    public bool IsLagged => core.IsLagged;
    public int LagCount => core.LagCount;
    public void ClearButtons() => core.ClearButtons();
    public void SetButton(string name, bool value) => core.SetButton(name, value);
    public IDisposable RegisterExecuteCallback(uint pc, Action action) => core.RegisterExecuteCallback(pc, action);
    public byte ReadMainRamByte(int off) => core.ReadMainRamByte(off);
    public uint ReadCpuRegister(string name) => core.ReadCpuRegister(name);
    public void Dispose() => title.Dispose();

    public void Advance()
    {
        // Reapply only the menu choices. From Start onwards this pass only reads
        // the cartridge. Neither pass has access to a Java replay or a donor trace.
        if (seenTitle && !selected)
        {
            if (core.ReadMainRamByte(S3KRam.GameMode) != 0x28)
            {
                if (waits != 0 || pulses >= 120) throw new InvalidDataException("Data Select not reached");
                if ((pulses++ & 1) == 0) core.WriteMainRamByte(0xFF86, 2);
            }
            else if (waits++ == wait)
            {
                S3kRouteProbe.Select(core, entry, player);
                selected = true;
            }
        }
        int physical = CompletedFrame;
        if (physical >= samples.Count) throw new InvalidDataException("Recorder requested unrecorded input");
        core.Advance();
        var first = samples[physical];
        if (S3kRouteProbe.State(core, first.Row, 0) != first.State)
            throw new InvalidDataException("Cartridge observations changed at physical input " + physical);
    }

    private static void WriteEntry(ZipArchive zip, string name, byte[] bytes)
    {
        ZipArchiveEntry entry = zip.CreateEntry(name);
        entry.LastWriteTime = new DateTimeOffset(1980, 1, 1, 0, 0, 0, TimeSpan.Zero);
        using (var stream = entry.Open()) stream.Write(bytes, 0, bytes.Length);
    }

    private static string ReadText(ZipArchive zip, string name)
    {
        using (var reader = new StreamReader(zip.GetEntry(name).Open())) return reader.ReadToEnd();
    }

    private static void WriteMovie(string source, string movie, List<Sample> samples)
    {
        const string Key = "LogKey:#Power|Reset|#P1 Up|P1 Down|P1 Left|P1 Right|P1 A|P1 B|P1 C|P1 Start|"
                         + "#P2 Up|P2 Down|P2 Left|P2 Right|P2 A|P2 B|P2 C|P2 Start|";
        var log = new StringBuilder("[Input]\n" + Key + "\n");
        foreach (var sample in samples)
        {
            string p = sample.Buttons;
            log.Append("|..|").Append(p, 0, 4).Append(p, 5, 3).Append(p[4]).Append("|........|\n");
        }
        log.Append("[/Input]\n");
        using (var src = File.OpenRead(source))
        using (var original = new ZipArchive(src, ZipArchiveMode.Read))
        using (var dst = new FileStream(movie, FileMode.CreateNew, FileAccess.Write))
        using (var target = new ZipArchive(dst, ZipArchiveMode.Create))
        {
            string[] lines = ReadText(original, "Header.txt").Split(new[] {'\r', '\n'}, StringSplitOptions.RemoveEmptyEntries);
            string header = string.Join("\n", lines.Where(s => !s.StartsWith("Author ") && !s.StartsWith("rerecordCount ")));
            header += "\nAuthor OpenGGF fixed-input probe (requires level selection host)\nrerecordCount 0\n";
            WriteEntry(target, "Header.txt", Encoding.UTF8.GetBytes(header));
            WriteEntry(target, "SyncSettings.json", Encoding.UTF8.GetBytes(ReadText(original, "SyncSettings.json")));
            WriteEntry(target, "Input Log.txt", Encoding.UTF8.GetBytes(log.ToString()));
        }
    }

    private static string Hash(string path)
    {
        using (var hasher = SHA256.Create())
        using (var file = File.OpenRead(path))
            return BitConverter.ToString(hasher.ComputeHash(file)).Replace("-", "");
    }

    private static StreamWriter Sink(string root, string name, bool compress = true)
    {
        Stream stream = new FileStream(Path.Combine(root, name + (compress ? ".gz" : "")), FileMode.CreateNew, FileAccess.Write);
        if (compress) stream = new GZipStream(stream, CompressionLevel.Fastest);
        return new StreamWriter(stream, new UTF8Encoding(false));
    }

    private static string Decode(Bk2Frame f)
    {
        if (f.Power || f.Reset || f.P2Active) throw new InvalidDataException("Unexpected system or P2 button");
        return string.Concat(f.P1Up ? "U" : ".", f.P1Down ? "D" : ".", f.P1Left ? "L" : ".",
            f.P1Right ? "R" : ".", f.P1Start ? "S" : ".", f.P1A ? "A" : ".", f.P1B ? "B" : ".", f.P1C ? "C" : ".");
    }

    // The single-stage legacy writer always labels the players as Sonic and Tails
    // and ends at a mode change. Use the production run writer for all rosters.
    private sealed class Segments : IS3KCompleteRunSegmentSink, IDisposable
    {
        private readonly string root;
        private string current;
        private S3KSegmentStreams streams;
        private TextWriter between;

        internal Segments(string root) { this.root = root; }

        public S3KSegmentStreams BeginSegment(S3KSegmentArm arm)
        {
            if (streams != null) throw new InvalidDataException("Previous segment is still open");
            current = arm.DirToken;
            string dir = Path.Combine(root, current);
            Directory.CreateDirectory(dir);
            streams = new S3KSegmentStreams(Sink(dir, "physics.csv"),
                    Sink(dir, "aux_state.jsonl"), Sink(dir, "hardware_timing.jsonl"));
            return streams;
        }

        public void EndSegment(RunManifestSegment entry, string json)
        {
            if (current != entry.Dir || streams == null) throw new InvalidDataException("Wrong segment closed");
            CloseSegment();
            using (var output = Sink(Path.Combine(root, current), "metadata.json", false)) output.Write(json);
            Console.WriteLine("SEGMENT {0} offset={1} rows={2}", current, entry.Bk2FrameOffset, entry.TraceFrameCount);
        }

        public TextWriter OpenInterstitialHardwareTimingStream()
        {
            if (between != null) throw new InvalidDataException("Duplicate interstitial stream");
            return between = Sink(root, "hardware_timing_interstitial.jsonl");
        }

        private void CloseSegment()
        {
            streams?.PhysicsCsv.Dispose();
            streams?.AuxStateJsonl.Dispose();
            streams?.HardwareTimingJsonl.Dispose();
            streams = null;
        }

        public void Dispose()
        {
            CloseSegment();
            between?.Dispose();
        }
    }

    // Replay from power-on. Keep only the source pad on inputs where both
    // Poll_Controllers (sonic3k.asm:1299-1304) and LevelLoop (sonic3k.asm:7916-7926)
    // run exactly once. Pauses, split boundaries and resets require separate handling.
    private static int ExportPolledInput(string[] args)
    {
        if (args.Length != 6)
            throw new ArgumentException("--polled-input ROM POWER_ON_BK2 FIRST_PHYSICAL COUNT NEW_ROUTE_BK2");
        string path = Path.GetFullPath(args[5]);
        if (File.Exists(path) || Directory.Exists(path)) throw new IOException("Choose a new route path");
        S3kRouteProbe.VerifyCartridge(args[1]);
        var movie = Bk2Reader.Read(args[2]);
        int start = int.Parse(args[3]), count = int.Parse(args[4]);
        if (start < 0 || count <= 0 || count > movie.FrameCount - start)
            throw new ArgumentOutOfRangeException("Invalid physical range");
        // Use the same TraceChaser mapping as MovieEndpointProbe, including
        // system and partner inputs before the requested interval.
        var map = typeof(S1TraceCaptureRunner).GetMethod("ApplyFrame",
                BindingFlags.NonPublic | BindingFlags.Static)
                ?? throw new MissingMethodException("TraceChaser input mapping changed");
        var apply = (Action<Bk2Frame, IGpgxHost>)map.CreateDelegate(typeof(Action<Bk2Frame, IGpgxHost>));
        var log = new StringBuilder("[Input]\n" + S3kRouteProbe.Key + "\n");
        int polls = 0, steps = 0, index = 0, kept = 0;
        using (var host = GpgxHost.Open(args[1], movie.SyncSettings))
        using (host.RegisterExecuteCallback(0x10DE, () => polls++))
        using (host.RegisterExecuteCallback(0x6520, () => steps++))
        {
            foreach (var frame in movie.OpenFrameStream())
            {
                polls = steps = 0;
                apply(frame, host);
                host.Advance();
                if (host.CompletedFrame != index + 1) throw new InvalidDataException("Controller stream lost alignment");
                if (index >= start)
                {
                    string pad = Decode(frame);
                    if (polls != steps || polls > 1)
                        throw new InvalidDataException($"Input {index} has {polls} controller polls and {steps} level steps");
                    if (polls == 1)
                    {
                        log.Append('|').Append(pad).Append("|........|\n");
                        kept++;
                    }
                    else Console.WriteLine("UNPOLLED index={0} offset={1}", index, index - start);
                }
                if (++index == start + count) break;
            }
        }
        if (index != start + count || kept < 2) throw new InvalidDataException("Incomplete route");
        log.Append("[/Input]\n");
        using (var file = new FileStream(path, FileMode.CreateNew, FileAccess.Write))
        using (var zip = new ZipArchive(file, ZipArchiveMode.Create))
            WriteEntry(zip, "Input Log.txt", Encoding.UTF8.GetBytes(log.ToString()));
        Console.WriteLine("POLLED first={0} count={1} kept={2} source={3} route={4}",
                start, count, kept, Hash(args[2]), Hash(path));
        return 0;
    }

    private static int Main(string[] args)
    {
        CultureInfo.CurrentCulture = CultureInfo.InvariantCulture;
        if (args.Length > 0 && args[0] == "--polled-input") return ExportPolledInput(args);
        if (args.Length != 8 || !(args[5] == "mhz1" || args[5] == "soz2" || args[5] == "dez1"))
            throw new ArgumentException("ROM SYNC_BK2 ROUTE PLAYER NEUTRAL_TAIL mhz1|soz2|dez1 MENU_WAIT NEW_DIR");
        string root = Path.GetFullPath(args[7]);
        if (File.Exists(root) || Directory.Exists(root)) throw new IOException("Choose a new output directory");
        var samples = new List<Sample>();
        var probe = new S3kRouteProbe((host, pad, row) =>
        {
            if (host.CompletedFrame != samples.Count + 1) throw new InvalidDataException("Missing physical input");
            samples.Add(new Sample { Row = row, Buttons = pad, State = S3kRouteProbe.State(host, row, 0) });
        });
        int exit = probe.Run(args.Take(7).ToArray(), includeLastUpdate: true);
        if (exit != 0 && exit != 2) throw new InvalidDataException("Input probe failed");
        Directory.CreateDirectory(root);
        string moviePath = Path.Combine(root, Path.GetFileName(root) + ".bk2");
        WriteMovie(args[1], moviePath, samples);
        var movie = Bk2Reader.Read(moviePath);
        if (movie.FrameCount != samples.Count ||
                !movie.OpenFrameStream().Select(Decode).SequenceEqual(samples.Select(s => s.Buttons)))
            throw new InvalidDataException("Physical buttons did not round-trip");
        string manifest;
        using (var raw = GpgxHost.Open(args[0], movie.SyncSettings))
        using (var host = new S3kRouteCapture(raw, samples, args))
        using (var sink = new Segments(root))
        using (var init = Sink(root, "initialization_timing.jsonl"))
        using (var readiness = Sink(root, "initialization_hardware_timing.jsonl"))
        {
            var result = S3KCompleteRunCaptureRunner.Capture(movie, host, Path.GetFileName(root),
                Path.GetFileName(moviePath), DateTime.UtcNow.ToString("yyyy-MM-dd"), movie.FrameCount,
                File.ReadAllBytes(args[0]), sink, true, init, readiness);
            if (!host.selected || host.CompletedFrame != samples.Count ||
                    result.Segments.Count == 0 || string.IsNullOrEmpty(result.RunManifestJson))
                throw new InvalidDataException("Incomplete route. Verified " + host.CompletedFrame + " of " + samples.Count);
            manifest = result.RunManifestJson;
            Console.WriteLine("CAPTURE segments={0} verified_inputs={1} source_result={2}",
                    result.Segments.Count, samples.Count, exit);
        }
        // Mono emits no gzip member if an optional timing writer received no rows.
        // Match TracePayloadCompressor.EmptyGzipMember after a clean close only.
        foreach (string path in Directory.EnumerateFiles(root, "*timing*.jsonl.gz", SearchOption.AllDirectories))
            if (new FileInfo(path).Length == 0)
                File.WriteAllBytes(path, new byte[] {
                    0x1f, 0x8b, 8, 0, 0, 0, 0, 0, 0, 3, 3, 0, 0, 0, 0, 0, 0, 0, 0, 0 });
        using (var output = Sink(root, "run_manifest.json", false)) output.Write(manifest);
        Console.WriteLine("VERIFIED sync={0} route={1} physical={2}", Hash(args[1]), Hash(args[2]), Hash(moviePath));
        return 0;
    }
}
