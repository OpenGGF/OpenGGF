# Close and reopen, round 1

Base `1986a88e57`, desktop Java 25, 320 × 224 surfaceless EGL. Each writer played from
the start, saved and kept playing. Each reader opened the same level in a fresh JVM and
played only the remaining buttons. Row zero is the picture at the stop. There was no
drawing before that point. All following rows include a full draw and readback.

| Playthrough | Rows through next act | Gameplay differences | Different pictures | Sound requests | Sound differences |
| --- | ---: | ---: | ---: | ---: | ---: |
| Green Hill 1, second lamp, borrowed S2 Tails | 1,531 | 0 | 0 | 38 | 0 |
| Emerald Hill 1, back from half-pipe | 2,424 | 0 | 0 | 118 | 0 |
| Angel Island after fire reload, before the Act 2 sign | 2,481 | 0 | 2 | 155 | 0 |
| Palmtree Panic 1 after future warp | 2,001 | 0 | 1,793 | 174 | 0 |

The earlier experiment had already found three omissions. We kept the previous
buttons, the shield art binding and the spinning disc animator together with its cursor.

**Two more omissions in the initial comparison.**

1. The experiment substituted the cold sprite and scroll tables. All but Green Hill
   differed at the first picture. Keeping the registered tables fixed Emerald Hill.
2. Palmtree Panic stayed in the future at results. The first actor difference was at
   +1,822 and the first missing sound at +1,823. The program adapter silently skips
   the campaign when its flow has yet to open. Opening the session-only flow before
   applying the same snapshot let the act advance and restored all 174 requests.

Two unexplained symptoms remain. Angel Island differs at +0 and +1. Palmtree Panic
last differs at +1,834. No claim about samples, music phase, other teams or a phone.
