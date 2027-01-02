package com.openggf.sprites.managers;

import com.openggf.game.rewind.snapshot.SpriteManagerSnapshot;
import com.openggf.sprites.Sprite;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.sprites.playable.SidekickCpuController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Heroes mode's controlled-leader authority, owned by {@link SpriteManager}.
 *
 * <p>Engine feature, not ROM behaviour: no shipped game hands Player 1's role to another body.
 * Bodies keep their sprite codes (which stay rewind, art and scripted-input identities); only the
 * role moves. While {@link #leader()} is {@code null} the roster's built-in main leads and every
 * lookup behaves exactly as without Heroes mode.
 *
 * <p>The team order is the configured team: the built-in main, then the permanent sidekicks by
 * their {@code _pN} chain slot. A leader's followers are that order rotated to start after the
 * leader, so the chain is a pure function of who leads.
 */
final class TeamLeaderRoles {
    private static final Pattern CHAIN_SLOT = Pattern.compile("_p(\\d+)$");

    private final SpriteManager manager;
    /** The switched leader; {@code null} while the built-in main leads. */
    private AbstractPlayableSprite leader;
    /** Controllers detached from bodies that currently lead, kept for when they follow again. */
    private final Map<AbstractPlayableSprite, SidekickCpuController> parked = new IdentityHashMap<>();
    private int pendingDirection;
    private int pendingFrames;

    TeamLeaderRoles(SpriteManager manager) {
        this.manager = Objects.requireNonNull(manager, "manager");
    }

    void clear() {
        leader = null;
        parked.clear();
        pendingDirection = 0;
        pendingFrames = 0;
    }

    /** The registered, human switched leader, else {@code null}. */
    AbstractPlayableSprite leader() {
        AbstractPlayableSprite current = leader;
        return current != null && manager.getSprite(current.getCode()) == current
                && !current.isCpuControlled() ? current : null;
    }

    int pendingDirection() { return pendingDirection; }

    int pendingFrames() { return pendingFrames; }

    void setPending(int direction, int frames) {
        pendingDirection = Integer.signum(direction);
        pendingFrames = pendingDirection == 0 ? 0 : Math.max(0, frames);
    }

    /** The configured team in cycle order: built-in main first, then permanent sidekicks by chain slot. */
    List<AbstractPlayableSprite> teamOrder(AbstractPlayableSprite builtInMain) {
        List<AbstractPlayableSprite> members = new ArrayList<>();
        for (Sprite sprite : manager.getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite playable && playable != builtInMain
                    && !manager.isTemporarySidekick(playable)) {
                members.add(playable);
            }
        }
        members.sort(Comparator.comparingInt(TeamLeaderRoles::chainSlot));
        if (builtInMain != null) members.addFirst(builtInMain);
        return members;
    }

    private static int chainSlot(AbstractPlayableSprite body) {
        Matcher matcher = CHAIN_SLOT.matcher(body.getCode());
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : Integer.MAX_VALUE;
    }

    /** Followers of {@code newLeader}: the team order rotated after it, then any temporary followers. */
    List<AbstractPlayableSprite> followersFor(AbstractPlayableSprite newLeader, List<AbstractPlayableSprite> order) {
        int index = order.indexOf(newLeader);
        List<AbstractPlayableSprite> followers = new ArrayList<>();
        for (int i = 1; i < order.size(); i++) followers.add(order.get((index + i) % order.size()));
        for (AbstractPlayableSprite sidekick : manager.getRegisteredSidekicks()) {
            if (!followers.contains(sidekick) && sidekick != newLeader) followers.add(sidekick);
        }
        return followers;
    }

    /**
     * Moves the leader role to {@code newLeader}: detaches its CPU controller (parked for later),
     * gives the old leader a follower controller entering NORMAL follow, rewires the chain and
     * rebuilds the manager's follower list.
     */
    void commit(AbstractPlayableSprite oldLeader, AbstractPlayableSprite newLeader,
                AbstractPlayableSprite builtInMain) {
        if (oldLeader == newLeader || oldLeader.isCpuControlled() || !newLeader.isCpuControlled()) {
            throw new IllegalStateException("A switch needs a human leader and a CPU follower");
        }
        List<AbstractPlayableSprite> followers = followersFor(newLeader, teamOrder(builtInMain));
        SidekickCpuController detached = PlayableSpriteInternalAccess.detachLeaderController(newLeader);
        if (detached != null) parked.put(newLeader, detached);
        PlayableSpriteInternalAccess.attachFollowerController(oldLeader, parked.remove(oldLeader),
                newLeader, followers.size());
        rewireChain(newLeader, followers);
        apply(newLeader == builtInMain ? null : newLeader, newLeader, followers);
    }

    /** The human party has its own stable seat order and no follower controllers to park. */
    void commitHuman(AbstractPlayableSprite next, AbstractPlayableSprite builtInMain) {
        if (next.isCpuControlled() || manager.getSprite(next.getCode()) != next) {
            throw new IllegalStateException("Expected a bound human leader");
        }
        leader = next == builtInMain ? null : next;
    }

    private static void rewireChain(AbstractPlayableSprite head, List<AbstractPlayableSprite> followers) {
        AbstractPlayableSprite previous = head;
        for (AbstractPlayableSprite follower : followers) {
            SidekickCpuController controller = follower.getCpuController();
            if (controller != null) {
                controller.setLeader(previous);
                controller.setSidekickCount(followers.size());
            }
            previous = follower;
        }
    }

    private void apply(AbstractPlayableSprite newLeader, AbstractPlayableSprite head,
                       List<AbstractPlayableSprite> followers) {
        manager.rebuildFollowerList(followers);
        leader = newLeader;
        rebindDustSlots(head, followers);
    }

    /**
     * The fixed dust objects are role slots (S2 {@code Obj08_Init}, s2.asm:42725-42737, picks
     * the parent by slot: P1's dust, then P2's). The leader takes the lowest fixed slot, the
     * first follower the next; bodies with no fixed dust object keep none.
     */
    private static void rebindDustSlots(AbstractPlayableSprite head, List<AbstractPlayableSprite> followers) {
        List<AbstractPlayableSprite> bodies = new ArrayList<>(followers.size() + 1);
        bodies.add(head);
        bodies.addAll(followers);
        List<Integer> slots = new ArrayList<>();
        for (AbstractPlayableSprite body : bodies) {
            SpindashDustController dust = body.getSpindashDustController();
            if (dust != null && dust.fixedSlotIndex() >= 0) slots.add(dust.fixedSlotIndex());
        }
        if (slots.isEmpty()) return;
        slots.sort(null);
        int next = 0;
        for (AbstractPlayableSprite body : bodies) {
            SpindashDustController dust = body.getSpindashDustController();
            if (dust != null) dust.rebindFixedSlotIndex(next < slots.size() ? slots.get(next++) : -1);
        }
    }

    SpriteManagerSnapshot.TeamRoles capture() {
        List<String> followers = new ArrayList<>();
        for (AbstractPlayableSprite follower : manager.getRegisteredSidekicks()) followers.add(follower.getCode());
        List<String> controllers = new ArrayList<>();
        for (Sprite sprite : manager.getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite playable && playable.getCpuController() != null) {
                controllers.add(playable.getCode());
            }
        }
        AbstractPlayableSprite current = leader();
        return new SpriteManagerSnapshot.TeamRoles(current == null ? null : current.getCode(),
                followers.toArray(String[]::new), controllers.toArray(String[]::new),
                pendingDirection, pendingFrames);
    }

    /**
     * Re-applies captured roles before per-body state restore. Applies the structure only when
     * the captured leader differs from the live one, so a roster that never switched restores
     * exactly as before. Returns the leader the camera should follow when roles changed.
     */
    AbstractPlayableSprite restore(SpriteManagerSnapshot.TeamRoles roles, AbstractPlayableSprite builtInMain) {
        if (roles == null) return null;
        pendingDirection = roles.pendingDirection();
        pendingFrames = roles.pendingFrames();
        AbstractPlayableSprite current = leader();
        String currentCode = current == null ? null : current.getCode();
        if (Objects.equals(currentCode, roles.leaderCode())) return null;
        AbstractPlayableSprite target = roles.leaderCode() == null ? builtInMain
                : manager.getSprite(roles.leaderCode()) instanceof AbstractPlayableSprite body ? body : null;
        if (target == null) return null;
        if (manager.coop != null) {
            commitHuman(target, manager.coop.members().getFirst());
            return target;
        }
        List<String> owners = Arrays.asList(roles.controllerCodes());
        for (Sprite sprite : new ArrayList<>(manager.getAllSprites())) {
            if (!(sprite instanceof AbstractPlayableSprite body)) continue;
            boolean wants = owners.contains(body.getCode());
            SidekickCpuController attached = body.getCpuController();
            if (wants && attached == null) {
                PlayableSpriteInternalAccess.reattachController(body, parked.remove(body), target);
            } else if (!wants && attached != null && !manager.isTemporarySidekick(body)) {
                parked.put(body, PlayableSpriteInternalAccess.detachLeaderController(body));
            }
        }
        List<AbstractPlayableSprite> followers = new ArrayList<>();
        for (String code : roles.followerCodes()) {
            if (manager.getSprite(code) instanceof AbstractPlayableSprite body && body != target) followers.add(body);
        }
        rewireChain(target, followers);
        apply(target == builtInMain ? null : target, target, followers);
        return target;
    }
}
