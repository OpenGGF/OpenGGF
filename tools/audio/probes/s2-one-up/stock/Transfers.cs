// S2 REV01 w20107-23600 transfer observer for the December 2026 1-up investigation.
// capture.sh pins the power-on BK2, host source, GPGX core and ROM. No memory writes.
// Output is frame,site,request,slot,A7,PC. The comparison needs no state dump.
using System;
using System.IO;
using System.Text;
using OpenGGF.BizHawk.Headless;

class Transfers
{
    static void Main(string[] args)
    {
        var installation = BizHawkInstallation.Validate(Environment.GetEnvironmentVariable("BIZHAWK_HOME"));
        Bk2Movie movie = Bk2Reader.Read(args[1]);
        Console.WriteLine("Host {0}, movie {1}, frames {2}", installation.ManagedVersion,
                          movie.GameName, movie.FrameCount);
        int row = 0, count = 0, pending = -1, addr = -1;
        using (var trace = new StreamWriter(new FileStream(args[2], FileMode.CreateNew), new UTF8Encoding(false)))
        using (var host = GpgxHost.Open(args[0], movie.SyncSettings))
        {
            Action<bool> take = music =>
            {
                if (pending >= 0) throw new Exception("unfinished transfer");
                int id = (byte)host.ReadCpuRegister("M68K D0");
                int slot = music ? 4 : (ushort)host.ReadCpuRegister("M68K D1");
                uint sp = host.ReadCpuRegister("M68K A7");
                uint destination = host.ReadCpuRegister("M68K A1");
                // Shipped fixBugs=0 checks four SFX slots. The fixed loop stops at three.
                if (id == 0 || (!music && slot > 3) || destination != 0xA01B80)
                    throw new Exception("invalid request arguments at " + row);
                addr = music ? 0x1B88 : 0x1B89 + slot;
                if (host.ReadZ80RamByte(addr) != (music ? 0x80 : 0))
                    throw new Exception("occupied destination at " + row);
                trace.WriteLine("{0},{1},{2},{3},{4},{5}", row, music ? "music" : "sfx",
                                id, slot, sp, music ? 0x10C0 : 0x10D6);
                pending = id;
                count++;
            };
            Action confirm = () =>
            {
                if (pending < 0) return;
                if (host.ReadZ80RamByte(addr) != pending) throw new Exception("store mismatch at " + row);
                pending = -1;
            };
            // sndDriverInput (s2.asm:1270-1331). Observe each store and confirm at its successor.
            using (host.RegisterExecuteCallback(0x10C0, () => take(true)))
            using (host.RegisterExecuteCallback(0x10D6, () => take(false)))
            using (host.RegisterExecuteCallback(0x10C4, confirm))
            using (host.RegisterExecuteCallback(0x10DA, confirm))
            {
                foreach (Bk2Frame input in movie.OpenFrameStream())
                {
                    S1TraceCaptureRunner.ApplyFrame(input, host);
                    host.Advance();
                    if (host.CompletedFrame != row + 1) throw new Exception("frame counter at " + row);
                    if (++row == 23600) break;
                }
                if (row != 23600 || pending >= 0) throw new Exception("incomplete observation");
                Console.WriteLine("Completed {0}, verified stores {1}", row, count);
            }
        }
    }
}
