# Verification for official rooms

Plan dated 18 December 2026, based on `develop` at `7ed39db1b8`. It covers how to
turn on verification workers for the official rooms that the master runs itself.
Those rooms are being built on `feature/ai-official-rooms`.
It follows the [0.8 multiplayer security assessment](../audits/2026-12-16-multiplayer-security-08.md)
(called "the audit" below). Nothing here changes production: the master at
`multi.openggf.com:27900` keeps verifier registration off.

## Summary

**Verification cannot be live by 25 December.** Launch with official rooms
that are casual and UNVERIFIED and use Quick Chat. After the pilot, turn on
**spot checks in official rooms only**, and send a failed check to a moderator
before anyone is banned. **Verified official rooms** follow once players reach
TRUSTED, no earlier than 8 January. This branch fixes the audit's High "worker
access" risk on the verifier side. Two High risks remain: a wrongful ban, and
spot checks that reach every room. Both need owner decisions and changes in
other files.

**Status, 18 December 2026.** The owner took decisions 3 and 4 below, and
`feature/ai-multiplayer-moderation-queue` implements them (§4, *Owner decisions*).
A failed check now opens a moderation item instead of banning; a second within
30 days soft-bans until a moderator decides; moderators clear, confirm or lift
bans with `racing-server moderation`. Spot checks reach official rooms only, and
an official-room finish earns a clean round only when two admitted players
finished. Verifier registration stays off in production, and `prestart.sh` is
unchanged.

## 1. What "validation against official rooms" should mean

What runs today:

