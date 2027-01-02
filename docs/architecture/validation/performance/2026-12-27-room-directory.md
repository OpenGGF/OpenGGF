# Master server room directory, 27 December 2026

At `0ea943f3f3` a request for 20 rooms in a directory of 8,192 allocated
541,104 bytes to send 4,503. Even a tick with no expired rooms allocated
598,784 bytes. Removing the full copy and sort brought those figures
down to 37,496 and 568 bytes with one connected browser.

## What changed

`SessionRegistry` removes stale direct rooms newest first and clears
their activation flags. It returns only the expired rooms. Once the
whole batch has gone, `RoomBroker` removes invitations, clears pending
access changes and unregisters each host with its original lease.

I first tried a separate pass for official rooms. It preserved the
responses but a filter with no matches took 106–113 µs of broker thread
CPU with 8,192 player rooms and a mix of official and pending rooms.
The baseline took 41–59 µs in the same test. I discarded that version
before committing it.

The browser now counts matches in one newest-first pass. For a page
starting at offset 40 with six configured official rooms, the first 34
matching player rooms can never reach the page. We keep candidates
starting at 34 because some of those six official rooms might be
unpublished, private or for another game. We sort just the matching
official rooms, put them first, then take the requested slice. Equal
ranks keep reverse publication order.

## Allocations per operation

I used `ThreadMXBean` on OpenJDK 25.0.5.0.3 with Serial GC, two JVM
processors and a 48–192 MiB heap. The in-process probe admitted one
browser, gave each room a separate synthetic lease and kept the direct
heartbeats fresh for each tick sample. Three in four rooms were direct
and one in eight was private. The first page held seven rooms at the
smallest size and 20 in every other run.

These are median bytes on the broker thread over 31 calls to
`RoomBroker.tick()` after 10 warm-ups and 51 calls to `RoomBroker.onText`
after 35 warm-ups. The probe advanced the clock two seconds per request.
It passed in an encoded request and measured decoding, token checks,
selection, encoding and delivery to the in-memory peer. Setup, checking
the reply, sockets, TLS and database I/O were outside the samples.

| Rooms | Tick before | Tick after | Request before | Request after | Reply bytes in both |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 8 | 1,528 | 568 | 17,664 | 17,104 | 1,620 |
| 32 | 3,600 | 568 | 40,312 | 38,104 | 4,461 |
| 256 | 21,696 | 568 | 55,872 | 38,144 | 4,482 |
| 2,048 | 156,896 | 568 | 170,480 | 38,160 | 4,502 |
| 8,192 | 598,784 | 568 | 541,104 | 37,496 | 4,503 |

With the tunnel router installed and a 32 MiB heap, expiring one
of 8,192 rooms allocated 488 bytes, down from 598,664.
Expiring the remaining 6,143 direct rooms together took 419,600 bytes,
down from 844,296. Each measurement covers one tick.

## One connected host per room

The first probe isolates directory size. I repeated the comparison with
one authenticated host per direct room, plus the browser. Hosts created
and activated their rooms through the broker, with the tunnel router in
place. One in eight rooms was private. Per-member housekeeping now
accounts for most of the remaining tick cost.

These are before and after medians over 15 batches after five warm-ups.
I sampled allocated bytes and thread CPU in separate batches of 128 calls
at 8 and 32 rooms, 32 calls at 256 and 2,048, and eight calls at 8,192.
Each version ran once in a fresh JVM. CPU times are indicative and the
replies matched byte for byte.

| Direct rooms | Tick bytes | Tick µs | Request bytes | Request µs | Reply bytes |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 8 | 2,808 → 1,808 | 5.7 → 2.7 | 17,392 → 16,832 | 29.2 → 25.9 | 1,621 |
| 32 | 8,648 → 5,456 | 18.1 → 5.9 | 38,801 → 36,776 | 38.6 → 30.5 | 4,462 |
| 256 | 61,912 → 39,504 | 56.5 → 40.3 | 55,248 → 37,488 | 50.7 → 46.1 | 4,484 |
| 2,048 | 330,616 → 246,112 | 173.5 → 99.2 | 168,976 → 36,568 | 81.5 → 43.3 | 4,505 |
| 8,192 | 1,294,776 → 983,392 | 810.8 → 499.8 | 540,280 → 36,608 | 279.8 → 143.3 | 4,507 |

At 8,192 connected hosts the tick used 24% fewer bytes. The browser
request still allocated about a fifteenth as much. At eight hosts the
same request saved just 560 bytes.

## Filtered requests

I repeated the one-browser test without allocation sampling, with
`-Xbatch` and a second JVM profile using one processor and a 24–32 MiB
heap. Each profile ran the baseline, this change twice, then the baseline
again in fresh JVMs. The ranges below span the two median broker thread
CPU times in µs per operation over 21 batches of 80 after 12 warm-up
batches. The first page and tick used 8,192 rooms. For filters I added
six official reservations (one pending), an inactive direct room and
another game's relay.

| Operation | Two processors, before → after | One processor, before → after |
| --- | ---: | ---: |
| Tick | 213–265 → 16–17 | 212–247 → 18–20 |
| First page | 163–206 → 82–87 | 177–211 → 76–82 |
| Filtered first page | 215–298 → 115–141 | 184–218 → 92–103 |
| Filter with no matches | 35–44 → 42–43 | 33–39 → 35–37 |

An empty result still needs a scan. Its timings overlapped, as did the
first-page timings with 32 rooms. I wouldn't infer a speed-up in either
case.

## Behaviour

In a separate comparison all 51 responses per JVM matched the original
bytes across both heap sizes. Cases included first, last, deep and
out-of-range pages, game filters, no matches, tied ranks, private rooms,
direct activation and a refresh after an invalid request. I also compared
30,289 pages in 864 randomised directory states with an independent full
sort and slice.

With the real tunnel router, dropping hosts, browsers and guests left
unrelated leases intact. An expired registration couldn't remove a
replacement tunnel. I checked the timeout boundary, callback order, a
slow host and the three-strike response to invalid pages.
