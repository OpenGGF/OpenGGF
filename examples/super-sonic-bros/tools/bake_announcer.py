#!/usr/bin/env python3
"""Bake the announcer's arena sound into the shipped clips.

Purpose: the announcer is recorded dry (VOICES.md); this gives every line the arena sound the owner picked in the
2026-12-05 audition (variant D, a blend of a big hall and a stadium PA) and tags each clip with its speech length.
Inputs: the dry masters voice-src/ann-*.ogg (kept outside the jar), FFmpeg with libvorbis, NumPy.
Outputs: src/main/resources/audio/voice/ann-*.ogg, mono 48 kHz Ogg/Vorbis quality 4, each carrying the Vorbis comment
SPEECH_SAMPLES=<the dry master's sample count> (its last granule position, the length the game used for the dry clip). VoiceClips times the voice queue from that tag, so the next line starts
when the words end and the reverb tail rings on under it.
Origin: Super Sonic Bros. announcer audition, 2026-12-05 (variants A-D rendered into Door 11; D chosen).
Usage: python3 examples/super-sonic-bros/tools/bake_announcer.py [ID...]      (default: every voice-src/ann-*.ogg)

The chain, in order:
  1. Front end: high-pass 90 Hz, low-pass 10 kHz, +3 dB at 110 Hz (weight), +2 dB at 1.2 kHz and +4 dB at 3.2 kHz
     (presence), 6 dB of drive into a tanh soft clipper and back down (light saturation).
  2. Slapback: the line repeated 150 ms later at -10 dB and 300 ms later at -22 dB.
  3. Hall: a synthetic impulse response (RT60 1.65 s, pre-delay 50 ms, fixed seed) mixed in at -12 dB, which leaves
     the tail 8-12 dB under the speech.
  4. Bus: 3:1 compression from -20 dB (10 ms attack, 220 ms release), then a limiter.
  5. Level: the first dry-length of the result matches the dry clip's RMS, peaks at most -1 dBFS, and the tail is
     trimmed where it falls 60 dB under the peak (20 ms fade).
The impulse response, the noise and every filter are deterministic, so a re-bake reproduces the same audio.
"""
import struct
import subprocess
import sys
from pathlib import Path

import numpy as np

MOD = Path(__file__).resolve().parents[1]
SOURCES = MOD / "voice-src"
VOICE = MOD / "src/main/resources/audio/voice"
SR = 48000
VORBIS_QUALITY = 4
FRONT_END = ("highpass=f=90,lowpass=f=10000,equalizer=f=110:t=q:w=0.9:g=3,"
             "equalizer=f=1200:t=q:w=1.2:g=2,equalizer=f=3200:t=q:w=1:g=4,"
             "volume=6dB,asoftclip=type=tanh,volume=-6dB")
SLAPBACK = ((0.150, -10.0), (0.300, -22.0))
HALL_RT60, HALL_PREDELAY, HALL_SEED, HALL_WET_DB = 1.65, 0.050, 4, -12.0
BUS = "acompressor=threshold=-20dB:ratio=3:attack=10:release=220:makeup=1.5,alimiter=limit=0.9:level=disabled"


def db(v):
    return 10 ** (v / 20)


def decode(path, af=None):
    cmd = ["ffmpeg", "-v", "error", "-i", str(path)] + (["-af", af] if af else [])
    cmd += ["-ac", "1", "-ar", str(SR), "-f", "f32le", "-"]
    return np.frombuffer(subprocess.run(cmd, capture_output=True, check=True).stdout, np.float32).astype(np.float64)


def granule(path):
    """The Ogg stream's total sample count: its last page's granule position, as ui/VoiceClips reads it."""
    data = Path(path).read_bytes()
    at, last = 0, -1
    while at < len(data):
        if data[at:at + 4] != b"OggS":
            raise ValueError(f"{path}: broken Ogg page at byte {at}")
        segments = data[at + 26]
        position = struct.unpack("<q", data[at + 6:at + 14])[0]
        if position != -1:
            last = position
        at += 27 + segments + sum(data[at + 27:at + 27 + segments])
    if last <= 0:
        raise ValueError(f"{path}: no granule position")
    return last


