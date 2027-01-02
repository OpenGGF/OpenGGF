// Compare the ordinary Sonic CD attract demos across retail releases.
// Input is a verified CUE set, BIOS directory and matching BIOS SHA-1. No memory writes.
// Derived from player_reference_probe.cs and the December 2026 regional disc checks.
// Build with oracle_probe.cs via demo_native_probe.sh. Only observations go into the CSV.
using System;
using System.Collections.Generic;
using System.IO;
using BizHawk.Emulation.Common;
using BizHawk.Emulation.Cores;
using BizHawk.Emulation.Cores.Consoles.Sega.gpgx;
using BizHawk.Emulation.DiscSystem;

internal static class DemoProbe
{
    // demoDataPtr and MapSpr_Sonic in 2M Word RAM. Both columns of the two
    // stage-demo-catalogue.tsv tables agree for these three pairs.
    static string Stage(int input, int mapping) => (input, mapping) switch
    {
        (0x216C00, 0x21F200) => "R11A",
        (0x213600, 0x232C80) => "R43C",
        (0x214000, 0x22E760) => "R82A",
        _ => null
    };

    static void Capture(GPGX core, TextWriter output)
    {
        var ram = core.ServiceProvider.GetService<IMemoryDomains>()["68K RAM"];
        int Word(int offset) => (ram.PeekByte(offset) << 8) | ram.PeekByte(offset + 1);
        int Long(int offset) => (Word(offset) << 16) | Word(offset + 2);
        var pad = new Pad { Definition = core.ControllerDefinition };
        const int player = 0xD000; // objPlayerSlot, Level/_Definitions.inc:130-132
        var done = new HashSet<string>();
        var rows = new SortedDictionary<int, string>();
        output.WriteLine("stage,frame,levelFrames,index,x,xf,y,yf,vx,vy,g,angle,camx,camy,rings");
        for (int frame = 1; frame <= 31000; frame++)
        {
            pad.Start = frame == 599 || frame == 899 || frame == 1199;
            core.FrameAdvance(pad, true, true);
            core.GetSamplesSync(out _, out _);
            if (ram.PeekByte(player) != 1) continue;
            var stage = Stage(Long(0xF78A), Long(player + 4));
            if (stage == null || done.Contains(stage)) continue;

            // LevelStart clears demoMode before the last frame can be observed.
            // Retain that update when demoDataIndex reaches $800 after RunObjects
            // (Level/Main.asm:19-20,400-406 and Level/_Definitions.inc:306-307).
            int index = Word(0xF78E), iteration = Word(0x1504);
            if (iteration == 0 || index > 0x800 || (Word(0x1580) == 0 && index != 0x800)) continue;
            // A scroll can finish on a second video frame without another logic
            // update. Keep the last observation for that value of levelFrames.
            rows[iteration] = string.Join(",", stage, frame, iteration, index,
                (short)Word(player + 8), Word(player + 10), (short)Word(player + 12), Word(player + 14),
                (short)Word(player + 16), (short)Word(player + 18), (short)Word(player + 20),
                ram.PeekByte(player + 38), Word(0xF700), Word(0xF704), Word(0x1512));
            if (index != 0x800) continue;
            if (rows.Count != iteration) throw new InvalidDataException("Missing updates in " + stage);
            foreach (string row in rows.Values) output.WriteLine(row);
            rows.Clear();
            done.Add(stage);
            if (done.Count == 3) return;
        }
        throw new InvalidDataException("Incomplete attract cycle. Finished " + string.Join(", ", done));
    }

    public static void Main(string[] args)
    {
        if (typeof(GPGX).Assembly.GetName().Version != new Version(2, 11, 0, 0))
            throw new InvalidOperationException("Requires BizHawk 2.11");
        var firmware = new Firmware(args[1], args[2]);
        var disc = Disc.LoadAutomagic(args[0]);
        using var core = new GPGX(new CoreLoadParameters<GPGX.GPGXSettings, GPGX.GPGXSyncSettings>
        {
            Comm = new CoreComm(m => { }, (m, n) => { }, firmware, CoreComm.CorePreferencesFlags.None, null),
            Game = new GameInfo { Name = "Sonic CD demo comparison", System = "GEN" },
            Settings = new GPGX.GPGXSettings(), SyncSettings = new GPGX.GPGXSyncSettings(),
            Discs = { new CdAsset { DiscData = disc, DiscName = Path.GetFileName(args[0]) } },
            DeterministicEmulationRequested = true
        });
        using var output = new StreamWriter(new FileStream("demos.csv", FileMode.CreateNew));
        Capture(core, output);
    }
}
