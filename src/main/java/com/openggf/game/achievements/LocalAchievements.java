package com.openggf.game.achievements;

import com.openggf.game.GameId;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.level.Level;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * One book for this player installation, outside the rewind graph. Only a live
 * campaign tick can award anything. No save data is consulted to reconstruct a win.
 */
public final class LocalAchievements implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(LocalAchievements.class.getName());
    private final EnumMap<GameId, EnumSet<Achievement>> earned = new EnumMap<>(GameId.class);
    private final AchievementFile file;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "local-achievements");
        thread.setDaemon(true);
        return thread;
    });
    private volatile boolean unsaved;
    private final ArrayDeque<Achievement> notices = new ArrayDeque<>();
    private int noticeFrames;
    private WeakReference<Level> visit = new WeakReference<>(null);
    private boolean assisted;
    private boolean atGoal;
    private GameId latestGame;

    public LocalAchievements(Path directory) {
        file = new AchievementFile(directory);
        try {
            var keys = file.read();
            for (GameId game : GameId.values()) {
                if (game == GameId.STANDALONE) continue;
                for (Achievement goal : Achievement.values()) {
                    if (keys.contains(AchievementFile.key(game, goal))) unlocked(game).add(goal);
                }
            }
        } catch (IOException | SecurityException failure) {
            failed(failure);
        }
    }

    private void failed(Exception failure) {
        unsaved = true;
        LOG.warning("Local achievements are only available for this session. " + failure.getMessage());
    }

    private EnumSet<Achievement> unlocked(GameId game) {
        return earned.computeIfAbsent(game, ignored -> EnumSet.noneOf(Achievement.class));
    }

    public boolean earned(GameId game, Achievement goal) { return unlocked(game).contains(goal); }
    public int count(GameId game) { return unlocked(game).size(); }
    public boolean unsaved() { return unsaved; }
    public GameId latestGame() { return latestGame; }

    /** Observe the native player after a real level step. An editor or debug visit stays ineligible
     * even if the player puts the debug cursor away before collecting a reward. */
    public void playedFrame(GameplayModeContext session, boolean toolsActive) {
        if (session == null || session.getRunZone() >= 0 || session.hasResumeStash()) {
            clearNotices();
            return;
        }
        var world = session.getWorldSession();
        Level level = world.getCurrentLevel();
        if (level == null) return;
        var game = world.getGameModule().getGameId();
        if (game == GameId.STANDALONE) return;
        var player = session.getSpriteManager().getMainPlayable();
        if (player == null) return;
        var state = session.getGameStateManager();
        // Some campaigns report a signpost or capsule. Others expose the active results sequence.
        boolean finished = state.isActCompletionSignalActive() || state.isEndOfLevelActive();
        if (visit.get() != level) {
            visit = new WeakReference<>(level);
            assisted = false;
            atGoal = finished;
            clearNotices();
        }
        assisted |= toolsActive || player.isDebugMode();
        if (assisted || player.getDead() || player.isCpuControlled()) {
            clearNotices();
            return;
        }
        latestGame = game;
        if (noticeFrames > 0 && --noticeFrames == 0) {
            notices.removeFirst();
            if (!notices.isEmpty()) noticeFrames = NOTICE_FRAMES;
        }
        var before = count(game);
        if (player.hasShield()) award(game, Achievement.SHIELD);
        if (player.hasSpeedShoes()) award(game, Achievement.SHOES);
        int rings = player.getRingCount();
        if (rings >= 100) award(game, Achievement.HUNDRED);
        if (finished && !atGoal) {
            award(game, Achievement.FINISH);
            if (rings >= 50) award(game, Achievement.BANK);
        }
        atGoal = finished;
        if (count(game) != before) save();
    }

    private static final int NOTICE_FRAMES = 150;

    private void award(GameId game, Achievement goal) {
        if (unlocked(game).add(goal)) {
            if (notices.isEmpty()) noticeFrames = NOTICE_FRAMES;
            notices.addLast(goal);
        }
    }

    private void clearNotices() {
        notices.clear();
        noticeFrames = 0;
    }

    public Achievement noticeFor(Level level) {
        return level != null && visit.get() == level ? notices.peekFirst() : null;
    }

    private void save() {
        var keys = new HashSet<String>();
        earned.forEach((game, goals) -> goals.forEach(goal -> keys.add(AchievementFile.key(game, goal))));
        writer.execute(() -> {
            try {
                file.save(keys);
                unsaved = false;
            } catch (IOException | SecurityException failure) {
                failed(failure);
            }
        });
    }

    @Override public void close() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(2, TimeUnit.SECONDS)) LOG.warning("Still saving local achievements");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