- A **verified** room asks for verification of every credited finish
  ([RoomHost.java:1421–1428](../../../src/main/java/com/openggf/net/hub/RoomHost.java#L1421)).
  The player has 15 seconds to upload. The room then holds the pending result
  for that time plus 10 seconds of grace
  ([MasterConfig.java:84–88](../../../racing/server/src/main/java/openggf/racing/server/master/MasterConfig.java#L84),
  [RelayRoomManager.java:441–445](../../../racing/server/src/main/java/openggf/racing/server/master/RelayRoomManager.java#L441)).
- A **casual** relay room gets spot checks once a matching worker is live. At the
  end of each round the master checks the top claim (`spotCheckTopTimes`,
  default 1), at most once per identity per hour, and allows a 180-second upload
  ([RelayRoomManager.java:565–619](../../../racing/server/src/main/java/openggf/racing/server/master/RelayRoomManager.java#L565),
  [RelayRoomManager.java:740](../../../racing/server/src/main/java/openggf/racing/server/master/RelayRoomManager.java#L740)).
  It skips only verified rooms, so **every casual relay room is spot-checked**,
  player-made rooms included. The room never sees the result
  ([RelayRoomManager.java:621–625](../../../racing/server/src/main/java/openggf/racing/server/master/RelayRoomManager.java#L621)).
- **Any** failed check, spot checks included, bans the player permanently by
  default and wipes their clean rounds
  ([VerdictConsequences.java:30–38](../../../racing/server/src/main/java/openggf/racing/server/master/VerdictConsequences.java#L30),
  [TrustLadder.java:117–131](../../../racing/server/src/main/java/openggf/racing/server/master/TrustLadder.java#L117)).
  A pass earns nothing. Clean rounds come from finished relay rounds alone
  ([RelayRoomManager.java:413–416](../../../racing/server/src/main/java/openggf/racing/server/master/RelayRoomManager.java#L413)).
- The client uploads whatever recording the master asks for
  ([MultiplayerRaceCoordinator.java:971–1006](../../../racing/time-attack/src/main/java/openggf/timeattack/mp/MultiplayerRaceCoordinator.java#L971)).
  The Time Attack client only creates casual rooms
  ([RaceSession.java:1260–1265](../../../racing/time-attack/src/main/java/openggf/timeattack/mp/RaceSession.java#L1260)).

| | A. Verified official rooms | B. Spot checks of casual finishes in official rooms | C. Verify only results bound for a leaderboard |
| --- | --- | --- | --- |
| Cheating | Every credited finish is replayed. This is the strongest check. | Catches the top claim of a round, at most once an hour per player. It deters cheats rather than proving every time. | Protects only the board. Times shared in rooms stay unchecked. |
| Trust ladder | No change: a pass earns nothing. Only TRUSTED players can join, so it does nothing for newcomers. | Anyone can join and earn clean rounds as now. A failure resets clean rounds. | No effect. |
| Sanctions | Failure means a permanent ban today. | Same, and casual players are less ready for it. | A board can turn down the entry without banning the player. |
| What players see | VERIFIED, pending and UNVERIFIED rows. TRUSTED players only. | Nothing changes on screen. Players must be told their recording can be requested. | Verified board entries. No leaderboard exists in 0.8; the audit says none is implied. |
| Worker load | One replay per credited finish, for up to 8 players a round. | At most `spotCheckTopTimes` replays a room per round. | Unknown until a board exists. |
| Earliest date | About 8 January, by the trust rules (§2). | After the pilot and the fixes in §4. | After a leaderboard feature exists. |

**Recommendation: B first, then A; keep C's rule for a future leaderboard.**
B adds a deterrent to the rooms players will actually use. It needs no trust
relaxation and a few replays per hour. It is safe only after spot checks are
limited to official rooms and a failure goes to review instead of a ban (§4).
A follows when real players are TRUSTED and the pilot has measured how many
replays a worker can handle. If a leaderboard is ever added, it should turn
down an unverified entry rather than ban the player.

## 2. What the TRUSTED requirement means for launch

Creating or joining a verified room needs TRUSTED. That takes 14 days since the
master first saw the player and 50 clean rounds
([RoomBroker.java:657–672](../../../racing/server/src/main/java/openggf/racing/server/master/RoomBroker.java#L657),
[RoomBroker.java:1065–1067](../../../racing/server/src/main/java/openggf/racing/server/master/RoomBroker.java#L1065),
[MasterConfig.java:70–71](../../../racing/server/src/main/java/openggf/racing/server/master/MasterConfig.java#L70)).
A clean round counts at most once every five minutes
([TrustLadder.java:20](../../../racing/server/src/main/java/openggf/racing/server/master/TrustLadder.java#L20)),
so 50 rounds take at least 4 hours 10 minutes of relay play. Production opens
to players on 25 December, so no player can be first seen earlier. The official
host identity was admitted before launch, but it only hosts and never joins.
Host admission never grants TRUSTED
([TrustLadder.java:7–14](../../../racing/server/src/main/java/openggf/racing/server/master/TrustLadder.java#L7)).

**What this means:** official rooms have no player creator, but every *joiner*
still needs TRUSTED. A verified official room opened on 25 December stays empty
until at least **8 January**, and in practice until mid-January, when enough
players have 50 rounds. Players can earn those rounds in casual official rooms.

The owner decides whether to relax this. Nothing here implements a relaxation.

- **R0, recommended: no relaxation.** Run verified official rooms once players
  qualify, and use spot checks (option B) until then.
- **R1: ESTABLISHED may join, in official rooms only** (48 hours and 10 rounds).
  - *For:* with no player creator, nobody untrusted controls the room. The
    master caps worker load through the number of official rooms it opens.
    Player-made verified rooms keep TRUSTED.
  - *Against:* the audit says to require TRUSTED for verified play. A throwaway
    identity would reach verified standings after 2 days instead of 14, and a
    ban costs it little.
  - *Needs:* a check in `RoomBroker.joinProblem` keyed on an official-room flag
    that only the master can set. The official-rooms lane owns that file.
- **R2: open verified official rooms to everyone and label non-TRUSTED rows.**
  This needs new UI and is too late for 0.8.

## 3. Where workers run

A worker embeds the engine and replays attempts against local ROMs. It
advertises `engine version:16-bit ROM checksum`
([AttemptReplayHarness.java:325–335](../../../racing/server/src/main/java/openggf/racing/server/verifier/AttemptReplayHarness.java#L325),
[DeterminismFingerprint.java](../../../src/main/java/com/openggf/mods/run/DeterminismFingerprint.java)).
A release build's version string carries no commit
([BuildIdentity.java:4–10](../../../src/main/java/com/openggf/version/BuildIdentity.java#L4)).
So two builds with the same version, or two dumps with the same header
checksum, look identical to the master.

| | Düsseldorf host (separate AMP instance or container) | Remote worker over HTTPS |
| --- | --- | --- |
| Capacity | 8 vCPU and 23 GiB shared with the production master (2 vCPU, 2 GB), staging, the testbed masters and the game-server tenants ([deploy README, host notes](../../../racing/deploy/README.md#host-notes)). Each worker is capped at 2 CPUs, 4 GiB and a 2 GiB heap ([compose.verification.yaml:30–32](../../../racing/deploy/compose.verification.yaml#L30)). It goes down with the master, and the audit warns that it shares the master's outages and CPU pressure. | Has its own CPU and fails independently of the master. Depends on the operator's uplink and uptime. Replay time does not depend on latency. |
| ROMs | The dumps would sit on James's shared machine. Copying the owner's dumps to another person's server is a licensing question for the owner and James. It is cleaner if James uses dumps from his own cartridges. | The operator's own dumps stay on the operator's machine. Nothing ROM-derived moves. |
| Network | Outbound only. No ports. | Outbound HTTPS to `multi.openggf.com:27900` only. No inbound ports, admin token or TLS key ([deploy README, remote workers](../../../racing/deploy/README.md#optional-verification-workers)). |
| Data | Recordings stay on the host. | Leased recordings reach the operator's machine. That operator must be trusted with identifiable attempts, as the audit says. |

**Recommendation:** make the first worker remote, run by the owner with their
own dumps. Each dump must match the CRC32 and SHA-1 in the
[ROM table](../../../AGENTS.md#rom-and-reference-setup).
Add a Düsseldorf worker only if James agrees, preferably with his own dumps.
It would run as a separate instance with no ports and the 2 CPU / 4 GiB cap,
measured against the tenants. It is a second worker for capacity, not a
check on the first.

**Build rule.** Build every worker from the same clean release commit as the
client release. Check the engine commit and digests in `RELEASE.json`, and the
ROM's SHA-1, before enrolling it. A matching fingerprint alone does not prove
this. After each client release, restart workers on the new build. Workers left
on the old build advertise old fingerprints and get no jobs.

**Credentials (implemented here).**

- *Issuing:* the worker creates its own key. `racing-server verifier --data DIR
  --print-identity` prints its fingerprint
  ([VerifierMain.java](../../../racing/server/src/main/java/openggf/racing/server/verifier/VerifierMain.java)).
  The operator checks that fingerprint with the worker's operator by another
  channel, as for host admission. They then run `racing-server
  verifier-enrollment enroll`. The enrollment records who enrolled it, who runs
  the worker and why, in the identity database and `admin-audit.jsonl`
  ([AdminEndpoint.java](../../../racing/server/src/main/java/openggf/racing/server/master/AdminEndpoint.java),
  [VerifierEnrollmentMain.java](../../../racing/server/src/main/java/openggf/racing/server/master/VerifierEnrollmentMain.java)).
- *Registering:* the shared registration token now only turns registration on.
  A key without an enrollment gets 403
  ([VerifierRegistry.java:67–79](../../../racing/server/src/main/java/openggf/racing/server/master/VerifierRegistry.java#L67),
  [MasterServer.java:129–133](../../../racing/server/src/main/java/openggf/racing/server/master/MasterServer.java#L129)).
  The worker also signs its key, build fingerprints and the time. The master
  accepts the signature within 5 minutes of its own clock
  ([VerifierRegistrationProof.java](../../../racing/server/src/main/java/openggf/racing/server/master/VerifierRegistrationProof.java),
  [MasterHttpRoutes.java:461–497](../../../racing/server/src/main/java/openggf/racing/server/master/MasterHttpRoutes.java#L461)).
  So knowing an enrolled worker's public key is not enough to impersonate it.
- *Revoking:* `verifier-enrollment revoke` stamps the enrollment and drops the
  registration, so the token stops working at once. It also returns the worker's
  leased jobs to the queue for another worker
  ([MasterServer.java:300](../../../racing/server/src/main/java/openggf/racing/server/master/MasterServer.java#L300),
  [VerificationJobQueue.java:187](../../../racing/server/src/main/java/openggf/racing/server/master/VerificationJobQueue.java#L187)).
  Every request checks the enrollment again, and registering again is refused.
  Other workers keep running. Before this change, a stopped worker kept its
  leases until they expired, which the audit noted.
- *Reads:* `GET /recordings/{hash}` now answers 403 unless the worker holds a
  live lease on a job for that recording
  ([MasterHttpRoutes.java:396–402](../../../racing/server/src/main/java/openggf/racing/server/master/MasterHttpRoutes.java#L396),
  [VerificationJobQueue.java:171](../../../racing/server/src/main/java/openggf/racing/server/master/VerificationJobQueue.java#L171)).

## 4. Audit risks to fix before enabling verification

| Risk | State after this branch | Fix and cost | Owner of the files |
| --- | --- | --- | --- |
| **High · worker access** | **Fixed on the verifier side:** one enrollment per worker, proof of the key at registration, reads limited to the lease, revocation of one worker at a time. | Still open: a worker keeps any recording it already downloaded. A leased job still shows the player's fingerprint and room. Moving the shared registration token is a restart. There is no admin query for sanctions by `verifier:<fingerprint>`; add one with the review queue below (about half a day). | Done here |
| **High · wrongful ban** | **Fixed (a) and (b)** on `feature/ai-multiplayer-moderation-queue`. A failure rejects the time and opens a moderation item (`ModerationQueue`); it never bans or wipes clean rounds. Two undecided items within 30 days soft-ban: no create, join or ready, browsing allowed, clean rounds held. `racing-server moderation decide --outcome clear\|confirm` and `lift-ban` reverse or confirm, with audit; `list --worker` answers the sanctions-by-worker query. (c) is still open. Before this change: one worker's failure was a permanent ban and wiped clean rounds, and the admin service could not reverse a ban. | (a) A failure records the verdict, turns down the time and opens a moderation item. A moderator confirms or clears it; there is no automatic ban. About 1–2 days with tests (`VerdictConsequences`, `IdentityStore`, `AdminEndpoint`). (b) An admin action to lift a ban and restore clean rounds: about 1 day (`TrustLadder`, `AdminEndpoint`). (c) Later, have a second worker confirm a failure: about 2 days, and it needs two matching workers. **Both (a) and (b) are needed before any production worker.** | Not the official-rooms lane's files. Needs an owner decision on the policy first. |
| **High · spot checks reach every room** | **Fixed** on `feature/ai-multiplayer-moderation-queue`: `selectSpotChecks` and the job sink return early unless the room is master-owned and official. Before: one registered worker meant spot checks and bans in every casual relay room. | Make `selectSpotChecks` return early unless the room is master-owned and official. About half a day with tests, after the official-rooms PR merges. | `RelayRoomManager` belongs to the official-rooms lane |
| **High · wrong build** | Process only (§3). | Enroll a worker only after checking the build and ROM. Re-check after every release. Putting the commit in the fingerprint would change clients and the protocol, so it waits until after 0.8. | Operator |
| **High · availability** | Unmeasured for workers. | The pilot measures replay time, queue age and peak resources, with one worker down, against the tenants. | Operator |
| **Medium · misleading disclosure** | Open. | Official room details should say that a top time may ask for the player's input recording, and what happens if a check fails. Small UI and i18n change. | Time Attack client (official-rooms lane) |
| **Production switch** | `prestart.sh` deletes the token on every start ([prestart.sh:26–27](../../../racing/deploy/amp-production/prestart.sh#L26)). | A reviewed change writes `verifierRegistrationTokenFile` when an operator-held file is present. Production change; needs owner approval. | Operator, with owner approval |

Verified official rooms (option A) also need three things from the
official-rooms lane:

- Create a verified official room only while `verifierAvailable` holds for its
  fingerprint ([RoomBroker.java:668–672](../../../racing/server/src/main/java/openggf/racing/server/master/RoomBroker.java#L668)).
- Fall back to casual when no worker is left.
- Make sure no player can set the official or verified flags.

## 5. Timeline

| When | What |
| --- | --- |
| By 25 Dec (launch) | This branch is merged, so the release master already has enrollment, lease-limited reads and revocation. **Production runs no workers.** Official rooms launch casual and UNVERIFIED, with Quick Chat and relay. |
| 28 Dec – 3 Jan | Owner decisions (below). Disclosure text. (Review-before-sanction, the lift-ban action and official-only spot checks were brought forward: implemented 18 December.) |
| First week of January | Pilot on the isolated staging instance with fresh data and its own token. One enrolled remote worker, then a second. Run the deployment smoke test and simultaneous finishes. Stop a worker in the middle of a lease. Measure replay time, queue age and resources. Rehearse a disputed verdict from review to correction. |
| After the pilot passes | Turn on spot checks in production official rooms through the reviewed `prestart.sh` change, with enrolled workers. |
| 8 Jan at the earliest, realistically mid-January | Verified official rooms (option A) once players are TRUSTED and the pilot shows the workers keep up. |

## Owner decisions

1. **What validation means:** choose B now and A later (recommended), A only, or
   C only.
2. **TRUSTED for verified official rooms:** R0, no relaxation (recommended); R1,
   ESTABLISHED in official rooms only; or R2.
3. **What a failed check does:** send it to a moderator and ban only on
   confirmation, with a lift-ban action (recommended); or keep the automatic
   permanent ban, which the audit advises against.
   **Decided 18 December:** moderator review. A second undecided failure
   within 30 days (configurable) soft-bans until every item is decided.
   `clear` restores held clean rounds; `confirm` bans through the sanction
   path; `lift-ban` lifts any ban, older ones included. Rows are stamped,
   never deleted.
4. **Spot checks in player-made casual rooms:** keep them off and check official
   rooms only (recommended); or check all relay rooms.
   **Decided 18 December:** official rooms only. Verified rooms are unchanged.
   Also decided: an official-room finish earns a clean round only when at
   least two admitted players finished that round; player rooms keep the old
   rule, and pacing stays one credit per five minutes. TRUSTED and the other
   thresholds are unchanged.
5. **Where the first worker runs:** remotely, by the owner with their own dumps
   (recommended). Or on the Düsseldorf host, which needs James's agreement on
   ROM placement and capacity.
6. **Production switch:** approve the `prestart.sh` change that writes the token
   setting from an operator-held file, after the pilot.

## Evidence and limits

Focused Java tests ran through the queued Maven wrapper on this branch. The
command and results are in the PR. They cover the following:

- the enrollment store across restarts;
- the registry refusing keys without an enrollment and revoking one worker;
- recording reads limited to a lease, including at the moment a lease expires;
- registration proofs that are missing, forged, stale or cover fewer builds;
- refusal messages from the worker transport;
- the operator CLI, its audit log and released leases on a real master;
- the verified-room end-to-end test, which now enrolls its worker and checks the
  lease rule.

Disabling the lease check and the enrollment gate together made six of these
tests fail.

Nothing was deployed and no production or remote host was touched. Replay
speed, worker capacity, Docker and remote-network behaviour are unmeasured. The
pilot must measure them.
