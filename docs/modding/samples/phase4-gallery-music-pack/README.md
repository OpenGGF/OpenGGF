# Phase 4 gallery music-pack sample

Start in the unpacked Creator Kit folder with Python 3 and JDK 25.
Use a new folder for the copy. The generator writes beside its source.
Move the script out before packaging.

```sh
mkdir ../gallery-demo
cp -R handbook/samples/phase4-gallery-music-pack ../gallery-demo/music
python3 ../gallery-demo/music/generate-assets.py
mv ../gallery-demo/music/generate-assets.py ../gallery-demo/
sh ./ggfmod package --input ../gallery-demo/music --out ../gallery-demo/music.jar
sh ./ggfmod validate ../gallery-demo/music.jar
```

Copy the resulting JAR into OpenGGF's `mods/` directory, enable it in the Mod
Manager, and choose Apply. It replaces Sonic 2 Emerald Hill (`0x81`, decimal
`129`) with a quiet two-second looping tone.

## Provenance and license

`gallery-theme.wav` is generated entirely by `generate-assets.py` from the sum
of 220 Hz and 330 Hz sine functions. It is original test data created for this
repository: no Sega, ROM, disassembly, recording, sample-library, or other
third-party audio is used. The generator and its generated waveform are
dedicated under CC0 1.0; see [`LICENSE`](LICENSE). Gallery CI can regenerate the
asset directly from this source. The generated WAV is intentionally not checked in.
