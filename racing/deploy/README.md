# Docker deployment

Build two images from this repository: **master** runs the browser, admission,
embedded relay rooms, recording store and verification queue; **verifier** runs
one replay at a time against operator-supplied ROMs. The same images run with
individual `docker run` commands or the optional [Compose example](compose.yaml).
Initial deployment is one Linux x86-64 server. The 0.8 launch runs the master
alone (see [launch mode](#launch-mode)); verifiers are an
[optional pilot](#optional-verification-workers) on isolated data.

Keep this code under `racing/`: the server uses shared engine networking and the
verifier must match the clients' engine build. A new source repository would add
version coordination without making the services independent. Image storage can
use a separate OCI registry later; these instructions build local images and do
not assume published OpenGGF images exist.

```mermaid
flowchart LR
    P[Players] -->|TLS WebSocket :27900| M[Master + embedded relay]
    P -->|HTTPS recording upload :27900| M
    V1[Verifier 1] -->|HTTPS register, poll, fetch, heartbeat, verdict| M
    V2[Verifier 2, optional] -->|HTTPS outbound only| M
    M --- MD[(Master data)]
    V1 --- D1[(Worker 1 identity)]
    V2 --- D2[(Worker 2 identity)]
    R[Read-only ROM mounts] --> V1
    R --> V2
```

The master does not push connections to verifiers. Each worker registers its
public identity and supported engine/ROM fingerprints, then polls for work.
Verification does not carry live race traffic. Relay rooms currently live inside
the master process; a separate relay image would need a new relay-service contract.
Player-hosted direct rooms remain on the player's host.

The master limits communication in its relay rooms with `chatModeLimit`, default
`QUICK_CHAT`. `FULL_CHAT` permits typed and quick messages; `QUICK_CHAT` permits
only canned messages; `"OFF"` disables both. Quote `"OFF"` in YAML so it remains a
string. A room owner's requested mode is intersected with the maximum at creation
and on later changes. Owners may restrict further, and cannot enable typed chat
above a Quick Chat maximum. This policy applies to master-hosted relay rooms;
the browser reports the actual mode of player-hosted direct rooms. Profanity
censorship and personal chat hiding remain client preferences. Deploy protocol
version 10 clients, hosts and master together.

## Before opening a public service

Use the [0.8 multiplayer security assessment](../../docs/architecture/audits/2026-12-16-multiplayer-security-08.md)
to choose a launch mode and record the checks for the actual deployment.

- Confirm the first host can create a room on this master. A fresh database
  and a successful health check leave every ordinary player NEW. Only relay
  rounds award the clean rounds needed to host. Use the audited
  [host admission](#admit-the-first-host); the deployment witness uses a
  prepared test identity and cannot qualify this step.
- Keep verifier registration disabled for the launch. With a matching worker
  online the master can request an input recording of an official-room result.
  A failed check never bans on its own: it goes to [moderation](#moderation),
  and a second failed check within 30 days puts the player on hold.
  Check the master's *effective* YAML: AMP regenerates it at startup.
- Confirm the production server build independently of the player release.
  The automatic AMP deployments below cover develop and next. Verify the
  selected channel, package digest and actual create/join flow before opening.

## Launch mode

The 0.8 public service offers casual relay rooms with Quick Chat and no
verification workers. The shipped inputs express exactly that:

| Input | Launch setting |
| --- | --- |
| [`master.example.yaml`](master.example.yaml) | TLS on (`plaintextForTest: false`), `chatModeLimit: QUICK_CHAT`, no `verifierRegistrationToken` or `verifierRegistrationTokenFile`, default trust thresholds. |
| `MasterConfig` defaults | The same: plaintext off, Quick Chat, registration disabled, 48 hours and 10 clean rounds to host. |
| [`compose.yaml`](compose.yaml) and [`.env.example`](.env.example) | The master service alone, with the admin token and TLS key as its only secrets. No ROM path. |
| [`compose.verification.yaml`](compose.verification.yaml) | Not used at launch. It adds workers for an isolated pilot. |
| [`master-channels.properties`](master-channels.properties) | Discovery only: `master=multi.openggf.com:27900` is the release clients' service. It carries no mode settings. |

With both registration-token settings absent, `POST /verifier/register` answers
404, so no worker can join, and no result is ever spot-checked. Relay
rooms cap chat at Quick Chat whatever the owner requests. Do not lower the
trust thresholds to open the service; admit the first host instead.

## Build the images

Use a Linux x86-64 build host with a Java 25 JDK, Python 3.11+, Maven, Docker with
Buildx, and optionally Docker Compose. The native dependency set comes from the
build host; the initial image builder rejects other platforms. Build from the exact
source revision used for your clients:

```bash
export JAVA_HOME=/path/to/jdk-25
python3 racing/deploy/build-images.py --tag local
```

Use a revision-specific tag for a deployment. `--image-prefix` changes the default
`openggf-racing`; `--docker /path/to/docker` selects a CLI wrapper or installation.
`--java-image eclipse-temurin:25-jre-noble@sha256:...` pins an operator-selected
Java 25 base digest when reproducible base-image selection is required.
The images are named `openggf-racing-master:local` and
`openggf-racing-verifier:local`. The build first creates a relocatable distribution
in `target/racing-server/dist/`. Its original `version.properties` travels with the
classes: Docker tags do not change the engine fingerprint. Dirty builds retain
their dirty identity. Build compatible clients and verifiers from the same clean
revision for real deployments.

The generated image context contains only that distribution and the Dockerfile.
ROMs, operator files and development references are not image inputs. Supply ROMs
at runtime; never add them to an image or registry. The distribution can also run
on a compatible host with Java 25 using `bin/racing-server` after relocation.

## Prepare one host

Use a DNS hostname such as `racing.example.org` and a valid TLS certificate whose
SAN includes that hostname. Point public DNS at the server and allow TCP 27900.
Players use `wss://racing.example.org:27900/master`; workers use
`https://racing.example.org:27900`. Both endpoints share the master's TLS listener.
There are no verifier ports to open, and the admin listener stays on container
loopback at 27901. Do not publish the admin port.

Stage operator inputs outside the checkout. Replace these example paths with your
own existing certificate and key; token generation below writes directly to files:

```bash
export OPERATOR_DIR="$HOME/racing-operator"
install -d -m 700 "$OPERATOR_DIR"
install -m 644 racing/deploy/master.example.yaml "$OPERATOR_DIR/master.yaml"
install -m 644 /path/to/fullchain.pem "$OPERATOR_DIR/fullchain.pem"
install -m 644 /path/to/privkey.pem "$OPERATOR_DIR/privkey.pem"
openssl rand -hex 32 > "$OPERATOR_DIR/admin-token"
chmod 644 "$OPERATOR_DIR/admin-token"
cp racing/deploy/.env.example "$OPERATOR_DIR/deployment.env"
```

Edit `deployment.env`: set the absolute operator path, image tag and certificate
hostname. Edit `master.yaml` for limits as needed. File contents
are readable by container UID 10001; the enclosing host directory is mode 0700,
and only individual files are mounted into the containers. Preserve that directory
protection. An ACL granting the mapped container user read access is an alternative.
Compose file-backed secrets use bind mounts; they do not encrypt host files or
remap their ownership. Do not put token values in environment variables or command
arguments. See [Docker's secrets guide](https://docs.docker.com/compose/how-tos/use-secrets/).

The example caps the master at four CPUs/4 GiB with a 1 GiB Java heap. Allow
additional host memory and
storage headroom. These are initial limits, not a measured capacity guarantee.
On rootless Docker, check cgroup delegation actually enforces the limits.
Check the source IP seen by the server too: a rootless port forwarder or reverse
proxy may collapse clients onto one address, affecting per-IP admission. The
master does not trust forwarded-IP headers. Prefer direct TLS publication with
preserved client addresses for a public service.

## Option A: Compose

From the repository root:

```bash
docker compose --env-file "$OPERATOR_DIR/deployment.env" -f racing/deploy/compose.yaml config --quiet
docker compose --env-file "$OPERATOR_DIR/deployment.env" -f racing/deploy/compose.yaml up -d --wait
docker compose --env-file "$OPERATOR_DIR/deployment.env" -f racing/deploy/compose.yaml ps
```

Compose starts the master alone with its named data volume.
Leave `publicBaseUrl` blank for upload paths relative to the player's master URL,
or set an externally reachable HTTPS URL. A private Docker hostname is not a
public upload address. For private test CAs, mount a Java truststore and add the
standard `-Djavax.net.ssl.trustStore=...` JVM option to test clients;
do not disable TLS validation. An unhealthy flag alone does not cause Docker to
restart a running container. See [Compose service semantics](https://docs.docker.com/reference/compose-file/services/).

## Option B: standalone containers

These commands use the same images, file locations and network alias. Set the
non-secret values explicitly; they need not come from a Compose environment file:

```bash
export MASTER_HOSTNAME=racing.example.org
export IMAGE_TAG=local
docker network create openggf-racing
docker volume create openggf-master-data

docker run -d --name openggf-master --restart unless-stopped \
  --network openggf-racing --network-alias "$MASTER_HOSTNAME" \
  -p 27900:27900 --read-only --cap-drop ALL --security-opt no-new-privileges \
  --pids-limit 256 --cpus 4 --memory 4g --stop-timeout 30 \
  --tmpfs /tmp:rw,exec,size=128m,mode=1777 \
  --log-driver json-file --log-opt max-size=10m --log-opt max-file=3 \
  -e JAVA_TOOL_OPTIONS='-Xms256m -Xmx1g' \
  --mount type=volume,src=openggf-master-data,dst=/data \
  --mount "type=bind,src=$OPERATOR_DIR/master.yaml,dst=/config/master.yaml,readonly" \
  --mount "type=bind,src=$OPERATOR_DIR/fullchain.pem,dst=/config/fullchain.pem,readonly" \
  --mount "type=bind,src=$OPERATOR_DIR/privkey.pem,dst=/run/secrets/tls_key,readonly" \
  --mount "type=bind,src=$OPERATOR_DIR/admin-token,dst=/run/secrets/admin_token,readonly" \
  "openggf-racing-master:$IMAGE_TAG"
```

Inspect master readiness with
`docker inspect --format '{{.State.Health.Status}}' openggf-master` and its logs.
Master health checks authenticated loopback readiness; it does not certify room
creation, a joining player or a registered verifier. The image healthcheck
assumes `/config/master.yaml`; override the healthcheck if you change that path.
Runtime Java options use `JAVA_TOOL_OPTIONS`.

## Admit the first host

A fresh database leaves every identity NEW, and NEW identities cannot create
rooms. Hosting normally needs 48 hours and 10 clean relay rounds, and only relay
rounds award them, so an empty service cannot open its first room by itself.
The operator admits one reviewed identity instead. The admission raises that
identity to ESTABLISHED, the lowest tier that creates casual rooms. It never
reaches TRUSTED, so it cannot create or join verified rooms. It changes nothing
for anyone else. Any sanction still applies, and a ban withdraws the admission.

1. The host opens the Time Attack room browser (or starts one Time Attack run)
   so the game creates its identity. They send the operator the SHA-256 fingerprint of `identity/player-identity.pub` in the
   folder OpenGGF runs from: `sha256sum identity/player-identity.pub`, or on
   Windows `(Get-FileHash identity\player-identity.pub).Hash.ToLower()`. Never
   ask for or accept `player-identity.key`.
2. Confirm the fingerprint over a second channel you already trust, for example
   by reading it back on a call with the person you know. Record how.
3. Run the command on the master's host. It reads the admin port and token file
   from the master YAML and only reaches the loopback admin listener:

   ```bash
   docker exec -e JAVA_TOOL_OPTIONS=-Xmx64m openggf-master \
     /opt/openggf/bin/racing-server host-admission --config /config/master.yaml \
     grant --fingerprint <64 lowercase hex> --approved-by "<approver's name>" \
     --identity-check "<how the fingerprint was confirmed>" --reason "<why>"
   ```

   With Compose, replace `docker exec ... openggf-master` with
   `docker compose --env-file "$OPERATOR_DIR/deployment.env" -f racing/deploy/compose.yaml exec -e JAVA_TOOL_OPTIONS=-Xmx64m master`.
   On a portable distribution, run `bin/racing-server host-admission --config <master.yaml> ...`
   as the master's user on the same machine.
4. The admitted player creates a relay room from the Time Attack room browser.
   A second player with a new identity joins, readies, races, leaves and
   reconnects. Record both results.
5. `host-admission --config ... list` prints every admission, active or
   withdrawn, with its approver, check, reason and times. Admissions live in the
   master's identity database, so they survive restarts and belong in its backups.
6. Withdraw an admission once ordinary players can host, or at once if the key
   may be compromised:

   ```bash
   ... host-admission --config /config/master.yaml withdraw \
     --fingerprint <64 lowercase hex> --withdrawn-by "<name>" --reason "<why>"
   ```

   Withdrawal stops new rooms immediately; rooms already open stay open until
   they close. Add a TIMEOUT sanction to close them at once.

Each grant and withdrawal also appends a line to `admin-audit.jsonl` in the master
data directory, with the admin token suffix, identity, approver, check and reason.
A refused request changes nothing and writes no record: a sanctioned identity,
one already admitted or already able to host, a withdrawal with nothing active,
or a missing or malformed field. Refusals exit with status 1 and usage errors
with 2. Plan one admitted host and a substitute. Never use
`deployment-smoke prepare`, a copied test database or lower thresholds for this.

## Official rooms

Official rooms are public Time Attack relay rooms that the master opens and runs
itself. No player hosts them, so nobody needs host admission for them, and they
stay listed while empty. The room browser lists them first, marked `OFFICIAL`.

List them in the master YAML as `officialRooms`, or put the same list in its own
file and name it with `officialRoomsFile` (resolved beside the YAML). Use one or
the other, not both:

```yaml
officialRooms:
  - id: s1-classics                  # lowercase letters, digits and dashes, at most 32
    name: Sonic 1 Classics           # browser name, at most 64 bytes
    game: s1                         # s1, s2 or s3k
    tracks: ["s1:0:0", "s1:1:0", "s1:2:0"]   # game:zone:act, distinct, at most 32
    determinismFingerprint: "0.8.0:afc7"
    maxPlayers: 16                   # optional, 1-256, default 16
    windowMinutes: 5                 # optional round length, 1-10, default 5
    nextTrack: ROTATION              # optional: ROTATION (default) or VOTE (needs 3 tracks)
```

At most 16 rooms. Each track must be a Time Attack track of the room's game.
The master refuses to start on an unknown field, a bad value, a duplicate ID, a
track it has no profile for, or a room that fails to open within 10 seconds.
The error names the field, never the file's contents.

`determinismFingerprint` must equal what the players' build computes for its
ROM, or their joins are refused. The master checks its shape at start: the
racing build, a colon and the ROM checksum in lowercase hex without leading
zeros (`0.8.0:afc7`), so a placeholder stops the master instead of refusing every
player. The racing build is usually the release's version. An update that leaves
gameplay unchanged keeps the earlier release's value, so players on both can race
each other. Read it from `RACING_BUILD` in
[`DeterminismFingerprint`](../../src/main/java/com/openggf/mods/run/DeterminismFingerprint.java)
at the release commit, then compute the fingerprint on a verified ROM:

```bash
bin/racing-server fingerprint --version 0.8.0 /path/to/sonic1.gen
```

Only a release reports the racing build: a dated version built from one unchanged
Git commit. Any other build reports its own version and commit, so it cannot join:
a development build, a build with local changes, or one made from a source archive.

Rounds start on their own. Nobody in the room can start a round, change the
ready rule or chat mode, invite or kick. A round starts once every player is
ready (with up to 5 players; from 6 nobody needs to ready), or 30 seconds after
the first player readies, whichever comes first. After the results and the vote,
`ROTATION` moves to the next track in the list and `VOTE` uses the players'
vote; the browser lists that next track as soon as the lobby announces it.
Trust and chat follow the ordinary relay rules: casual, unverified, the master's
chat limit, and the same admission rules for NEW players. A finish earns a clean
round towards hosting trust only when at least two admitted players finished
that round (a player's own room also counts a solo finish), at most one every
five minutes as in any relay room. Official rooms are the only rooms the master
spot-checks; see [moderation](#moderation).

If a room stops, the master reopens it after 5 seconds, doubling the wait to a
minute while it keeps failing. A restart reopens every room.
`racing-server official-rooms` lists, closes and reopens them by their configured
`id`. A close removes the room from the browser and returns its players to the menu
with a fixed message ("The server closed this room"). It lasts until `reopen` or
the next restart. Both record the reason in `admin-audit.jsonl`. Like [host admission](#admit-the-first-host), the
command reads the admin port and token from the master YAML and reaches only the
loopback admin listener, so run it where the master runs:

```bash
racing-server official-rooms --config <master.yaml> list
racing-server official-rooms --config <master.yaml> close --id s1-classics --reason "<why>"
racing-server official-rooms --config <master.yaml> reopen --id s1-classics --reason "<why>"
```

`list` prints each room with `open`, `closedByAdmin`, `playerCount` and its
`lastProblem`. Refusals, such as an unknown ID, exit with status 1 and usage
errors with 2. On an AMP instance, run it inside the container:

```bash
sudo docker exec -e JAVA_HOME=/AMP/openggf-multi/java -e JAVA_TOOL_OPTIONS=-Xmx64m \
  AMP_<instance name> /AMP/openggf-multi/server/bin/racing-server official-rooms \
  --config /AMP/openggf-multi/master.yaml list
```

On production, `ops/prestart.sh` passes `ops/official-rooms.yaml` (the list
alone, with no `officialRooms:` key) when it exists, and no official rooms when
it does not. Change the file and restart the instance; check it on Staging first.
The 0.8 launch list is [`official-rooms.launch.yaml`](amp-production/official-rooms.launch.yaml):
one room per game, rotating Green Hill, Spring Yard, Star Light and Scrap Brain 1;
Emerald Hill, Chemical Plant and Aquatic Ruin 1; and Angel Island 1 and 2 and
Hydrocity 1. Each room holds 256 players, the relay maximum. Players still NEW to the
master can fill a room to 80% (205 of 256). The other places are kept for ESTABLISHED
players.
Cutover step 3 fills in its fingerprints.
The `official` [rehearsal](../README.md#rehearsing-a-master) checks the first
listed room with a NEW guest; it expects S1 GHZ1 (`s1:0:0`) as that room's first track.

## Multiplayer stats

Run this on the master, inside its container when using Docker. It reads the
admin token from the same configuration as the other operator commands and
uses the authenticated loopback listener. No extra port or client update
is needed.

```bash
racing-server stats --config master.yaml
racing-server stats --config master.yaml --json
```

For the production AMP instance, once it has a build with the command, run

```bash
sudo docker exec -e JAVA_HOME=/AMP/openggf-multi/java -e JAVA_TOOL_OPTIONS=-Xmx64m \
  AMP_OpenGGFMulti-Prod01 /AMP/openggf-multi/server/bin/racing-server stats \
  --config /AMP/openggf-multi/master.yaml
```

The summary starts with the live count, then shows today and up to six
previous UTC days, newest first. `--json` returns the same snapshot as
`GET /admin/stats`. Each day's `totals` includes all counters. `byGroup` shows
room events by official game (for example `official/s1`) and combines all
player-created relays, including private ones, as `playerRelays`. A missing
group counter means zero.

| Support question | What to check |
|---|---|
| Is anyone playing? | `now.players` counts distinct identities admitted to relay rooms, including people waiting. `now.racing` counts those with an active attempt. The daily peaks use the same rules. Master sessions include browsers and probes. A relay or direct join route alone does not establish that someone joined. |
| Did people race together? | `ROUNDS` counts countdowns. `ROUNDS_WITH_STARTS` requires at least one accepted start. `ROUNDS_WITH_OVERLAP` requires two people racing at once in the same room. `ROUNDS_WITH_TWO_FINISHERS` requires two distinct finishers in one round, even if they took turns. |
| Did they finish? | `ENTRIES` counts the first accepted attempt per connection per round. Retries add to `ATTEMPTS`. The first accepted finish counts once per entry, even if the player tries again. A reconnect can create a new entry. A finish means the host accepted the claim, before any optional replay verification. |
| Where did they leave? | `LEFT_WITHOUT_START` counts stays ending before any accepted attempt. `LEFT_UNFINISHED` counts started entries that left without finishing. `NO_FINISH` means the player was still there when the round ended. `INTERRUPTED` covers unresolved entries during a room or server shutdown. |
| What went wrong? | Look for build or ROM mismatches, capacity or rate limits, other admission refusals, idle timeouts, stalled writes, full outgoing queues and transport errors. `estimatedPlayersWithRaceIssues` counts identities affected by refused starts, rejected finishes or invalid attempt or ghost traffic. A single player can trigger many events. Clock skew, deliberate exits and malformed traffic can also explain these signals. |

`JOIN_RATE_LIMITED` covers both broker limits and exhausted password attempts.
An incorrect password alone counts as `ROOM_ADMISSION_REJECTED`. Both give the
player the same denial. `ROUTE_UNAVAILABLE` counts refusals to retire or renew
a direct route, including failed tunnel fallback. `REMOVALS` counts individual
players the server removed, including ghost validation kicks and sanctions.

The finish percentage is `FINISHED / (FINISHED + LEFT_UNFINISHED + NO_FINISH)`.
Open and interrupted entries stay out of that fraction. Events count on the
day they happen, so an entry may start before midnight and finish the next day.
Direct rooms (including tunnel fallback) and LAN races run on another host.
The master cannot see their race outcomes or diagnose a client crash.

Daily player, racer, finisher and issue counts estimate distinct player keys.
Someone using another key can count twice. Fixed-size bitmaps combine keys
into buckets that change each UTC day, so collisions are possible. The stats
file keeps these bitmaps only for the current day, then keeps just totals.
Neither the report nor the file contains names, IP addresses, fingerprints,
chat, invite codes or player-supplied labels. Treat the file and backups as
private operator data. Someone with the file and a known fingerprint could
check its bucket for likely participation or race issues on the saved day.
Other keys can share the bucket, so a match is inconclusive.

Collection starts with the first updated master. There is no backfill.
The master saves changes to `racing-stats.json` in its data directory about
once a minute and at clean shutdown. A crash can lose recent events and leave
entries unresolved. Live counts always start empty after a restart.
`persistence` starts at `pending` on a fresh install. `ok` means history loaded
or saved, and `write-failed` means the master will retry. With `memory-only`
the master preserved an unreadable or incompatible file. Stop the master
and move the damaged file aside or restore a good copy before restarting.

## Optional verification workers

Not part of the 0.8 launch. Rehearse workers only on an isolated master with
test identities, fresh data and secrets distinct from production. A matching
worker enables spot checks of official-room results (never of rooms players
create). A failed check rejects the time and opens a [moderation](#moderation)
item; it does not ban. Read the [verifier decision](../../docs/architecture/audits/2026-12-16-multiplayer-security-08.md#verifier-decision)
and the [official-room verification plan](../../docs/architecture/plans/2026-12-18-official-room-verification.md)
first.

Create the registration token, add
`verifierRegistrationTokenFile: /run/secrets/verifier_registration_token` to that
master's YAML, and set `ROM_PATH` in its `deployment.env`. ROM files must already
be readable by the mapped container user; the mount is read-only. A worker may
advertise several ROMs by adding a mount and `--rom /roms/other.gen` for each.

```bash
openssl rand -hex 32 > "$OPERATOR_DIR/verifier-token"
chmod 644 "$OPERATOR_DIR/verifier-token"
```

With Compose, add the overlay. It gives the master the registration secret and
starts `verifier-1`; the master's certificate hostname is a private network
alias, so the worker reaches it with ordinary certificate validation:

```bash
docker compose --env-file "$OPERATOR_DIR/deployment.env" -f racing/deploy/compose.yaml \
  -f racing/deploy/compose.verification.yaml up -d --wait
# A second worker with its own identity volume:
docker compose --env-file "$OPERATOR_DIR/deployment.env" -f racing/deploy/compose.yaml \
  -f racing/deploy/compose.verification.yaml --profile second-verifier up -d --wait
```

Do not use `--scale verifier-1=2`: replicas would share one signing identity.
Add explicit services with unique data volumes, or run standalone workers.

`service_healthy` gates initial startup; workers also retry registration and later
connection failures. Each verifier is capped at two CPUs/4 GiB with a 2 GiB heap.

The registration token only turns registration on. Each worker also needs its
own enrollment, so it can be admitted and revoked on its own. Print the
worker's key fingerprint from its data volume, then enroll it on the master's
host with the operator's name, who runs the worker, and why:

```bash
# Standalone worker volume (with Compose: ... run --rm --no-deps verifier-1 --data /data --print-identity)
docker run --rm --mount type=volume,src=openggf-verifier-1-data,dst=/data \
  "openggf-racing-verifier:$IMAGE_TAG" --data /data --print-identity
docker exec -e JAVA_TOOL_OPTIONS=-Xmx64m openggf-master \
  /opt/openggf/bin/racing-server verifier-enrollment --config /config/master.yaml \
  enroll --fingerprint <hex> --enrolled-by "<operator>" --operated-by "<worker host and admin>" \
  --reason "<why>"
```

A worker that is not enrolled logs its fingerprint and keeps retrying. To
remove one worker, `verifier-enrollment ... revoke --fingerprint <hex>
--revoked-by "<operator>" --reason "<why>"`: its token stops working at once
and its unfinished jobs go back to the queue for another worker. `list` shows
each enrollment and whether that worker is registered now. A worker can
download only the recording of a job it currently leases.

For standalone containers, also mount the token into the master
(`--mount "type=bind,src=$OPERATOR_DIR/verifier-token,dst=/run/secrets/verifier_registration_token,readonly"`),
then run each worker:

```bash
export ROM_PATH='/absolute/path/to/your existing game.gen'
docker volume create openggf-verifier-1-data

docker run -d --name openggf-verifier-1 --restart unless-stopped \
  --network openggf-racing --read-only --cap-drop ALL --security-opt no-new-privileges \
  --pids-limit 256 --cpus 2 --memory 4g --stop-timeout 45 \
  --tmpfs /tmp:rw,exec,size=128m,mode=1777 \
  --log-driver json-file --log-opt max-size=10m --log-opt max-file=3 \
  -e JAVA_TOOL_OPTIONS='-Xms256m -Xmx2g' \
  --mount type=volume,src=openggf-verifier-1-data,dst=/data \
  --mount "type=bind,src=$ROM_PATH,dst=/roms/game.gen,readonly" \
  --mount "type=bind,src=$OPERATOR_DIR/verifier-token,dst=/run/secrets/verifier_registration_token,readonly" \
  "openggf-racing-verifier:$IMAGE_TAG" \
  --master "https://$MASTER_HOSTNAME:27900" \
  --registration-token-file /run/secrets/verifier_registration_token \
  --rom /roms/game.gen --data /data --shutdown-grace-seconds 30
```

The verifier retries if the master is still starting.

For a verifier on another machine, run just the verifier command above.
Use a fresh local identity volume, its operator's read-only ROM and the
verifier registration file. Omit `--network openggf-racing` and use ordinary
bridge networking with no published ports. Set the master URL to its
certificate hostname and actual HTTPS port. The remote worker needs neither
the master's TLS private key nor the admin token. No shared filesystem or
Compose installation is required.
Transfer built images through a private registry or `docker save`/`docker load`.
If using a registry with Compose, change the image prefix and pull policy explicitly.

## Moderation

You can look up a player, see their ban history and issue or lift a ban even
when the master has no verifier. Only a failed check with a retained upload
has a replay. A manual ban has no recording attached. The master does not
record every room or keep video of the players.

### Find a player and check their bans

Run the commands on the master's host, inside its container if applicable.
They read the port and token from the master YAML and use the loopback admin
listener. On AMP, use the same container invocation as for `official-rooms`.

```bash
racing-server moderation --config master.yaml bans
racing-server moderation --config master.yaml lookup --name "Player One"
racing-server moderation --config master.yaml bans --fingerprint "$PLAYER" --status all
```

- `bans` shows active bans and temporary review holds (`softBans`). Add
  `--status all` for expired and lifted entries, including who lifted a ban and
  why. A permanent ban has a null `expiresAt`. A timeout is separate.
- `lookup` matches the last recorded display name, ignoring ASCII case, and
  returns up to 25 matches, most recent first. Names can change and two
  people can share one. Check the full 64-character identity fingerprint
  against the report before using it as `PLAYER`. A name cannot ban someone.
- A ban confirmed by a moderator now carries the review's `moderationItem`.
  For a hold, look under `triggerItem` and review all open checks. Use
  `list --fingerprint "$PLAYER"` to find earlier decisions. The upgrade leaves
  old bans unlinked where the database never recorded the relationship.

For a report outside verification, choose a duration in whole hours or days,
such as `24h` or `7d`, or explicitly choose `permanent`. A second manual ban
on an already banned identity is refused.

```bash
racing-server moderation --config master.yaml ban --fingerprint "$PLAYER" \
  --duration 24h --by "Alex" --reason "Repeated abuse in the lobby, report 27"
racing-server moderation --config master.yaml lift-ban --fingerprint "$PLAYER" \
  --by "Sam" --reason "Appeal upheld, report 27"
```

### Review a failed check

A failed verification check rejects that time and opens a moderation item with
the identity, room, track, job, recording hash, worker key and time. The player
keeps their clean rounds after one failure.

A *soft ban* starts when an identity has `softBanFailedChecks` (default 2)
undecided items opened within `softBanWindowDays` (default 30). While it lasts:

- the master removes the player from relay rooms and tunnels, closes rooms they
  host and cancels room creation in progress;
- create, join and ready in any room are refused with "account on hold while a
  moderator reviews failed verification checks";
- the player can still connect and browse rooms;
- their clean rounds are held and they earn none.

The hold ends when a moderator has decided every open item for that identity.
The items, bans, holds and lifts stay in the identity database across restarts.

Choose the review item ID, which is distinct from the ban ID. Check
`recordingAvailable` on the item or ban before exporting.

```bash
racing-server moderation --config master.yaml list --fingerprint "$PLAYER"
racing-server moderation --config master.yaml export --item 42 --out case-42.json \
  --by "Sam" --reason "Review the disputed finish"
```

With no filter, `list` shows every open and decided item and all holds as JSON.
`--fingerprint` filters both lists by player. Use `--worker` with a verifier
key fingerprint to check for failures from the same worker. The player's
holds still appear even when no checks match that worker.

Export reads only the upload named in the item. A missing
item returns 404, an expired or missing recording returns 410 and a damaged
recording returns 409. A rejected export creates no file.

### Watch the replay offline

Keep the export private. It includes player and verifier fingerprints,
recorded inputs, review details, and for new items the original claim, rules,
splits and host swap decisions. The recording hash catches file damage.
Use a fresh export from the master for an appeal because someone can edit a
local copy. The file contains no ROM or admin credentials.

On a review machine with the matching racing build and your own matching ROM,
run the following command. You can omit `--video` to compare the claim without
OpenGL or FFmpeg. Playback has no connection to the master and cannot change a ban.

```bash
racing-server moderation replay --file case-42.json --rom /path/to/game.gen \
  --video case-42.mp4
```

Video needs OpenGL and FFmpeg with `libx264` on the path. On a Linux machine
without a display, use `JAVA_TOOL_OPTIONS=-Dopenggf.headless.gl=surfaceless-egl`
with Mesa EGL. Open the silent 60 fps MP4 in a video player to scrub through
the run. It shows the racer's gameplay, without room chat or other players.
Use the printed frame counts to compare times. For each swap, the report
gives the host's decision, the frame (starting at zero) and the video time.
Check those entries before treating a sudden position change as suspicious.
The tool checks that rendering agrees with the verifier replay before it
publishes a movie. Neither command overwrites a file.

Compare the original verdict, local result, finish, time and ghost hash.
A difference warrants investigation. A successful command means the replay
ran, even when the claimed time fails verification. Older items with inputs
but no original claim allow playback only. The tool refuses mismatched ROMs
or builds and swaps without matching host decisions.

By default the master keeps uploads for `recordingRetentionDays` (3 days).
To allow more time for reviews and appeals, set `moderationReplayDays: 30`
in the master YAML. The hourly cleanup then keeps existing uploads for open
items for 30 days after opening and confirmed items for 30 days after the
decision. Clearing a check ends that extension. The upload still counts once
towards `maxRecordingStorageBytes`. The setting cannot restore an expired
recording. Remove private exports and movies yourself once the review is over.

### Record the decision

```bash
racing-server moderation --config master.yaml decide --item 42 --outcome clear \
  --by "Sam" --reason "The original worker used the wrong build"
```

- `clear` dismisses the item. When no item is left open, the soft ban lifts and
  the held clean rounds return if no ban is active.
- `confirm` bans the identity through the ordinary sanction path, for
  `cheatBanDays` (0, the default, is permanent). It also withdraws any host
  admission and disconnects the identity's master sessions.
- `lift-ban` lifts all the identity's active bans and recomputes its tier.
  Separate timeouts and open holds still apply. Held clean rounds return
  once the identity is clear. Bans from before moderation discarded those
  rounds. A withdrawn host admission needs a new review.

Manual bans, exports, decisions and lifts require a named moderator and
reason in `admin-audit.jsonl`. A missing item or a lift without an active ban
returns 404. A second decision on an item returns 409. Refused commands exit
with status 1 and usage errors with 2.

## Deployment witness

`deployment-smoke` is an operator test for an isolated deployment. It drives the
checked-in S1 GHZ1 BK2 controller inputs through the verifier's normal replay boot,
requires natural completion, streams the resulting poses over a TLS relay room,
uploads the real input recording, and waits for an independently running worker's
accepted signed verdict. The finish includes the lap and split times from
the same replay as the streamed ghost. A missing split or an invented lap
fails verification even when the input and ghost hashes match.

Build the portable distribution, choose a new scratch path, and prepare the fixture
**before starting its master**:

```bash
target/racing-server/dist/bin/racing-server deployment-smoke prepare --data /absolute/new-smoke-fixture
```

Preparation refuses an existing directory. It creates `client/`, a marker, and
`master/master-identities.db` with only the smoke client's trusted account, so a
verified room can be exercised without waiting weeks for normal trust promotion.
Use that `master/` as the isolated master's writable `/data`, with permissions for
UID 10001; keep `client/` outside its mount. Never use a production data directory.
Configure TLS and start a separately running verifier with the S1 ROM and matching
build, and [enroll its key](#optional-verification-workers) on the fixture master.
Then, from the repository root:

```bash
target/racing-server/dist/bin/racing-server deployment-smoke run \
  --data /absolute/new-smoke-fixture --master https://racing.example.org:27900 \
  --rom '/absolute/existing/Sonic The Hedgehog (W) (REV01) [!].gen' \
  --movie "$PWD/src/test/resources/traces/s1/ghz1_fullrun/ghz1_fullrun.bk2"
```

The fixture's master must use the default trust thresholds and a blank
`publicBaseUrl` or the same HTTPS origin as `--master`. For a private test CA,
configure the Java truststore on both client and verifier. `replay` instead of
`run`, omitting `--data` and `--master`, checks the ROM/controller route alone.
The default movie start is frame 840; only controller inputs enter the engine.
Successful network execution emits a JSON line with `"phase":"verified"` after
`replayed` and `uploaded`. If a run disconnects after upload, check the
fixture's verdict and sanctions before retrying with fresh test data. A
healthy master alone is a narrower check. Delete only
the isolated fixture's containers, volumes and generated data after inspection.

## Multiplayer testbed (AMP)

The project's own testbed runs the master (no verifier) as
[CubeCoders AMP](https://cubecoders.com/AMP) instances on a shared host, from the
`openggf-multi` template in
[OpenGGF/openggf-amp-templates](https://github.com/OpenGGF/openggf-amp-templates).
Routing is by port: the master terminates TLS itself and enforces per-IP limits, so
an SNI or HTTP reverse proxy in front of it would hide client addresses.

| Branch | Player address | Endpoint (from SRV) | AMP instance | Rolling prerelease |
|---|---|---|---|---|
| master | `multi.openggf.com` | `wss://multi.openggf.com:27900/master` | OpenGGF Multi (Production); see [production master](#production-master-amp) | none: the operator pins each release |
| develop | `multi-dev.openggf.com` | `wss://multi-dev.openggf.com:27910/master` | OpenGGF Multi-Dev | `multi-dev-latest` |
| next | `multi-next.openggf.com` | `wss://multi-next.openggf.com:27920/master` | OpenGGF Multi-Next | `multi-next-latest` |

The testbed names share the `openggf-multi-testbed` Let's Encrypt certificate
(`multi-dev` and `multi-next`); production has its own `openggf-multi-prod`
certificate for `multi.openggf.com` alone, so the two never share a key. A certbot
deploy hook ([copy](amp-production/certbot-deploy-hook.sh)) copies each certificate
only into its own instances' `openggf-multi/tls/`, and a master loads it at its next
start. Each instance reserves Master Port + 1 for the loopback-only admin listener.

The template's pre-start script regenerates each testbed master's YAML on every
start. Production replaces that script; see below. AMP runs every instance in a
container that sees the instance's `openggf-multi/` as `/AMP/openggf-multi/`, and
the generated YAML uses those paths. To [admit a host](#admit-the-first-host) on
an AMP master, run the command inside that container:

```bash
sudo docker exec -e JAVA_HOME=/AMP/openggf-multi/java -e JAVA_TOOL_OPTIONS=-Xmx64m \
  AMP_<instance name> /AMP/openggf-multi/server/bin/racing-server host-admission \
  --config /AMP/openggf-multi/master.yaml grant --fingerprint <64 lowercase hex> \
  --approved-by "<name>" --identity-check "<how confirmed>" --reason "<why>"
```

### Hostname discovery (SRV records)

Players type only the host name; each build defaults to its own branch's master
(Time Attack's **Build default**). The client looks up the port in DNS:

```dns
_openggf._tcp.multi.openggf.com.       SRV 0 0 27900 multi.openggf.com.
_openggf._tcp.multi-dev.openggf.com.   SRV 0 0 27910 multi-dev.openggf.com.
_openggf._tcp.multi-next.openggf.com.  SRV 0 0 27920 multi-next.openggf.com.
```

The service hosts stay CNAMEs to the AMP host. Each record's target must be the
service host itself: the client keeps the typed name for TLS (SNI and certificate
checking), so DNS can change only the port. A record naming any other target is
rejected, not followed. CNAME targets are a deliberate deviation from RFC 2782.
Discovery fails closed (no record, a `.` target or a lookup failure is an error; there
is no fallback port) and nothing is cached in the client, so a moved port takes
effect after the resolver's TTL. Lower the TTL before moving a port. The master still
terminates TLS itself, so per-IP limits, DIRECT room addresses and certificate-bound
login are unchanged. SRV does not help players whose networks block these ports.

`racing/deploy/master-channels.properties` is the single channel list, identical on
every branch:

```properties
master=multi.openggf.com:27900
develop=multi-dev.openggf.com:27910
next=multi-next.openggf.com:27920
```

Player builds read it through the Maven property `openggf.multiplayer.channel` (CI
passes the branch, release builds pass `master`, local builds default to `develop`;
see [CONFIGURATION.md](../../CONFIGURATION.md#build-properties-for-bundled-mods)).
CI's deploy job reads its endpoint from the same file:

```bash
python3 racing/deploy/master_channels.py endpoint develop   # wss://multi-dev.openggf.com:27910/master
python3 racing/deploy/master_channels.py check-srv develop  # published SRV must match the file
```

`check-srv` is the drift check: it runs before every deploy, requires every published
record for the branch to name its host and catalogue port, and fails the job on any
mismatch or lookup failure. CI never edits DNS; fix the record or the catalogue. Moving
a port means changing the AMP instance, the SRV record and this file together. Native
release builds also run `OpenGGF --check-master-discovery multi.openggf.com`, the
packaged JNDI DNS witness, on each platform.

### Deploying

After smoke passes on a develop or next push, the Integration smoke workflow's
`deploy-multiplayer` job first runs
the SRV drift check, then builds
`target/racing-server/dist`, replaces the branch's rolling prerelease asset
`openggf-racing-server.zip` (moving its tag to the tested commit), and runs:

```bash
AMP_URL=https://amp.example.org AMP_USERNAME=... AMP_PASSWORD=... \
  python3 racing/deploy/amp_deploy.py --instance-id <AMP instance ID> \
  --endpoint wss://multi-dev.openggf.com:27910/master
```

The script stops the instance's application, runs AMP's update (Temurin 25 JRE plus
the prerelease zip), starts it and requires a certificate-validated WebSocket
upgrade. Credentials come only from the environment and the panel URL must be HTTPS.
The CI account belongs to an ADS role limited to Manage/Start/Stop/Restart on the
OpenGGF instances and, inside each instance, a role limited to application
start/stop/restart/update and console reading. The branch's GitHub environment
(`multiplayer-dev`, `multiplayer-next`) admits only that branch and holds
`AMP_INSTANCE_ID`, `RELEASE_TAG` and the `AMP_PASSWORD` secret. The endpoint comes from
the catalogue; an old `MULTI_ENDPOINT` environment variable is no longer read.
Every deploy restarts the master, which disconnects rooms (see below).

### Check the installed testbed build

Dev and Next can speak the same protocol. A successful room browse or
WebSocket upgrade alone cannot tell you which build AMP installed. At a
branch rollover or after changing the template, check both instances.

1. Match the instance's **ReleaseTag** in AMP and the GitHub environment's
   `RELEASE_TAG` to the [branch table](#multiplayer-testbed-amp). Check each
   tag against the last successful **Integration smoke** deployment on its
   branch. A recent push can still be waiting for the quiet period.

   ```bash
   git ls-remote --refs https://github.com/OpenGGF/OpenGGF.git \
     refs/tags/multi-dev-latest refs/tags/multi-next-latest
   ```

2. From each instance's `openggf-multi/` directory, read the installed engine.
   Expect the branch's POM version, the corresponding tag's short commit
   and `app.dirty=false`.

   ```bash
   unzip -p server/lib/openggf-engine.jar version.properties | grep -E '^app\.(version|commit|dirty)='
   ```

3. If a build differs, check the tag used by the instance's update task.
   Before switching a live instance, test the corresponding server archive
   on [isolated staging](#production-master-amp). Verify that a first host
   can create a room under the intended admission policy, a guest can join
   and moderation still works. Keep the previous build available for rollback.
   A build that requires past races to host needs a way to open the first room.

## Production master (AMP)

The 0.8 public service runs as the AMP instance **OpenGGF Multi (Production)**
(`OpenGGFMulti-Prod01`) on the testbed host. It shares only the machine with the
testbed. It has its own data directory, trust database, master identity, admin
token, TLS certificate and key. CI never deploys it: the CI account has no
permission on it and no GitHub environment names it.

A second instance, **OpenGGF Multi-Staging (isolated)** (`OpenGGFMulti-Staging01`),
runs the same production stages on port 27930 with the testbed certificate. It
serves rehearsals and restore drills at `wss://multi-dev.openggf.com:27930/master`.
It has no SRV record. Keep it firewalled to the operator, and delete its `data/`
after each drill.

| Item | Production |
|---|---|
| Player endpoint | `multi.openggf.com`, SRV `_openggf._tcp` → `wss://multi.openggf.com:27900/master` |
| Admin listener | `127.0.0.1:27901` (host networking); token in `secrets/admin-token` |
| Container | 2 vCPU, 2048 MB, heap 1024 MB; **Start on boot** off until cutover |
| Mode | [Launch mode](#launch-mode): TLS, Quick Chat, no verifier registration, default trust thresholds |
| Certificate | certbot lineage `openggf-multi-prod`, `multi.openggf.com` only |

### Layout and production stages

Paths are under the instance's `openggf-multi/` (`/AMP/openggf-multi/` in its container):

| Path | Contents |
|---|---|
| `releases/<version>-<commit>-<zip digest>/` | One unpacked server distribution with `RELEASE.json` (archive digest, source, engine version and commit, build identity) and `SHA256SUMS` |
| `runtimes/<java version>-<digest>/` | One Temurin 25 JRE with the same two records |
| `server`, `java` | Symlinks to the active release and runtime |
| `server.previous`, `java.previous` | What each replaced. `rollback` swaps `server` and `server.previous` |
| `ops/prestart.sh` | The [production pre-start](amp-production/prestart.sh), installed by the operator |
| `ops/official-rooms.yaml` | Optional [official rooms](#official-rooms) list, written by the operator |
| `master.yaml` | Rewritten by `ops/prestart.sh` at every start |
| `secrets/admin-token` | Generated at first start. Never backed up |
| `tls/` | Written by the deploy hook. Never backed up |
| `data/` | Master identity, `master-identities.db` (trust, sanctions, verdicts, host admissions), recordings, `admin-audit.jsonl`, [`racing-stats.json`](#multiplayer-stats) |

The instance replaces two template stages:

- **Update.** Its only update stage, *Verify pinned release (never downloads)*,
  runs `sha256sum --strict -c SHA256SUMS` in `server` and `java` and prints both
  `RELEASE.json` files. AMP's Update button cannot fetch a rolling build.
- **Pre-start.** It runs `ops/prestart.sh` with the template's arguments. The
  script refuses to start unless `server` and `java` are pinned symlinks whose
  files match their sums and both TLS files exist. It then deletes any verifier
  token and writes `master.yaml` with no verifier setting.

After every start, the console prints `verifier registration off`, whether
official rooms come from `ops/official-rooms.yaml`, and the release and runtime IDs. `POST https://multi.openggf.com:27900/verifier/register`
must answer 404.

[`amp_production.py`](amp_production.py) manages the pinned files. Install it on the host as
`/usr/local/sbin/openggf-amp-production` (root, 0755) and run it as root. Installs,
rollbacks, backups and restores refuse while the instance's master port accepts
connections, so stop the application in AMP first:

```bash
openggf-amp-production status OpenGGFMulti-Prod01        # links, listening, effective YAML flags
openggf-amp-production verify OpenGGFMulti-Prod01        # every pinned file against its sums
openggf-amp-production install-server OpenGGFMulti-Prod01 <zip> --sha256 <hex> --source "<build record>"
openggf-amp-production install-java OpenGGFMulti-Prod01 <tar.gz> --sha256 <hex> --source "<URL>"
openggf-amp-production rollback OpenGGFMulti-Prod01
openggf-amp-production backup OpenGGFMulti-Prod01 --dest /var/backups/openggf-multi/OpenGGFMulti-Prod01
openggf-amp-production restore OpenGGFMulti-Staging01 <backup.tar.gz> --sha256 <hex>
```

`install-server` checks the expected digest, every file against the archive's
`distribution.json` and the engine build identity. It refuses a dirty build. Keep
the source archives in `/var/lib/openggf-multi/artefacts/` (root, 0700).

### Cutover to the release build

Release CI builds no server archive, so the operator builds one from the release
commit. Do this only after the lead approves opening the service.

1. In a clean, detached checkout of the release commit, with Java 25, run
   `python3 racing/server/build.py --distribution`. Then zip the result the
   way CI does:
   `cd target/racing-server/dist && python3 -m zipfile -c ../../openggf-racing-server.zip bin lib distribution.json`.
   Record the commit and the archive's `sha256sum`.
2. Copy the archive to `/var/lib/openggf-multi/artefacts/openggf-racing-server-<commit>.zip`
   and compute its SHA-256 again on the host. The two digests must match.
3. Make the [official rooms](#official-rooms) list for this release from the
   launch template, [`official-rooms.launch.yaml`](amp-production/official-rooms.launch.yaml):
   one room each for S1, S2 and S3K. Every `determinismFingerprint` includes the
   racing build, so a list made for another one refuses every player, and a
   bad list stops the master from starting. The template's values say
   `regenerate at cutover` and are not fingerprints, so an unedited copy stops
   the master. With the release's distribution, run
   `bin/racing-server fingerprint --version <racing build> <verified ROM>` for
   each game, using the release's [racing build](#official-rooms) (for example
   `0.8.0`). Put each result in place of that room's value and save the list as
   `official-rooms.yaml`. Copy it to Staging's `ops/official-rooms.yaml`.
4. Rehearse on Staging. Install the release's
   [`amp-production/prestart.sh`](amp-production/prestart.sh) as Staging's
   `ops/prestart.sh`; the copy from before official rooms ignores the list. Run
   `install-server OpenGGFMulti-Staging01 ...` and start
   Staging. Its console must say `official rooms from ops/official-rooms.yaml`,
   and `racing-server official-rooms ... list` must show every room `open` with
   no `lastProblem`. Run the [rehearsal](#rehearsal), including `official`, with
   the release player build. Then stop Staging and delete its `data/`.
5. Stop production in AMP. Run `backup`, then
   `install-server OpenGGFMulti-Prod01 <zip> --sha256 <hex> --source "<tag, commit, builder>"`,
   then `verify`. Install the release's `prestart.sh` as production's
   `ops/prestart.sh`, and copy the list that passed on Staging to production's
   `ops/official-rooms.yaml`.
6. Start production. Its console must show the new release ID,
   `verifier registration off` and `official rooms from ops/official-rooms.yaml`,
   and `official-rooms list` must show every room `open`. From outside, run
   `python3 racing/deploy/master_channels.py check-srv master` and repeat the
   404 check above. Then run the certificate-validated check, using
   `-Pexternal-master -Dopenggf.externalMaster=multi.openggf.com` (see
   [below](#opt-in-live-master-check)).
7. Confirm the first host is still admitted: `host-admission list` with the
   AMP command above must show the shared official host identity (fingerprint
   `18e5a798…5ae8`, granted 2026-12-18) as active. Both operators use that
   identity, so it needs no substitute. To admit another host, use
   [`grant`](#admit-the-first-host) and record it.
8. With the lead's approval, set `PROD_PRELAUNCH=open` in
   `/etc/default/openggf-multi-firewall` and run
   `systemctl restart openggf-multi-firewall`. This removes the pre-launch rule
   on 27900 now and stops the unit adding it back at boot. Check that
   `iptables -S INPUT` no longer lists `openggf-prod: closed until cutover`.
   Then turn on Start on boot. Repeat create and join with the release build
   from two networks.

### Rollback

1. Stop production.
2. Run `rollback OpenGGFMulti-Prod01`, which swaps `server` and `server.previous`.
3. Run `verify`, then start production.

An older server may not read data written by a newer one. If the release changed
the database, also `restore` the backup from step 5 of the cutover. `restore`
keeps the replaced directory as `data.replaced-<time>`. Rollback leaves the Java
runtime alone; to change it, run `install-java` with the earlier archive.

### Backup and restore

Stop the application before a backup; the tool refuses otherwise. It does five
things:

- copies `data/`
- checks the SQLite store with `integrity_check`
- records the identity digests, file digests and row counts in `MANIFEST.json`
- writes a 0600 `.tar.gz`
- writes a `.sha256` beside it

Copy each archive off the host. `restore` checks the digest, the member paths,
every file against the manifest and the store summary. Only then does it swap
the directory in.

Restore drills go into Staging, never into a second production master that is
running: the restored master identity is production's. Start Staging, then
check two things. `data/master-identity/player-identity.pub` must keep its
digest after start (a changed digest means the master made a new identity), and
the health check must pass. Then stop Staging and delete its `data/`.

### Rehearsal

`racing-server rehearse` (see the [racing README](../README.md#rehearsing-a-master)) drives
two real clients against Staging:

- **Relay.** A NEW guest's room creation is refused. The admitted host creates
  a public relay room. The guest finds it in the browser, joins and readies.
  Both race GHZ1 to a natural finish, and the guest leaves and rejoins.
- **Private.** A wrong password is refused and the right one admitted.
- **Official.** The first listed [official room](#official-rooms) is S1 GHZ1. A NEW
  guest joins it, readies and races with nobody hosting, then leaves and rejoins.
- **Down.** Browsing a stopped master shows an error.
- **LAN and solo.** Manual LAN and offline solo work with the master Off.

The host role stops after its first browse and writes its fingerprint to
`host.identity` in the signal directory. Admit it with `host-admission grant` in
the Staging container, then create `operator.admitted` there.

Run the clients from a checkout of the release commit after
`python3 racing/server/build.py` and `mvn -Dmse=off -DskipTests package`: the
client needs the bundled Time Attack in `target/`. A lone `official` guest can
stop at `local ready`, because its own ready starts the round at once; run it
again, or run two guests together.

**Launch list, 2026-12-18.** The [launch template](amp-production/official-rooms.launch.yaml)
ran on Staging with develop `99887ce015` (version `0.8.prerelease-99887ce01`;
fingerprints S1 `afc7`, S2 `d951`, S3K `98af` after the version):

- All three rooms opened at start, and `official-rooms list` showed each one
  `open` with no `lastProblem`.
- Two NEW `official` guests joined the S1 room together, readied and raced Green
  Hill 1 in one round with nobody hosting. Both finished and saw both
  standings, then left and rejoined.
- When the lobby reopened after the results, it announced Spring Yard 1, and
  the next round loaded Spring Yard 1.
- A NEW player joined the S2 and S3K rooms with that build's fingerprints.
- `close` took the S1 room out of the browser and sent its player back to the
  menu. `reopen` listed it again, starting from Green Hill 1. Both are recorded
  in `admin-audit.jsonl`, and an unknown ID exits with status 1.
- Two gaps remain. The browser row keeps showing a room's first track after the
  room moves on. A closed room's players see the generic "Connection to the
  room was lost", not the close reason.

### Stop conditions

Close port 27900 again (or stop production) and report when any of these happens:

- `verify` fails, the console lacks `verifier registration off`, or
  `/verifier/register` answers anything but 404.
- Port 27900 serves any certificate but `openggf-multi-prod`, or `check-srv master` fails.
- A NEW identity creates a room, or the admitted host cannot.
- An official room is not `open` in `official-rooms list`, or its players are refused.
- A wrong private-room password is admitted.
- The master identity's digest changes across a restart, update or restore.
  Clients pin the master key.
- The other tenants on the host lose CPU, memory or uplink.

### Host notes

- **Firewall.** [`openggf-multi-firewall.service`](amp-production/openggf-multi-firewall.service)
  adds OpenGGF's rules at boot, after `netfilter-persistent` and before AMP
  starts its instances. It runs [`openggf-multi-firewall`](amp-production/openggf-multi-firewall.sh),
  which puts each rule at the top of `INPUT` only if it is not already there:
  - IPv6: drop TCP 27900 and 27930.
  - IPv4: drop TCP 27930 except from the operator.
  - IPv4, until cutover: drop TCP 27900 except from the operator.

  `/etc/default/openggf-multi-firewall` sets `OPERATOR_IPV4` and
  `PROD_PRELAUNCH` (`closed` until cutover). Install the script as
  `/usr/local/sbin/openggf-multi-firewall` (root, 0755) and the unit in
  `/etc/systemd/system/`, then run `systemctl enable --now openggf-multi-firewall`.
  Restarting the unit prints the OpenGGF rules and adds no duplicates. Before
  changing `OPERATOR_IPV4`, delete the rules that name the old address
  (`iptables -D INPUT ...`, copied from `iptables -S INPUT`). The unit only adds
  missing rules, so an old `! -s <old address>` rule would stay and lock the
  operator out. Never
  run `iptables-save > /etc/iptables/rules.v4` or `netfilter-persistent save`
  for these rules: both capture Docker's chains and the other tenants' rules.
- **IPv6.** The master also listens on the host's IPv6 address, but there is no
  AAAA record. Keep IPv6 closed until the per-address limits are reviewed for
  IPv6, where every address counts separately.
- **Client addresses.** Nothing proxies 27900, so the master sees each player's
  own address. The master admits at most 4 concurrent connections per address,
  and that number is hard-coded. In the rehearsal, each client held one
  connection while browsing, racing or in a lobby: two clients behind one
  address never held more than two. A fifth connection from one address is
  closed during the TLS handshake (checked on Staging). A fifth player behind
  one shared address, such as a household or carrier-grade NAT, therefore
  cannot connect.
- **Certificates.** Renewal installs new files, but the master loads them only
  when it restarts. Restart it in a maintenance window within 30 days of renewal.
- **Capacity.** The host has 8 vCPU and 23 GiB of RAM. Its measured uplink is at
  least 400 Mbit/s. The other tenants averaged about 1.5 Mbit/s of upload over 64
  days. The [scale study](../../docs/architecture/audits/performance/2026-10-21-multiplayer-component-performance.md)
  measured about 41 Mbit/s of relay payload for 1,024 racers. Repeated on 2026-12-23
  with the server process held to two cores, as in the production container, four full
  rooms finished with 0.49 core, 357 MiB and 40 Mbit/s.

## Operation and updates

- Back up the entire master `/data` volume while the master is stopped, including
  SQLite state, master identity, retained recordings and audit log. Back up each
  verifier's identity volume separately. New volumes inherit image UID/GID 10001;
  restored/bind-mounted volumes must be writable by that container user.
- Never share a worker's identity directory between concurrent processes. Reuse it
  only when replacing that same worker. Do not copy a production data volume into
  a running duplicate master.
- Drain verifiers before stopping the master: stop workers with a 45-second Docker
  timeout, then stop the master. The worker stops taking new jobs, lets an active
  cycle finish for up to its configured grace, then exits. A killed or overlong job
  can be requeued after lease expiry while the master stays up. Heartbeats report
  liveness; they do not extend leases.
- Rooms, live sessions, worker registrations and queued/leased jobs are in memory.
  Restarting the master disconnects rooms and loses those jobs. Preserved SQLite
  and recordings do not provide job recovery or seamless master failover.
- Build a new revision tag, schedule a maintenance window, stop workers then master,
  back up data, replace images, and start master then workers. Keep the previous
  image and compatible data backup for rollback. Do not change verifier builds
  independently of clients expecting their fingerprints.
- Renew TLS files and restart the master to load them. Rotate file-backed tokens by
  replacing the host files and recreating affected containers; a replaced inode is
  not guaranteed to update an existing bind mount. Restart workers after changing
  the registration token. Do not overwrite backups or remove volumes as an update
  shortcut; `docker compose down` preserves volumes unless `--volumes` is supplied.

Verified rooms still require an eligible trusted creator and a live verifier with
the correct build/ROM fingerprint. The current menu creates casual rooms; Docker
does not change that UI or its admission rules. See [server configuration](../../CONFIGURATION.md#racing-server-master-verifier-settings)
and the [deployment design and validation record](../../docs/architecture/plans/2026-10-23-racing-docker-deployment.md).

### Opt-in live master check

From the repository root, with Java 25:

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Pexternal-master test
# Override for next, or an explicit certificate-validated wss endpoint:
python3 tools/testing/maven_queue.py -Dmse=off -Pexternal-master -Dopenggf.externalMaster=multi-next.openggf.com test
```

The default is the develop service, `multi-dev.openggf.com`. This checks real
SRV discovery, TLS, protocol authentication/admission and an S3K room-list reply.
An empty browser is valid. Network, certificate and admission errors fail the run;
there are no missing-server skips or relaxed TLS checks. The temporary identity
is deleted by JUnit, although the server may retain its normal admission record.
The class is named `ExternalMasterIT` so ordinary smoke, guards and release tests
do not select it; the profile explicitly selects it and enables its second guard.

This is a service/browser check, not certification of room creation, joins,
readiness, ghost relay, gameplay or verifier processing. Those have local tests;
the isolated deployment smoke tool above covers a real verified relay attempt
with a prepared trusted account. Public hosting requires the server's normal
trust policy; this check never bypasses it or joins other players' rooms.
