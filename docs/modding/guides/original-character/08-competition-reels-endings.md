# Part 8, Competition, reels and endings

*[MICA and TALON tutorial](README.md), part 8 of 9. Checkpoint is the finished example's [`CompetitionPresentation`](../../../../examples/mica-and-talon/src/main/java/micaandtalon/CompetitionPresentation.java), [`ReelPresentation`](../../../../examples/mica-and-talon/src/main/java/micaandtalon/ReelPresentation.java) and the ending loaders.*

| You build | You learn | Checkpoint |
| --- | --- | --- |
| MICA and TALON in S3K Competition, on Casino Night and bonus slot reels, and across all three endings | Miniature and menu banks, reel faces, ending sets and who owns each screen seat | `examples/mica-and-talon` |

These are the final and rarest surfaces in the trilogy. Every one of them is completely optional, so you can ship and playtest your character mod long before drawing ending photos or 2P miniatures. Each follows part 6's exact pattern (native frame numbers in a text table, your drawings and palette, and the game keeping full control of timing and physics). The new wrinkle here is knowing **which character owns which seat**.

## Steps

### 1. Competition miniatures

Sonic 3 & Knuckles' Competition mode renders tiny 2P racers using a dedicated miniature frame bank separate from your normal playable sheet. Two stage surfaces cover them, `S3K_COMPETITION` for the body and `S3K_COMPETITION_TAIL` for a separate appendage like Tails' spinning tails.

Because TALON's wings are drawn into his body, his tail bank needs to disappear. Simply leaving a bank out tells OpenGGF to keep the stock art, so `CompetitionPresentation` binds a 1×1 transparent frame to all 16 tail selectors instead.

```java
// CompetitionPresentation.talon(...)
var blank = new StageSpriteSet.Frame(new CharacterPresentation.Image(1, 1, new byte[] {0}), 0, 0);
var tails = new LinkedHashMap<Integer, StageSpriteSet.Frame>();
for (int i = 0; i < 16; i++) tails.put(i, blank);
```

Race mechanics remain completely native. Your chosen team populates the existing Sonic, Tails and Knuckles wheel slots, and each miniature runs on its slot's native Competition physics.

### 2. Competition menus

The Competition character wheel, results screen and records table display a full-body portrait alongside a small record icon. Calling `withCompetitionPortraits` supplies both images, each with its own origin and 16-colour palette, while the wheel's depth scaling, shadows, scrolling and fades remain stock.

![MICA's and TALON's Competition art showing full-body menu portraits, small record icons and a miniature racing frame for each character.](images/competition-art.png)

### 3. Slot-reel symbols

Sonic 2's Casino Night slot machines and Sonic 3 & Knuckles' slot bonus stage show a 32×32 portrait tile for the characters. `ReelFace` holds one normal image and one optional powered image, each with its own palette.

```java
// ReelPresentation.load(...)
var face = new CharacterPresentation.ReelFace(
        normal.image(), powered == null ? null : powered.image(),
        normal.rgb(), powered == null ? null : powered.rgb());
return Map.of(CharacterPresentation.Host.S2, face, CharacterPresentation.Host.S3K, face);
```

The leader owns Sonic's reel symbol and the first sidekick owns Tails' symbol. Every other prize icon and the entire payout table stay native.

![The four 32x32 slot-reel faces drawn for the example, showing MICA, Gilded MICA, TALON and Solar TALON.](images/reel-symbols.png)

### 4. Endings

Each game's ending sequence uses distinct actor sprites keyed by `EndingSpriteSet.Surface`.

| Game | Surfaces | Who owns them |
| --- | --- | --- |
| Sonic 1 | `S1_ENDING` | Leader |
| Sonic 2 | `S2_ENDING`, `S2_SUPER`, `S2_FLOAT` | Leader |
| Sonic 2 | `S2_PHOTOS` (photos 1 to 3), `S2_TORNADO_PILOT` | First sidekick |
| Sonic 3 & Knuckles | `S3K_NORMAL_POSE`, `S3K_POWERED_POSE`, `S3K_PLAYER`, `S3K_POWERED_PLAYER`, `S3K_PASSENGER`, `S3K_EYECATCH` | Leader |
| Sonic 3 & Knuckles | `S3K_TORNADO_PILOT`, `S3K_MINI_TORNADO_PILOT`, partner seat of `S3K_EYECATCH` | First sidekick |

Always watch what the native ending actually depicts before drawing for it. Sonic 2's sepia ending photos show Tails and the animals *searching for* the missing Sonic, so those photos belong to the sidekick (TALON supplies them, MICA does not). Photo 0 always stays native.

When a leader plays solo, there is no active sidekick to supply the partner's scenes. To keep your duo together in solo endings too, the leader can bind their partner's art under the `SOLO` surfaces (`S2_SOLO_PHOTOS`, `S2_SOLO_TORNADO_PILOT`, `S3K_SOLO_TORNADO_PILOT`, `S3K_SOLO_MINI_TORNADO_PILOT` and `S3K_SOLO_EYECATCH`). `MicaEndings` binds TALON's banks this way so even a solo MICA is rescued and joined on the final card by TALON. Leave any `SOLO` surface blank if you prefer the stock host character to appear there.

**Seats matter in Sonic 3 & Knuckles.** A Sonic-archetype leader takes the Sonic seat and their partner flies from the Tails seat, while a Tails-archetype leader reverses the seats. The cockpit, mid-size Tornado and final card each use a distinct native selector per seat, documented on `EndingSpriteSet.Surface`.

Ending frame tables introduce one extra directive, `palette <bank> <image>`, naming the PNG whose 16 colours that ending bank uses. Loading the tables takes just a few lines of Java.

```java
// MicaEndings.java
result.putAll(FrameTable.read(assets, "art/mica/endings/s1/frames.txt").endings());
result.putAll(FrameTable.read(assets, "art/mica/endings/s2/frames.txt").endings());
```

![Ending artwork from the example showing MICA's Sonic 3 & Knuckles reunion pose, Gilded MICA flying in the rescue and TALON's monochrome Sonic 2 search photo.](images/ending-art.png)

Planes, animals, banners, camera paths and scene timings stay completely native. Powered ending poses automatically use your live super-form palette, and the ending fades apply cleanly to your colours.

**How you know it worked.** Open Competition mode in Sonic 3 & Knuckles, spin a Casino Night slot machine in Sonic 2, or watch an ending sequence with MICA and TALON enabled. Your character appears on every pose the scene plays, while vehicles, banners and other actors stay native and uncorrupted.

<details>
<summary>The Tornado cockpit crops</summary>

`S2_TORNADO_PILOT` and `S3K_TORNADO_PILOT` replace only the pilot sitting inside the Tornado's cockpit using 24×16 crops at fixed hotspots and native pilot frame selectors. The plane body, wings and struts stay ROM-backed. Because Sonic 2 and Sonic 3 & Knuckles share the same side-view cockpit geometry, one crop set serves both games. TALON's live as `pilot-*.png` under [`art/talon/endings/`](../../../../examples/mica-and-talon/art/talon/endings).

</details>

<details>
<summary>Where to read more in the API reference</summary>

- [S3K Competition miniature presentation](../../characters.md#s3k-competition-miniature-presentation)
- [S3K Competition menu identity](../../characters.md#s3k-competition-menu-identity), listing every native screen and ROM owner
- [Optional reel portraits](../../characters.md#optional-reel-portraits)
- The ending section of the [presentation contract](../../characters.md#presentation-contract)

</details>

Next up is **[Part 9, proving it](09-proving-it.md)**, where you verify your character with lockstep captures, automated checks and gameplay footage.
