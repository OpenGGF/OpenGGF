package com.openggf.game.sonic2.competition;

import com.openggf.audio.AudioManager;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.camera.Camera;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.GameStateManager;
import com.openggf.game.CharacterKey;
import com.openggf.game.competition.NativeCompetitionRoster;
import com.openggf.game.LevelState;
import com.openggf.game.sonic2.Sonic2RevisionProfile;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.level.objects.DefaultPowerUpSpawner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Native retail competition ledger, controller slots and results transitions. */
public final class Sonic2CompetitionSession implements NativeCompetitionRoster,
        RewindSnapshottable<Sonic2CompetitionSession.Snapshot> {
    public enum Phase { SELECT, ACT, ACT_RESULTS, ZONE_RESULTS, GAME_RESULTS,
        SPECIAL_STAGE, SPECIAL_ACT_RESULTS, SPECIAL_ZONE_RESULTS, FINISHED }
    private Sonic2RevisionProfile revisionProfile;
    private boolean revisionBound;
    private final Sonic2CompetitionPlayerState[] progress;
    private final AbstractPlayableSprite[] players = new AbstractPlayableSprite[2];
    private final Camera[] cameras = new Camera[2];
    // Native Results_Data_2P has three rows per zone; null represents the $FFFF unplayed word.
    private final List<Sonic2CompetitionResults.Wins> ledger = new ArrayList<>(Collections.nCopies(12, null));
    private Phase phase = Phase.SELECT;
    private int selection, zone, act, firstFinisher = -1, loserTimeLeft, specialIndex, specialSector;
    private final com.openggf.game.sonic2.competition.state.Sonic2TeleportClock teleportClock =
            new com.openggf.game.sonic2.competition.state.Sonic2TeleportClock();
    private boolean spinComplete;
    private int timeOverMask;
    private int pendingTimeOverMask;
    private boolean gameOver;
    private int presentationFrame;
    private boolean resultsPlcReady;
    private int levelMusic;
    private List<Integer> specialRings = new ArrayList<>(Collections.nCopies(6, 0));
    private Sonic2CompetitionResults.Metrics p1Result, p2Result;

    public Sonic2CompetitionSession() {
        this(Sonic2RevisionProfile.COMPATIBLE);
        revisionBound = false;
    }

    public Sonic2CompetitionSession(Sonic2RevisionProfile revisionProfile) {
        this.revisionProfile = java.util.Objects.requireNonNull(revisionProfile, "revisionProfile");
        revisionBound = true;
        progress = new Sonic2CompetitionPlayerState[] {
                new Sonic2CompetitionPlayerState(0, () -> this.revisionProfile),
                new Sonic2CompetitionPlayerState(1, () -> this.revisionProfile)};
    }

    /** The host binds the loaded module's immutable profile before exposing its native world. */
    void bindRevisionProfile(Sonic2RevisionProfile profile) {
        java.util.Objects.requireNonNull(profile, "profile");
        if (revisionBound && !revisionProfile.equals(profile))
            throw new IllegalStateException("Native competition belongs to another ROM revision");
        revisionProfile = profile;
        revisionBound = true;
    }

    public Sonic2RevisionProfile revisionProfile() { return revisionProfile; }

    public record Snapshot(Phase phase, int selection, int zone, int act, int firstFinisher,
                           int loserTimeLeft, boolean spinComplete, int specialIndex, int specialSector,
                           com.openggf.game.sonic2.competition.state.Sonic2TeleportClock.State teleport, int timeOverMask, int pendingTimeOverMask, boolean gameOver, int presentationFrame,
                           boolean resultsPlcReady, int levelMusic,
                           List<Integer> specialRings,
                           List<Sonic2CompetitionResults.Wins> ledger,
                           Sonic2CompetitionPlayerState.State player1, Sonic2CompetitionPlayerState.State player2,
                           Sonic2CompetitionResults.Metrics p1Result, Sonic2CompetitionResults.Metrics p2Result) {
        public Snapshot {
            specialRings = List.copyOf(specialRings);
            ledger = Collections.unmodifiableList(new ArrayList<>(ledger));
        }
    }

    public Phase phase() { return phase; }
    public int presentationFrame() { return presentationFrame; }
    public void advancePresentation() { presentationFrame++; }
    public boolean resultsPlcReady() { return resultsPlcReady; }
    public void setResultsPlcReady(boolean ready) { resultsPlcReady = ready; }
    /** Native Level_Music is gameplay state, independent of the audio driver's active song. */
    public int levelMusic() { return levelMusic; }
    public void playLevelMusic(com.openggf.data.Rom rom, int romZone, com.openggf.audio.AudioManager audio)
            throws java.io.IOException {
        // Level_GetBgm / MusicList2 (s2.asm:4730-4748,4898-4914).
        if (romZone < 0 || romZone > 16) throw new IllegalArgumentException("S2 zone " + romZone);
        int nativeId = rom.readByte(com.openggf.game.sonic2.Sonic2RomAddresses.address(rom, 0x3EB2) + romZone) & 0xFF;
        levelMusic = nativeId;
        audio.playMusic(engineMusic(nativeId));
    }
    public static int engineMusic(int nativeId) {
        for (var music : com.openggf.game.sonic2.audio.Sonic2Music.values())
            if (music.nativeId == nativeId) return music.id;
        throw new IllegalArgumentException("Unknown S2 music " + nativeId);
    }
    public void playSelectMusic(com.openggf.audio.AudioManager audio) {
        // MenuScreen (s2.asm:11813-11814) requests Options without changing Level_Music.
        audio.playMusic(com.openggf.game.sonic2.audio.Sonic2Music.OPTIONS.id);
    }
    public void playResultsMusic(com.openggf.audio.AudioManager audio) {
        // TwoPlayerResults (s2.asm:10776-10782): compare native Level_Music, not playback state.
        var music = com.openggf.game.sonic2.audio.Sonic2Music.RESULTS_2P;
        if (levelMusic == music.nativeId) return;
        levelMusic = music.nativeId;
        audio.playMusic(music.id);
    }
    /** Title clears emeralds; the shipped options VS branch deliberately retains them. */
    public void initializeEntry(com.openggf.game.GameStateManager source, boolean fromOptions) {
        reset();
        if (fromOptions) {
            // OptionScreen_Select_Not1P (s2.asm:12136-12156), fixBugs=0; fixed branch clears them.
            var bank = gameState(0);
            bank.restoreSaveProgress(bank.getLives(), bank.getContinues(),
                    source.getCollectedChaosEmeraldIndices(), source.getCollectedSuperEmeraldIndices(),
                    source.isEmeraldsConverted());
        }
        // TitleScreen_CheckIfChose2P (s2.asm:4560-4572) takes the cleared reset banks.
    }
    public boolean allResultsCompleted() {
        // TwoPlayerResultsDone_ZoneOrSpecialStages (s2.asm:10885-10906).
        // MOVE.W into zeroed D0 then ADD.L: eight unsigned words; only the high
        // word of the sum is tested. Retail game-over $FEFF/$FFFE can carry it.
        int sum = 0;
        for (int z = 0; z < 4; z++) for (int row = 0; row < 2; row++) {
            var wins = actResult(z, row);
            sum += resultWord(wins);
        }
        return (sum >>> 16) == 0;
    }
    public int selection() { return selection; }
    void selectCard(int card) { selection = card; }
    public int currentZone() { return zone; }
    public int act() { return act; }
    public int romZone() { return switch (zone) { case 0 -> 0; case 1 -> 11; case 2 -> 12; default -> -1; }; }
    public int firstFinisher() { return firstFinisher; }
    public int signpostFace() { return firstFinisher < 0 ? -1 : firstFinisher + 3; }
    public int loserTimeLeft() { return loserTimeLeft; }
    public int specialStageIndex() { return specialIndex; }
    public int specialSector() { return specialSector; }
    public List<Integer> specialRings() { return List.copyOf(specialRings); }
    public int teleportTimer() { return teleportClock.timer(); }
    public com.openggf.game.sonic2.competition.state.Sonic2TeleportClock teleportClock() { return teleportClock; }
    public boolean teleportWhite() { return teleportClock.timer() >= 0x10; }
    public boolean timeOver(int slot) { checkSlot(slot); return (timeOverMask & (1 << slot)) != 0; }
    /** Actor owner consumes each KillCharacter request once; flags persist through the death card. */
    public int consumeTimeOverRequests() { int value = pendingTimeOverMask; pendingTimeOverMask = 0; return value; }
    public Sonic2CompetitionResults.Metrics resultMetrics(int slot) { checkSlot(slot); return slot == 0 ? p1Result : p2Result; }
    public Sonic2CompetitionPlayerState playerState(int slot) { checkSlot(slot); return progress[slot]; }
    public LevelState levelState(int slot) { return playerState(slot); }
    public GameStateManager gameState(int slot) { return playerState(slot).gameState(); }
    public AbstractPlayableSprite player(int slot) { checkSlot(slot); return players[slot]; }
    public Camera camera(int slot) { checkSlot(slot); return cameras[slot]; }
    public void bindPlayers(AbstractPlayableSprite sonic, AbstractPlayableSprite tails) {
        if (sonic == null || tails == null || sonic == tails || sonic.isCpuControlled() || tails.isCpuControlled()
                || !CharacterKey.SONIC.equals(sonic.characterKey()) || !CharacterKey.TAILS.equals(tails.characterKey()))
            throw new IllegalArgumentException("Native competition requires distinct human Sonic P1 and Tails P2");
        players[0] = sonic; players[1] = tails;
    }
    public void bindCameras(Camera p1, Camera p2) {
        if (p1 == null || p2 == null || p1 == p2) throw new IllegalArgumentException("Two independent cameras required");
        cameras[0] = p1; cameras[1] = p2;
    }

    /** Fixed S2 product participants, shared by native entry and missing-human reconstruction. */
    public static AbstractPlayableSprite createNativeParticipant(int slot, String code) {
        checkSlot(slot);
        java.util.Objects.requireNonNull(code, "code");
        return slot == 0 ? new Sonic(code, (short) 0, (short) 0) : new Tails(code, (short) 0, (short) 0);
    }

    @Override public void prepareRestore(GameplayModeContext context, Set<String> capturedCodes) {
        if (NativeCompetitionRoster.from(context.getWorldSession()) != this)
            throw new IllegalArgumentException("Foreign native restore world");
        var sprites = context.getSpriteManager();
        boolean recreated = false;
        for (int slot = 0; slot < 2; slot++) {
            // The session owns the stable slot/code binding; a snapshot cannot select
            // a different character, CPU controller or configured campaign team.
            String code = java.util.Objects.requireNonNull(players[slot], "native participant").getCode();
            if (capturedCodes.contains(code) && sprites.getSprite(code) == null) {
                sprites.addSprite(createNativeParticipant(slot, code));
                recreated = true;
            }
        }
        if (recreated) {
            var sonic = (AbstractPlayableSprite) sprites.getSprite(players[0].getCode());
            var tails = (AbstractPlayableSprite) sprites.getSprite(players[1].getCode());
            bindPlayers(sonic, tails);
        }
        for (var player : players) {
            com.openggf.sprites.playable.PlayableSpriteInternalAccess.bindNativeSpeedOwner(
                    player, context.getWorldSession());
        }
        if (!recreated) return;
        // Same ROM-backed initializer used by native entry. Both actor resources
        // must exist before canonical sprite/auxiliary RAM and object references
        // are restored; no captured gameplay value is passed through this hook.
        var level = context.getLevelManager();
        level.refreshPlayableSpriteArt();
        for (var player : players) {
            player.setPowerUpSpawner(new DefaultPowerUpSpawner(level.getObjectManager()));
            player.updateSensors(player.getX(), player.getY());
        }
    }
    private static void checkSlot(int slot) { if (slot < 0 || slot > 1) throw new IllegalArgumentException("slot " + slot); }
    public Sonic2CompetitionResults.Wins actResult(int zoneIndex, int row) {
        if (zoneIndex < 0 || zoneIndex > 3 || row < 0 || row > 2) throw new IllegalArgumentException("ledger row");
        return ledger.get(zoneIndex * 3 + row);
    }
    public boolean completed(int zoneIndex) {
        // Chk2PZoneCompletion (s2.asm:11963-11976): ADD.W and BMI at the caller,
        // including unsigned sentinel addition wrapping before the sign test.
        return (short) (resultWord(actResult(zoneIndex, 0)) + resultWord(actResult(zoneIndex, 1))) >= 0;
    }
    private static int resultWord(Sonic2CompetitionResults.Wins wins) {
        return wins == null ? 0xFFFF : ((wins.player1() & 255) << 8) | (wins.player2() & 255);
    }
    public Sonic2CompetitionResults.Wins zoneWins(int zoneIndex) { return countRowWins(zoneIndex * 3, 3); }
    public Sonic2CompetitionResults.Wins gameWins() { return countRowWins(0, 12); }
    private Sonic2CompetitionResults.Wins countRowWins(int offset, int count) {
        int one = 0, two = 0;
        for (int i = offset; i < offset + count; i++) {
            var row = ledger.get(i);
            if (row != null && row.winner() > 0) one++;
            else if (row != null && row.winner() < 0) two++;
        }
        return new Sonic2CompetitionResults.Wins(one, two);
    }

    /** Both control press bytes are ORed; opposite directions still toggle each axis just once. */
    public void updateMenu(LogicalInputSnapshot input, boolean ready) {
        if (input == null) return;
        int presses = input.player1().pressedMask() | input.player2().pressedMask();
        if (phase == Phase.SELECT) {
            if ((presses & 3) != 0) selection ^= 2;
            if ((presses & 12) != 0) selection ^= 1;
        }
        if (!ready || (!input.player1().startPressed() && !input.player2().startPressed())) return;
        switch (phase) {
            case SELECT -> {
                if (completed(selection)) return;
                zone = selection; act = 0;
                if (zone == 3) startSpecial(4); else startAct();
            }
            case ACT_RESULTS -> {
                if (act == 0) { act = 1; startAct(); }
                else if (countRowWins(zone * 3, 2).winner() == 0) { act = 2; startSpecial(zone + 1); }
                else phase = Phase.ZONE_RESULTS;
            }
            case SPECIAL_ACT_RESULTS -> {
                if (zone != 3) phase = Phase.ZONE_RESULTS;
                else if (act == 0 || (act == 1 && countRowWins(9, 2).winner() == 0)) {
                    // TwoPlayerResultsDone_SpecialStage (s2.asm:10940-10961) clears Level_Music
                    // only for the next stage, forcing results music to restart after that stage.
                    levelMusic = 0; act++; startSpecial(specialIndex + 1);
                } else phase = Phase.SPECIAL_ZONE_RESULTS;
            }
            case ZONE_RESULTS, SPECIAL_ZONE_RESULTS -> {
                boolean all = allResultsCompleted();
                phase = all ? Phase.GAME_RESULTS : Phase.SELECT;
                if (!all && gameOver) {
                    Collections.fill(ledger, null);
                    // TwoPlayerResultsDone_ZoneOrSpecialStages (s2.asm:10907-10920)
                    // resets the life bytes only; retained options emeralds survive.
                    for (var state : progress) {
                        var bank = state.gameState();
                        bank.restoreSaveProgress(3, bank.getContinues(), bank.getCollectedChaosEmeraldIndices(),
                                bank.getCollectedSuperEmeraldIndices(), bank.isEmeraldsConverted());
                    }
                    gameOver = false;
                }
            }
            case GAME_RESULTS -> phase = Phase.FINISHED;
            default -> { }
        }
    }
    void initializeAttract(com.openggf.game.GameStateManager source, int nativeZone, int demoAct) {
        initializeEntry(source, true);
        zone = switch (nativeZone) {
            case 0 -> 0;
            case 11 -> 1;
            case 12 -> 2;
            default -> throw new IllegalArgumentException("Unknown competition zone: " + nativeZone);
        };
        act = demoAct;
        startAct();
    }

    private void startAct() {
        for (var state : progress) state.resetAct();
        firstFinisher = -1; loserTimeLeft = 0; spinComplete = false;
        teleportClock.reset();
        timeOverMask = pendingTimeOverMask = 0;
        p1Result = p2Result = null;
        phase = Phase.ACT;
    }
    private void startSpecial(int index) {
        specialIndex = index; specialSector = 0;
        specialRings = new ArrayList<>(Collections.nCopies(6, 0));
        for (var state : progress) state.setRings(0);
        phase = Phase.SPECIAL_STAGE;
    }
    /** Obj0D_Init arms this when the signpost enters native object lifetime, before any arrival. */
    public void initializeSignpost() { if (phase == Phase.ACT) loserTimeLeft = 0x3C3C; }
    /** Called once after canonical LevelState.update; never advances either bank's timer itself. */
    public void advanceActFlow() {
        advanceActFlow(null);
    }

    void advanceActFlow(AudioManager audio) {
        advanceNaturalTimeOver();
        advanceLoserCountdown(audio);
        tryActResults();
    }
    /** Canonical level timers still publish at the shared body's existing timer boundary. */
    void advanceNaturalTimeOver() {
        if (phase != Phase.ACT) return;
        if (progress[0].isTimeOver() && !timeOver(0)) {
            requestTimeOver(0);
            if (!progress[1].isTimerPaused()) requestTimeOver(1);
        }
        if (progress[1].isTimeOver() && !timeOver(1)) requestTimeOver(1);
        tryActResults();
    }
    /** loc_40FE4 (s2.asm:88079-88100): independent HUD countdown before RunObjects. */
    void advanceLoserCountdown(AudioManager audio) {
        if (phase != Phase.ACT) return;
        if (loserTimeLeft != 0 && (!progress[0].isTimerPaused() || !progress[1].isTimerPaused())) {
            int sub = (loserTimeLeft & 0xFF) - 1;
            if (sub > 0) loserTimeLeft = (loserTimeLeft & 0xFF00) | sub;
            else {
                // loc_40FE4 checks the seconds byte before decrementing it.
                if ((loserTimeLeft >>> 8) == 12 && audio != null) {
                    audio.playMusic(Sonic2Music.UNDERWATER.id);
                }
                int seconds = (loserTimeLeft >>> 8) - 1;
                if (seconds < 0) {
                    loserTimeLeft = 0;
                    if (!progress[0].isTimerPaused()) {
                        requestTimeOver(0);
                        if (!progress[1].isTimerPaused()) requestTimeOver(1);
                    } else if (!progress[1].isTimerPaused()) requestTimeOver(1);
                }
                else loserTimeLeft = (seconds << 8) | 60;
            }
        }
        tryActResults();
    }
    private void requestTimeOver(int slot) {
        progress[slot].markTimeOver();
        timeOverMask |= 1 << slot;
        pendingTimeOverMask |= 1 << slot;
    }
    /** Native actor/card owner calls this after Obj39 dismisses; timeout alone never finishes a race. */
    public void deathCardDismissed(int slot, boolean timedOut) {
        checkSlot(slot);
        if (phase != Phase.ACT) throw new IllegalStateException("No act active");
        if (timedOut) {
            timeOverMask = 0;
            publishActResults();
        } else {
            // Obj39_Check2PMode writes $FEFF for P1 game over, or $FFFE for P2.
            ledger.set(zone * 3 + act, slot == 0 ? new Sonic2CompetitionResults.Wins(254, 255)
                    : new Sonic2CompetitionResults.Wins(255, 254));
            gameOver = true;
            phase = Phase.ZONE_RESULTS;
        }
    }
    /** Obj0D_Main (s2.asm:34671-34740) reads unsigned centre-X minus signpost-X. */
    public boolean observeGoal(int slot, int centreX, int signpostX) {
        checkSlot(slot);
        if (phase != Phase.ACT || progress[slot].isTimerPaused() || ((centreX - signpostX) & 0xFFFF) >= 0x20) return false;
        progress[slot].pauseTimer();
        // Both Obj0D crossing branches restart the spin; the final arrival must finish its spin too.
        spinComplete = false;
        if (cameras[slot] != null) cameras[slot].setMinX(cameras[slot].getMaxX());
        if (firstFinisher < 0) { firstFinisher = slot; loserTimeLeft = 0x3C3C; }
        tryActResults();
        return true;
    }
    public void completeSignpostSpin() { spinComplete = true; tryActResults(); }
    private void tryActResults() {
        if (phase != Phase.ACT || timeOverMask != 0 || !spinComplete || !progress[0].isTimerPaused() || !progress[1].isTimerPaused()) return;
        publishActResults();
    }
    private void publishActResults() {
        p1Result = progress[0].metrics(); p2Result = progress[1].metrics();
        ledger.set(zone * 3 + act, Sonic2CompetitionResults.compare(p1Result, p2Result));
        phase = Phase.ACT_RESULTS;
    }
    /** Compatibility ingress for callers that resolve a sector and its presentation together. */
    public void finishSpecialSector() { recordSpecialSector(progress[0].getRings(), progress[1].getRings()); }
    public void recordSpecialSector(int p1Rings, int p2Rings) {
        archiveSpecialSector(specialSector, p1Rings, p2Rings);
        if (specialSector == 3) completeSpecialStage();
    }
    /**
     * Obj5A_VSReset runs at the hand's expiry, or immediately for the final tie.
     * Failed native hand allocation leaves earlier archive rows at their initial zero words.
     */
    public void archiveSpecialSector(int sector, int p1Rings, int p2Rings) {
        requireSpecialSector(sector);
        specialRings.set(sector * 2, p1Rings & 0xFFFF);
        specialRings.set(sector * 2 + 1, p2Rings & 0xFFFF);
        specialSector = sector + 1;
        for (var state : progress) state.setRings(0);
    }
    /** Retail Obj5A's nonfinal tie bypasses VSReset: its archive stays zero and rings carry. */
    public void tieSpecialSector(int sector) {
        requireSpecialSector(sector);
        if (sector == 2) throw new IllegalArgumentException("Final tie must archive its rings");
        specialSector = sector + 1;
    }
    private void requireSpecialSector(int sector) {
        if (phase != Phase.SPECIAL_STAGE || sector < specialSector || sector < 0 || sector > 2)
            throw new IllegalStateException("No matching competitive sector active: " + sector);
    }
    /** Publication follows RingCheckTrigger/SSClearObjs, separately from native ring archiving. */
    public void completeSpecialStage() {
        if (phase != Phase.SPECIAL_STAGE)
            throw new IllegalStateException("Competitive halfpipe is not active");
        int one = 0, two = 0;
        for (int i = 0; i < 6; i += 2) {
            int comparison = Integer.compare(specialRings.get(i), specialRings.get(i + 1));
            if (comparison > 0) one++; else if (comparison < 0) two++;
        }
        ledger.set(zone * 3 + act, new Sonic2CompetitionResults.Wins(one, two));
        phase = Phase.SPECIAL_ACT_RESULTS;
    }
    public int monitorContents(int levelFrameCounter, boolean teleportOnly) {
        int content = teleportOnly ? 8 : (levelFrameCounter & 7) + 1;
        return content == 8 && (progress[0].isTimerPaused() || progress[1].isTimerPaused()) ? 7 : content;
    }
    /** Counter ownership follows native named-life routines, not always the breaker. */
    public void awardMonitor(int breaker, int content) {
        checkSlot(breaker);
        int owner = content == 1 ? 0 : content == 2 ? 1 : breaker;
        progress[owner].brokenMonitor();
        if (content == 1 || content == 2) gameState(owner).addLife();
        else if (content == 4) {
            int lives = gameState(breaker).getLives();
            progress[breaker].awardRingMonitor();
            // Both retail super_ring paths branch to named 1-up, incrementing the monitor bank again.
            if (gameState(breaker).getLives() > lives) progress[breaker].brokenMonitor();
        }
    }
    public boolean teleport(Sonic2CompetitionHost host) {
        if (phase != Phase.ACT || progress[0].isTimerPaused() || progress[1].isTimerPaused()) return false;
        return teleportInitializedMonitor(host);
    }
    /**
     * Obj2E_Init already admitted content 8. teleport_monitor (s2.asm:26003-26011)
     * tests actor routines, not the HUD timers, when the rising icon awards it.
     * The host requires a live native world and rejects illegal/dead actor
     * routines before performing the full atomic actor/camera/scroll/stream swap.
     * A signpost can publish ACT_RESULTS earlier in this same object pass.
     */
    public boolean teleportInitializedMonitor(Sonic2CompetitionHost host) {
        if (!host.swapNativeActorWorldState()) return false;
        // process_swap_table (s2.asm:26032-26038): REV00 retains the exchanged
        // mapping frame; REV01 clears it before the next native animation/DPLC pass.
        if (revisionProfile.revision() == com.openggf.data.RetailRomRevision.S2_REV01) {
            for (var player : players) if (player != null) player.setMappingFrame(0);
        }
        teleportClock.start(0x40);
        host.freezeObjects(0x40);
        return true;
    }
    public void reset() {
        phase = Phase.SELECT; selection = zone = act = specialIndex = specialSector = 0;
        teleportClock.reset();
        firstFinisher = -1; loserTimeLeft = timeOverMask = pendingTimeOverMask = 0; spinComplete = gameOver = false;
        presentationFrame = 0;
        resultsPlcReady = false; levelMusic = 0;
        Collections.fill(ledger, null); specialRings = new ArrayList<>(Collections.nCopies(6, 0));
        for (var state : progress) state.resetSession();
        p1Result = p2Result = null;
    }
    @Override public String key() { return "sonic2-native-competition"; }
    @Override public Snapshot capture() {
        return new Snapshot(phase, selection, zone, act, firstFinisher, loserTimeLeft, spinComplete,
                specialIndex, specialSector, teleportClock.capture(), timeOverMask, pendingTimeOverMask, gameOver, presentationFrame,
                resultsPlcReady, levelMusic,
                specialRings, ledger,
                progress[0].capture(), progress[1].capture(), p1Result, p2Result);
    }
    @Override public void restore(Snapshot s) {
        phase = s.phase(); selection = s.selection(); zone = s.zone(); act = s.act();
        firstFinisher = s.firstFinisher(); loserTimeLeft = s.loserTimeLeft(); spinComplete = s.spinComplete();
        specialIndex = s.specialIndex(); specialSector = s.specialSector(); teleportClock.restore(s.teleport());
        timeOverMask = s.timeOverMask(); pendingTimeOverMask = s.pendingTimeOverMask(); gameOver = s.gameOver();
        presentationFrame = s.presentationFrame();
        resultsPlcReady = s.resultsPlcReady(); levelMusic = s.levelMusic();
        specialRings = new ArrayList<>(s.specialRings()); ledger.clear(); ledger.addAll(s.ledger());
        progress[0].restore(s.player1()); progress[1].restore(s.player2()); p1Result = s.p1Result(); p2Result = s.p2Result();
    }
    @Override public void resetForMissingSnapshot() { reset(); }
}
