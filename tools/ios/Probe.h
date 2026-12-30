// Status 0 requires creation, the selected checks and successful shutdown.
int probe_has_engine(void);
// A null cartridge selects the ROM-free control.
int run_probe(const char *temporary_directory, const char *cartridge, int rewind_enabled);
