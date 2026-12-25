# Multiplayer security assessment for OpenGGF 0.8

Reviewed 16 December 2026 for the planned 25 December launch.
The review compares `develop` at `ce2d85e45c9daffdb5516698e3d488a94ca82d54`
with `master` at `9b250d20d65ef354e649be25bdc904d43b455b78` (0.7.20261105).
It addresses the [0.8 service gate](../../project/v0.8-roadmap.md#time-attack-and-multiplayer)
and follows up the [earlier deployment finding](2026-12-15-develop-release-readiness.md#multiplayer-deployment-will-reject-its-reference-finish).
The production host, trust database and worker fleet are still open decisions.

## Release decision

**Hold public multiplayer sign-off.** Aim for casual relay play first.
Show that the release client reaches the right service, an eligible host can
create the first room, a new player can join and both understand what is
shared. Rehearse verification on isolated data. Defer production workers
until moderators can review and reverse a bad verdict.

**The worker pilot is feasible on Linux x64.** On one isolated host, two
workers shared a master and the remaining worker verified the next race
after its peer stopped. This supports trying separate machines. Each worker
can decide a result by itself. See the [rehearsal](#local-deployment-rehearsal)
for what the test covered.

| Service offered | Recommendation | What to verify |
| --- | --- | --- |
| Solo and manual LAN | Keep available independently of the public service. | Confirm offline solo entry, retry, save and exit on the final packages. Set the master to **Off (LAN only)** for manual play. |
| Casual public rooms | Conditional go after the public checks below. Prefer RELAY and Quick Chat. | Demonstrate the first room, accurate disclosures, moderation, recovery and capacity with the selected operator. Keep verifier registration disabled for this launch mode. |
| Casual rooms with spot checks | Hold for the worker checks below. | Confirm players understand uploads and sanctions and operators can handle a disputed result. |
| Verified rooms | Hold. Extra machines alone cannot enable this in the shipped menu. | Demonstrate a supported creation path, eligible players, a matching worker, timely independent replay and a safe response to disputed results. |

## What changes at promotion

- The [protocol](../../../src/main/java/com/openggf/net/protocol/Protocol.java)
  moves from 8 to **10**. Competition adds race clocks and host-mediated swaps.
  Round settings include arena laps. Upgrade clients, room hosts and the master
  together. Retain a compatible client and server pair for rollback.
- The [release workflow](../../../.github/workflows/release.yml) builds players
  for the `master` channel. Its native discovery check resolves DNS. The
  [integration workflow](../../../.github/workflows/integration-smoke.yml)
  publishes rolling server builds and updates AMP on `develop` and `next`
  pushes only. Publishing the client leaves the production server rollout
  to the operator.
- On 16 December the GitHub tag listing contained `multi-dev-latest` and
  `multi-next-latest` and no `multi-latest`. The [AMP settings at the reviewed revision](https://github.com/OpenGGF/openggf-amp-templates/blob/eee8467126296ed03e9ddd57f6b3186935181315/openggf-multiconfig.json)
  default to `multi-dev-latest`. The [update stages](https://github.com/OpenGGF/openggf-amp-templates/blob/eee8467126296ed03e9ddd57f6b3186935181315/openggf-multiupdates.json)
  fetch a rolling server ZIP, Java runtime and startup script. An operator
  could deploy independently. Confirm the running artefacts before opening.

## Trust boundaries

Players trust the chosen master with discovery, admission and any recordings
they upload. The service should treat player and player-host claims as
untrusted. A custom master has its own operator and data policy.
A [signed handshake](../../../src/main/java/com/openggf/net/protocol/AuthenticationTranscript.java)
binds the role, requested identity and session details to the authority,
nonce and TLS certificate. It proves control of a key. The room still needs
to check membership, credentials, actions and results. Reaching a host through
a tunnel leaves that host in charge. Only reachability failures can switch
routes. A failed certificate or password check must end the join.

The operator controls discovery, relay rooms, the identity database and
sanctions. Anyone able to replace the server, configure AMP, read operator
secrets or issue worker verdicts is inside that trust boundary. Separate
production from test deployments, including deploy permissions, TLS keys,
admin and registration tokens, data volumes and backups.

## Risk register

Ratings combine likely exposure during launch week with the harm remaining
after controls. **High** marks a service-wide failure or loss of privileged
control or enforcement integrity. **Medium** marks more localised effects on
players or records. Exposure is conditional on the deployment shown. No
incident rates were measured. The approach draws on [NIST SP 800-30](https://csrc.nist.gov/pubs/sp/800/30/r1/final).

| Risk and exposure | What is already in place | Remaining risk and owner |
| --- | --- | --- |
| **High · wrong build** if the operator relies on the player release | Same-host SRV discovery, TLS and role-bound identity proofs. | A missing or wrong build can strand everyone or mix test and production traffic. Release engineering must match the installed server, clients and catalogue and retain a known-good rollback set. |
| **High · no first room** on a fresh service | New identities may join eligible casual rooms. Age and clean participation restrict hosting. | With an empty trust store, nobody can host the first listed room. The service owner needs an approved initial host and a real second-player join. |
| **High · wrongful ban** if a replay or worker is wrong | Signed results, matching capabilities, job ownership and non-punitive infrastructure outcomes. | One worker decides a leased result. A mistaken or malicious failure can ban an honest player indefinitely. The moderation lead needs independent review, correction and appeal before enforcement. |
| **High · worker access** when operators share authority | HTTPS, shared registration secret, per-worker credentials and signing keys. | Workers handle identifiable attempts. Recording access extends beyond the current lease. Admit only trusted operators. Engineering should scope reads to active leases and make each worker independently revocable before expanding the pool. |
| **High · availability** if the public host is shared | Per-address admission, bounded messages and queues, idle expiry and optional join proof of work. | Shared addresses can exclude legitimate players. The host and uplink can still saturate. Operations must verify client address preservation, headroom, upstream support and recovery. |
| **Medium · dependencies** with the portable server | [Packaging](../../../racing/server/build.py) records file hashes. The [image builder](../../../racing/deploy/build-images.py) checks them. | The 81 dependency JARs include JUnit, ArchUnit and Mockito. Release engineering should inventory the final runtime, check advisories and remove unneeded test libraries after proving the reduced distribution still works. |
| **Medium · misleading disclosure** in casual rooms | Room credentials, unlisted private rooms, pinned direct TLS and one-use broker grants. | Players can misunderstand who sees times or addresses. The client team should correct the labels and explain connection choices before public play. |
| **Medium · conduct and records** during normal play | Relay Quick Chat ceiling, local filters, sanctions, authenticated loopback administration and audit records. | Names, direct chat, new keys and persistent records still require moderation and a retention policy. Assign a report channel, responder and data owner. |

### Why an empty server stays empty

[RoomBroker](../../../racing/server/src/main/java/openggf/racing/server/master/RoomBroker.java)
checks creation for both RELAY and registered DIRECT. Under the
[defaults](../../../racing/server/src/main/java/openggf/racing/server/master/MasterConfig.java),
[TrustLadder](../../../racing/server/src/main/java/openggf/racing/server/master/TrustLadder.java)
requires **48 hours and 10 clean rounds** for ESTABLISHED, and **14 days and
50 clean rounds** for TRUSTED. One identity can earn credit once every
five minutes while the service runs.
[RelayRoomManager](../../../racing/server/src/main/java/openggf/racing/server/master/RelayRoomManager.java)
awards clean rounds. Browsing, waiting and manual LAN cannot get the first
host across that threshold. NEW players also face a join restriction once the
directory reports at least 80% occupancy.

- **Existing production data** — confirm an eligible creator still controls the
  right key on this service. Rehearse with a NEW guest and spare slots.
- **Fresh database** — use a reviewed, auditable way to admit an initial
  operator host with the minimum privilege needed. No ordinary first-host
  flow was identified. Keep this a launch blocker until demonstrated. Never
  copy the testbed database, run fixture preparation on production or weaken
  the rules for everyone.
- **Verified play** — both the creator and joiners need TRUSTED. A player
  first seen on 16 December cannot meet the default age until 30 December.
  [RaceSession](../../../racing/time-attack/src/main/java/openggf/timeattack/mp/RaceSession.java)
  requests casual rooms of up to eight players. Verified creation requires
  RELAY, a matching live worker and a separate supported creation path.
  A private invite still requires eligibility and the room password.

Plan for at least one available ESTABLISHED host and a substitute. Record
who approved any initial access, how the operator checked the host identity
and how to withdraw it. Confirm a restart preserves that eligibility.

### What players and operators see

The Time Attack browser, details and lobby say **NO SHARED TIMES** for casual
Time Attack. The host sends named standings with the `UNVERIFIED` label to
room participants. The [browser test](../../../racing/time-attack/src/test/java/openggf/timeattack/mp/TestServerBrowserView.java)
and [room test](../../../src/test/java/com/openggf/net/hub/TestRoomHostGhostLifecycle.java)
both passed, as did the [socket test](../../../racing/server/src/test/java/openggf/racing/e2e/TestMasterEndToEnd.java)
that reads four unverified rows. Align the UI, accessibility text and tests.
Suggested wording is **Times shared in this room · Unverified**. No global
leaderboard is implied.

[Host LAN](../../../racing/time-attack/src/main/java/openggf/timeattack/mp/RaceSession.java)
attempts DIRECT registration when a master is configured. A successful public
registration can list the room. DIRECT gives the joining client the host
endpoint before any tunnel fallback. A private room is unlisted and requires
its password. It does not hide a direct endpoint from an invited peer.
Explain this before hosting. Use RELAY to keep player addresses out of direct
peer connections. Manual LAN uses pinned TLS without central sanctions.

The [master](../../../racing/server/src/main/java/openggf/racing/server/master/RoomBroker.java)
sees connection addresses and pseudonymous identities. A nonblank display
name can create a [SQLite record](../../../racing/server/src/main/java/openggf/racing/server/master/SqliteIdentityStore.java)
on admission. The default 30-day inactivity clean-up applies to NEW identity
rows. The three-day, 512 MiB recording policy applies to blobs. Neither covers
all other identities, sanctions, verdicts, admin audit history, host logs or
backups. Publish who gets these records, why and for how long. Give players a
private reporting and appeal route. Keep credentials, invites, messages and
input files out of issue reports and public logs. See the
[OWASP logging guidance](https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html).

Quick Chat limits relay message bodies. Names remain visible, direct hosts
choose their own policy and local filtering is partial. Verify mute, timeout,
connection closure and re-entry with test identities. One person may control
multiple keys. Plan for repeat abuse from fresh identities.

The optional [all-mods JAR](../../../pom.xml) also includes disabled-by-default
[Putt Putt Paradise](../../../examples/putt-putt-paradise/README.md) and
[Sitar Hero](../../../examples/sitar-hero/README.md). Their peer modes use
plain TCP outside the master. Putt has a LAN invitation check. Recommend only
trusted private networks for these modes. The racing service checks do not
qualify them for public hosting.

## Verifier decision

### Who receives authority

A verified result means an independent worker reproduced the run. Server
identity comes from the selected master address and TLS, or the pins in a
manual invite. Running a worker does not certify a server or its operator.

One master hosts discovery and relay rooms. Workers pull one job at a time over
outbound HTTPS, replay recorded inputs with a local ROM and sign their result.
Workers take separate jobs. The master accepts a single valid result
from the current lease holder. A second machine provides capacity for other
jobs. It does not check the first machine’s decision.

- [MasterHttpRoutes](../../../racing/server/src/main/java/openggf/racing/server/master/MasterHttpRoutes.java)
  binds uploads to a session, expected player and recording hash. The
  [client](../../../racing/time-attack/src/main/java/openggf/timeattack/mp/RecordingUploader.java)
  restricts uploads to the admitted master origin. A registered worker receives
  identity and attempt metadata and can read retained recordings by hash. Treat
  each worker administrator as trusted with this data and with verdicts.
- [VerifierWorker](../../../racing/server/src/main/java/openggf/racing/server/verifier/VerifierWorker.java)
  checks the recording, launch policy, timing, splits, swaps and replayed
  ghost digest. PASS means the supplied inputs reproduced that result under
  this build. It cannot prove unaided human play. Infrastructure voids and
  missing uploads carry no sanction.
- [VerdictConsequences](../../../racing/server/src/main/java/openggf/racing/server/master/VerdictConsequences.java)
  applies a ban for a failure, including a failed spot check. The default
  `cheatBanDays: 0` means permanent. A ban clears clean-round credit. A
  positive duration still imposes a ban. The [admin service](../../../racing/server/src/main/java/openggf/racing/server/master/AdminEndpoint.java)
  can impose sanctions. It has no action to reverse a ban or restore clean
  rounds. Before involving real players, separate rejecting a time from
  sanctioning a player, or require independent review before sanctions.
  Demonstrate how to correct the sanction, trust history and standing.
- A matching live worker enables casual relay spot checks. By default the
  master considers the top claim, with a per-identity cooldown. Setting
  `spotCheckTopTimes` to zero restores the default of one. A casual-only
  master should omit both registration-token settings and run without workers.
  The [AMP pre-start script](https://github.com/OpenGGF/openggf-amp-templates/blob/eee8467126296ed03e9ddd57f6b3186935181315/openggf-multi-prestart.sh)
  regenerates the YAML on every start with a reference to the persistent
  registration file. Apply any change at the template or operator
  configuration source and verify it survives restart.

### Pilot on an x64 NAS and a second server

Use an isolated master, test identities, fresh data and a different
registration secret from production. Start with one operator. Before adding
another, agree on access, updates, incident response and data handling.
Keep the public master off the NAS unless it is separately qualified to
accept player traffic. For this pilot the NAS needs only the worker role.

| Check | Pass condition |
| --- | --- |
| Runtime | The [image builder](../../../racing/deploy/build-images.py) targets Linux AMD64. Use the clean release revision, Java 25 and an approved image digest. Verify each local ROM against the [reference identities](../../../AGENTS.md#rom-and-reference-setup). The [routing fingerprint](../../../src/main/java/com/openggf/mods/run/DeterminismFingerprint.java) combines the engine version with a [16-bit ROM checksum](../../../src/main/java/com/openggf/data/Rom.java). Verify the actual binary and ROM independently. |
| Network | On [Unraid](https://docs.unraid.net/unraid-os/using-unraid-to/run-docker-containers/managing-and-customizing-containers/) use bridge networking with no port mappings. Allow DNS and outbound HTTPS to the chosen master and its actual port. Verify the hostname and certificate. No admin token, master TLS key, inbound forwarding or insecure trust option on a worker. |
| Isolation | Follow the [standalone worker example](../../../racing/deploy/README.md#option-b-standalone-containers). Give each process a separate private persistent `/data` for its signing identity. Mount only the operator's own ROM files and the registration file read-only. Keep the NAS shares, backups and Docker socket out. Verify UID 10001, owner-only key permissions, a read-only root, dropped capabilities and no new privileges. |
| Capacity | The [Compose example](../../../racing/deploy/compose.yaml) caps each worker at two CPUs, 4 GiB of memory and a 2 GiB Java heap. Measure actual usage during the pilot. Set [Docker resource limits](https://docs.docker.com/engine/containers/resource_constraints/) explicitly. Check available headroom alongside NAS workloads. A worker sharing the master host also shares its outages and CPU pressure. |
| Loss of a worker | Stop one in staging. Check progress on new jobs, pending results, void outcomes, re-registration and unique identities after restart. The default fixed lease is 300 seconds. Heartbeats every 30 seconds protect liveness, with a 120-second stale threshold. They do not extend the lease. |

Verified uploads have 15 seconds. At round end the normal 10-second linger can
extend by 25 seconds for a displayed pending best. A lost in-flight job can
outlast this entire window before re-lease.

For example, if eight recordings become ready together and two equally fast
matching workers are idle, each must handle four jobs in succession. Repeat
with one worker down. Measure upload time, queue delay, replay duration and
time until the client sees the verdict. Check that results arrive before the
room closes them, or end in a non-punitive void on loss. Repeat with the
planned number of rooms and simultaneous finishes. Test each offered game,
character and mode, including laps, swaps and respawns. Matching by build and
ROM means a single tested track cannot qualify every track on that ROM.

## Sign-off record for 25 December

All checks here are **open for the final candidate**. Record the owner, date,
candidate SHA, build and image digests, chosen service mode and redacted
evidence for each applicable row. Mark a capability out of scope only when
it is actually absent from the deployment.

| When and owner | Evidence to retain |
| --- | --- |
| Before promotion · release engineering | Match the [channel catalogue](../../../racing/deploy/master-channels.properties), published SRV, certificate name, port and approved server revision. Check both native and JVM clients. Review the final dependency inventory, including the server's test-scope runtime jars, JRE, container base and AMP update inputs. Verify digests against a trusted build record independent of the download. |
| Before opening · service operator | Verify TLS termination at the master, plaintext test mode off, private admin listener, distinct secrets per environment and limited host and deploy access. Confirm certificate renewal and reload, private backups and a successful isolated restore. Retain the prior server bundle before AMP replacement. |
| Before opening · playtest lead | Using the real creation path, create, discover, join, ready, race, finish, leave and reconnect from a second client. Check private password enforcement, accurate sharing labels, effective chat and a NEW guest behind a shared address. With service unavailable, check honest errors, manual LAN and offline solo. |
| Before adding workers · verification and moderation leads | Rehearse the worker pilot above on the actual hosts. Record verdicts, timeouts, queue age, peak resource use, restart behaviour and appeal handling. Recheck after changing the build, ROM set, worker operators or trust policy. |
| During launch · on-call operator | Watch join and authentication failures, disconnects, rejected work, queue age, missing workers by fingerprint, unexpected FAIL/VOID rates, disk growth and certificate expiry. Name the person who may pause service and the upstream provider contact. Confirm how alerts reach them. |

**Stop conditions.** Hold opening on a build, TLS, access or first-room
failure. If an honest control run receives a sanction, credentials are
suspected compromised or a worker returns unexplained failures, pause the
affected service, isolate workers and retain restricted evidence. Rotate
affected credentials, clear live registrations by controlled restart and
review disputed sanctions before reopening. Stopping workers alone does
not immediately invalidate active leases. For overload, reduce exposure
and escalate to the host provider. Do not relax identity or TLS checks.

**Recovery.** Warn players and drain workers before a planned master shutdown.
Rooms, sessions, registrations and queued jobs are memory-only. Back up the
stopped master data, including its identity, and worker identities separately.
Restore only a compatible server and data pair. Recheck trust, sanctions,
discovery, room play and any active verification path. If compatibility cannot
be restored, keep the hosted service offline and leave solo available.

The operational checks follow the [deployment guide](../../../racing/deploy/README.md#operation-and-updates)
and OWASP guidance on [WebSockets](https://cheatsheetseries.owasp.org/cheatsheets/WebSocket_Security_Cheat_Sheet.html),
[service availability](https://cheatsheetseries.owasp.org/cheatsheets/Denial_of_Service_Cheat_Sheet.html)
and [software provenance](https://cheatsheetseries.owasp.org/cheatsheets/Software_Supply_Chain_Security_Cheat_Sheet.html).

## Evidence and limits

On Linux x86-64 with Java 25, the test queue found all expected ROM and disc
inputs. The Java selection passed **1,544 tests in 185 classes** at
`fdb640574c` and **1,546 tests in the same classes** at `ce2d85e45c`.
There were no failures, errors or skips. Only [the deployment test](../../../racing/server/src/test/java/openggf/racing/server/tools/TestRacingDeploymentSmokeTool.java)
and [the replay test](../../../racing/server/src/test/java/openggf/racing/server/verifier/TestAttemptReplayHarness.java)
changed their case lists. The Python selections passed **8 deployment** and
**10 packaging** tests. `TASK_DIR` is a fresh scratch directory.

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dopenggf.test.tmpdir=$TASK_DIR" \
  "-Dtest=com/openggf/net/**/Test*,openggf/racing/**/Test*,openggf/timeattack/**/Test*,TestBundledNetworkDefaults,TestManagedSceneNetwork,TestSceneNetworkLifetime,TestSceneChatPreferences,TestMultiplayerChatConfiguration" test -B
python3 -B -m unittest discover -s racing/deploy -p 'test_*.py'
python3 -B -m unittest discover -s racing/server -p 'test_*.py'
```

The focused run covered [TLS bindings](../../../src/test/java/com/openggf/net/client/TestTlsAuthenticationRelay.java),
[broker eligibility](../../../racing/server/src/test/java/openggf/racing/server/master/TestRoomBroker.java),
[private admission](../../../racing/server/src/test/java/openggf/racing/server/master/TestPrivateRoomTransports.java),
[HTTP limits](../../../racing/server/src/test/java/openggf/racing/server/master/TestMasterHttpAdmission.java),
[spot checks](../../../racing/server/src/test/java/openggf/racing/server/master/TestSpotCheck.java),
[signed results](../../../racing/server/src/test/java/openggf/racing/server/master/TestMasterHttpRoutes.java)
and [lease expiry](../../../racing/server/src/test/java/openggf/racing/server/master/TestVerificationJobQueue.java).
Some fixtures use test transport, controlled clocks or prepared trust. A healthy
listener, a WebSocket upgrade and a listed room each cover only part of the flow.

### Local deployment rehearsal

Used `python3 racing/server/build.py --skip-engine --distribution` after the
queued compile and test classpath build, then
`python3 racing/deploy/build-images.py --skip-build --tag local-review --context-only`.
The Linux AMD64 context checked 84 runtime files against the distribution
manifest and preserved the compiled engine identity. This checks internal
consistency. The release still needs independent provenance checks.

Ran [deployment-smoke prepare and run](../../../racing/deploy/README.md#deployment-witness)
with separate Java processes for the client, master and verifier. A private
network namespace exposed only loopback. The client and worker validated
the temporary local certificate, and the master passed authenticated health.
Preparation gives the test client TRUSTED status. It cannot test how a first
host or ordinary player would qualify.

- **At `fdb640574c`** the S1 GHZ1 controller recording finished naturally
  in 3,230 frames (3,220 timed) and uploaded. The client disconnected while
  waiting for the result. The stopped SQLite fixture held one signed
  `FAIL_TIME_MISMATCH` and one permanent `BAN`.
- The [deployment client](../../../racing/server/src/main/java/openggf/racing/server/tools/RacingDeploymentSmokeTool.java)
  used the short finish constructor at that revision, supplying empty lap
  and split lists. The [game client](../../../racing/time-attack/src/main/java/openggf/timeattack/mp/MultiplayerRaceCoordinator.java)
  includes runtime lap and split data. The worker checks both. This finding
  concerns the operator test. It does not establish that the game sends
  the same incomplete claim.
- **Controlled comparison.** On the same base, only the deployment
  client changed to send the recorded timing. The reference run had one split and
  no laps. Both runs reached `verified` with identical frame counts, two
  signed passes and no sanctions. Each used a different worker identity,
  sequentially across a master restart with the same temporary database.
  Every entry in the two application JARs outside the deployment tool
  matched by digest, including the master and verifier.
- **Updated `develop`.** [PR #788](https://github.com/OpenGGF/OpenGGF/pull/788)
  independently corrected the test and updated the replay harness. This review
  discarded the local variant and used the merged tool for the final check.
  On a clean build of `ce2d85e45c` both runs again reached `verified`,
  each with 3,230 simulated and 3,220 timed frames. After the second
  run the restarted master held both signed passes and no sanctions.
- **Two workers on one master.** Two worker JVMs with distinct keys
  ran on the same clean build against a fresh master. After the first
  verified race, the worker that replayed it shut down gracefully. Its peer
  replayed the next race in a new room without restarting the master.
  Both attempts reached `verified`. The database contained two signed
  passes and no sanctions. This checks continuity between jobs. It leaves
  simultaneous finishes and loss during an active lease untested.

The rehearsal used local distributions. Docker, Unraid, other operators'
hardware, the public network and native player builds remain untested.

No production traffic, player data, operator secrets or live host access were
used. No production capacity, dependency advisory clearance, platform-wide
replay correctness or full release qualification is claimed.
