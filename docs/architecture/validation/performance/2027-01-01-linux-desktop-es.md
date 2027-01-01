# Linux desktop OpenGL ES and ARM64 checks

[Issue #1868](https://github.com/OpenGGF/OpenGGF/issues/1868) asks about the
Anbernic RG40XX H. No handheld was used. The Linux game still needs an X11 or
Wayland session and a driver that can create a window through GLFW. A firmware
that exposes only DRM/KMS or a framebuffer needs a suitable display server or
compositor, EGL and an ES 3.0 driver. The build also needs a compatible 64-bit
Linux userspace. Check these on the device before drawing conclusions about
the 1 GB memory limit or frame rate.

## Window and rendering

On an x86-64 Linux PC, an isolated Xvfb display with software Mesa opened the
normal game window on GL 4.6 core. Forcing `-Dopenggf.desktop.gl=es` or setting
`MESA_GL_VERSION_OVERRIDE=3.1` for automatic fallback opened ES 3.0 with
`MESA_GLES_VERSION_OVERRIDE=3.0`. All three read back a magenta pixel and
swapped buffers. The ES window restored the previous driver on close.

For the pictures, use [surfaceless EGL](../../../../tools/testing/README.md)
and a separate JVM per API and route. The local probe used Java 25.0.5.1,
`-Xmx512m -XX:ActiveProcessorCount=4`, Mesa 26.3.3 llvmpipe with four threads,
no audio device and an empty working directory. It compared desktop core
GLSL 4.10 against ES GLSL 3.00 with the ES version capped as above. The
first comparison used the capture code in `90bf6c5ac6`. Repeating it on
`6da494ae6b` after consolidating context ownership and again after fixing
headless cleanup produced the same PNGs.

- The hub, Display and Controls used a 640 × 480 pbuffer, with a 320 × 224
  menu at 2× and 16 black pixels above and below. The headings, selected rows,
  values, help text and key prompts fit and were readable in the English
  stills. Small logo lettering is less clear. Physical size and viewing
  distance on the handheld are still open questions.
- Independent hub starts differed at 40,931 pixels. `MasterTitleScreen`
  places five to seven clouds with a fresh `Random`. Repeating its placement
  with seed 1868 in the probe only, using each context’s own textures,
  gave identical RGBA pixels on all three screens. The game still randomises
  its clouds.
- `GameplayCaptureSession` drew 240 neutral steps at 320 × 224 with Sonic
  alone in each first act. The probe used the verified REV01 cartridges,
  locked-on S3&K with the intro skipped, and the USA CD CHD. All twelve
  RGBA comparisons at steps 60, 120 and 240 matched exactly.

## Peak resident memory on the PC

Linux `/proc/self/status` reports the process high-water mark in `VmHWM`.
The probe sampled it after graphics boot, after menu readback and through
step 240 in each fresh level process. The table gives the highest reading across
three runs at each checkpoint, rounded to MiB.

| Checkpoint | GL core | ES 3.0 |
|---|---:|---:|
| Headless game boot with graphics | 204 | 229 |
| Hub, Display and Controls | 336 | 342 |
| Green Hill | 334 | 331 |
| Emerald Hill | 346 | 340 |
| Angel Island | 375 | 377 |
| Palmtree Panic | 363 | 360 |

These short runs include the JVM and software renderer. The largest sample
used about 37% of 1 GiB. Native ARM allocation, graphics memory, the OS,
audio, rewind history, game transitions and mods can all change the budget.

## Closing a boot before a level loads

On `7e59ff9804` the ROM-free CI job twice exited with code 134 at
`TestMmzBossMusic`. Running that sequence locally without the disc showed
`GraphicsManager.resetState` calling `glDeleteProgram` after the headless
context had closed. The test constructs the boot before borrowing the disc,
so the missing disc takes the early exit. The boot now cleans up its graphics
while the context is current. The same sequence completed with the expected
three media skips and all five Sonic CD cases passed with local media.
`TestSurfacelessEglContext` covers early close and reset on both APIs.