def ffilter(x, af):
    p = subprocess.run(["ffmpeg", "-v", "error", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", "-", "-af", af,
                        "-f", "f32le", "-"], input=x.astype(np.float32).tobytes(), capture_output=True, check=True)
    return np.frombuffer(p.stdout, np.float32).astype(np.float64)


def band(noise, lo, hi):
    f = np.fft.rfftfreq(len(noise), 1 / SR)
    s = np.fft.rfft(noise)
    s[(f < lo) | (f >= hi)] = 0
    return np.fft.irfft(s, len(noise))


def hall_ir():
    """Ten early reflections over 60 ms after the pre-delay, then diffuse noise whose low band (< 400 Hz) decays 1.2x
    slower and high band (>= 3 kHz) 2x faster than the RT60, building up over 30 ms. Unit energy."""
    rng = np.random.default_rng(HALL_SEED)
    n = int(SR * (HALL_PREDELAY + HALL_RT60 * 1.3))
    t = np.arange(n) / SR
    noise = rng.standard_normal(n)
    tail = np.zeros(n)
    for lo, hi, k in ((0, 400, 1.2), (400, 3000, 1.0), (3000, 20000, 0.5)):
        tail += band(noise, lo, hi) * 10 ** (-3 * np.clip(t - HALL_PREDELAY, 0, None) / (HALL_RT60 * k))
    tail[t < HALL_PREDELAY] = 0
    tail *= np.clip((t - HALL_PREDELAY) / 0.03, 0, 1)
    er = np.zeros(n)
    for d, g in zip(rng.uniform(0.004, 0.06, 10), np.linspace(0.6, 0.2, 10)):
        er[int((HALL_PREDELAY + d) * SR)] += g * rng.choice([-1, 1])
    ir = er * 0.5 + tail / np.sqrt((tail ** 2).sum())
    return ir / np.sqrt((ir ** 2).sum())


def convolve(x, ir):
    n = len(x) + len(ir) - 1
    size = 1 << int(np.ceil(np.log2(n)))
    return np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(ir, size), size)[:n]


def trim(y, floor_db=-60.0):
    blk = SR // 200
    nb = len(y) // blk
    r = np.sqrt((y[:nb * blk].reshape(nb, blk) ** 2).mean(1) + 1e-20)
    above = np.nonzero(r > np.abs(y).max() * db(floor_db))[0]
    y = y[:min(len(y), (above[-1] + 1) * blk) if len(above) else len(y)].copy()
    fade = min(len(y), SR // 50)
    y[len(y) - fade:] *= np.linspace(1, 0, fade)
    return y


def bake(source, ir):
    dry = decode(source)
    x = decode(source, FRONT_END)
    y = np.concatenate([x, np.zeros(int(0.35 * SR))])
    slap = np.zeros_like(y)
    for delay, gain_db in SLAPBACK:
        k = int(delay * SR)
        slap[k:k + len(x)] += db(gain_db) * x
    y = y + slap
    y = np.concatenate([y, np.zeros(len(ir) - 1)]) + db(HALL_WET_DB) * convolve(y, ir)
    y = ffilter(y, BUS)
    y *= np.sqrt((dry ** 2).mean()) / np.sqrt((y[:len(dry)] ** 2).mean())
    peak = np.abs(y).max()
    if peak > db(-1):
        y *= db(-1) / peak
    return dry, trim(y)


def encode(path, y, speech_samples):
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", "-",
                    "-fflags", "+bitexact", "-flags:a", "+bitexact", "-map_metadata", "-1",
                    "-c:a", "libvorbis", "-q:a", str(VORBIS_QUALITY),
                    "-metadata", f"SPEECH_SAMPLES={speech_samples}", str(path)],
                   input=y.astype(np.float32).tobytes(), check=True)


def main(ids):
    sources = [SOURCES / f"{i}.ogg" for i in ids] if ids else sorted(SOURCES.glob("ann-*.ogg"))
    ir = hall_ir()
    print("id\tspeech_ticks\tfile_ticks")
    for source in sources:
        speech = granule(source)
        _, y = bake(source, ir)
        encode(VOICE / source.name, y, speech)
        print(f"{source.stem}\t{-(-speech * 60 // SR)}\t{-(-len(y) * 60 // SR)}")


if __name__ == "__main__":
    main(sys.argv[1:])
