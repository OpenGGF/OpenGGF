// Observe the first Chaotix demo's link segments without touching game RAM (#1741).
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

    internal static void Run(byte[] rom, string hash, string path)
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
            output?.WriteLine("segments distance marker " + hash);
            Observe(core, output);
        }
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
