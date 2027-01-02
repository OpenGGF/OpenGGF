package com.openggf.level.objects.creation;

import com.openggf.game.PlayableEntity;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.CreationSoundPort.Moment;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.audio.GameMusic;
import com.openggf.audio.GameSound;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.AbstractLevel;
import com.openggf.level.objects.*;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationBehaviour.*;
import com.openggf.level.objects.creation.CreationDefinition.Role;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.List;
import com.openggf.physics.ObjectTerrainUtils;
import static com.openggf.level.objects.creation.CreationBehaviour.Option.*;

/** Authored sprite. All mutable simulation state is scalar for automatic subclass rewind capture. */
public final class CreationInstance extends AbstractObjectInstance implements SpawnRewindRecreatable,
        SolidObjectProvider, SolidObjectListener, TouchResponseProvider, TouchResponseListener,
        TouchResponseAttackable, PoweredScreenAttackable, ObjectVisualFacing.Source {
    private final String id;
    // Positions and vertical velocity use 1/256 pixels. Timers count executed updates.
    private int x, y, vy, age, direction, fall, wounds, flash, action, defeat, talk;
    private int animationAge, step, role, previousButtons;
    private boolean reverse, powered, sidekickKill, hopInPlace;

    public CreationInstance(ObjectSpawn spawn) {
        super(spawn, "Creation");
        id = ((AuthoredObjectProperties.Creation) spawn.authoredProperties()).creationId();
        x = spawn.x() << 8;
        y = spawn.y() << 8;
        direction = (spawn.renderFlags() & 1) == 0 ? 1 : -1;
    }

    private int vx, timer, windup, origin, family, life, lastPress, burst, homeX, homeY, homeDrift, apart;
    private boolean shot, ball, bounce, hidden, started, fighting, given, generated, returned;
    // A volley child owns the launch form and the floor it saw at launch, even if the boss vanishes.
    private int volley, volleyIndex, launchY, surface;
    private boolean miniature, leftForm;
    /** What the last update moved, and for a walker on a block: the block's slot plus one, and how far blocks have carried it from home. */
    private int movedX, movedY, riding, drift;
    private CreationProgress progress() { return CreationProgress.get(services().objectManager()); }
    private int tick() { return services().objectManager().getFrameCounter(); }

    private boolean overlaps(PlayableEntity p) {
        return p != null && !p.getDead()
                && Math.abs(getCollisionX()-p.getCentreX()) <= touchWidth()+p.getXRadius()
                && Math.abs(getCollisionY()-p.getCentreY()) <= touchHeight()+p.getYRadius();
    }

    private boolean button() { return !shot && behaviour() instanceof Scenery s && s.actions().get(DEVICE)==1; }
    private void press(Actions a) {
        if (lastPress==0 && !(a.get(MODE)==1 && progress().spent().contains(spawn))) {
            var next = progress().activate(a.get(COLOR),tick(),a.get(MODE),60*a.get(SECONDS));
            (a.get(MODE)==1 ? next.complete(spawn,false,false) : next).install(services().objectManager());
            action = 15;
            sound(SOUND);
        }
        lastPress = 3;
    }

    private StreamedMusicPort.SfxRef clip(Moment moment) {
        return AudioManagerInternalAccess.creationSound(services().audioManager(), id, moment);
    }

    private boolean hasDefeatSound() {
        return behaviour().actions().has(BEATEN_SOUND) || clip(Moment.DEFEAT) != null;
    }

    /** A moment that can be heard: what the creator chose for it, or its usual sound. */
    private void sound(Option moment) {
        var recording = clip(moment == BEATEN_SOUND ? Moment.DEFEAT : Moment.ACTION);
        if (recording != null) {
            services().playSfx(recording);
            return;
        }
        var sounds = services().gameModule().getGameService(CreationSounds.class);
        int effect = sounds==null ? -1 : sounds.effect(behaviour(),moment);
        if (effect>=0) services().playSfx(effect);
    }

    private boolean allowsAction(int rings, int enemies) {
        return behaviour().actions().get(EFFECT)!=8
                || com.openggf.level.AuthoredRules.tryGoal(services(),rings,enemies);
    }

    private void complete(PlayableEntity player) {
        if (given || progress().spent().contains(spawn)) return;
        given = true;
        var a = behaviour().actions();
        var next = progress().complete(spawn, behaviour() instanceof Pickup && a.has(KEY), behaviour() instanceof Enemy);
        if (a.get(EFFECT)==7) next = next.activate(a.get(COLOR),tick(),0,0);
        next.install(services().objectManager());
        switch (a.get(EFFECT)) {
            case 1,2,3,4,5 -> reward(player,new Pickup(Reward.values()[a.get(EFFECT)-1],10),true);
            case 6 -> emit(a.result(),false,0,0);
            case 8 -> next.requestFinish(true).install(services().objectManager());
            default -> { }
        }
    }

    /** Whose children these are. Slots are reused, so a sprite without a placement draws a number of its own. */
    private int family() {
        if (spawn.layoutIndex() >= 0) return spawn.layoutIndex()+1;
        if (family == 0) {
            var next = progress().nextFamily();
            next.install(services().objectManager());
            family = -next.families();
        }
        return family;
    }

    /** Leaves a sprite or sends one out; false when there are enough of them already. */
    private boolean emit(String target, boolean projectile, int dx, int dy) {
        return emit(target, projectile, dx, dy, 0, 0);
    }

    private boolean emit(String target, boolean projectile, int dx, int dy, int pattern, int index) {
        var manager = services().objectManager();
        if (!manager.hasFreeDynamicSlot()) return false;
        int source = family(), count = 0, total = 0;
        var a = behaviour().actions();
        for (var object : manager.getActiveObjects()) {
            if (object instanceof CreationInstance child && child.generated && !child.isDestroyed()) {
                if (++total >= 32) return false;
                if (child.origin==source && ++count >= a.get(LIMIT)) return false;
            }
        }
        var picture = projectile && target.isEmpty() ? sprite()
                : com.openggf.level.LevelCreations.find(services().currentLevel(),target);
        if (picture == null) return false;
        // A sprite can bob, hop or fall past the coordinates a native placement can hold.
        // What it leaves behind has to stand inside them; what flies starts where it was thrown.
        int atX = getX(), atY = getY();
        int nearX = Math.clamp(atX,0,0x10000-picture.width()/2), nearY = Math.clamp(atY,0,0x1000-picture.height()/2);
        var placement = new ObjectSpawn(nearX,nearY,0,0,dx<0 ? 1 : 0,false,nearY,-1,
                "openggf","openggf:creation",new AuthoredObjectProperties.Creation(
                        picture.width(),picture.height(),picture.id()));
        spawnFreeChild(() -> {
            var child = new CreationInstance(placement);
            child.generated = true;
            child.origin = source;
            child.shot = projectile;
            child.ball = projectile && target.isEmpty() && pattern == 0;
            if (pattern != 0) {
                child.volley = pattern;
                child.volleyIndex = index;
                child.miniature = target.isEmpty();
                child.leftForm = leftForm;
                child.launchY = atY;
                child.surface = surface;
            }
            child.bounce = a.has(BOUNCE);
            child.started = projectile && a.get(ATTACK)==3;
            child.vx = dx;
            child.vy = dy;
            if (projectile || dx!=0 || dy!=0) {
                child.x = atX << 8;
                child.y = atY << 8;
            }
            return child;
        });
        return true;
    }

    private void volleyTravel() {
        x += vx;
        int drop = SwoopVolley.drop(volley, volleyIndex, ++life, surface);
        y = (launchY + drop) << 8;
        // The diving path deliberately passes through ground. Submerged shots cannot hurt a player.
        if (SwoopVolley.finished(volley, life, drop, surface) || !isOnScreen(64))
            ObjectLifetimeOps.expireDynamic(this);
    }

    private void travel() {
        int fromX = getCollisionX(), fromY = getCollisionY();
        x += vx;
        y += vy;
        if (shot) {
            var blocks = blocks();
            switch (blocks.hit(this, fromX, fromY)) {
                case SIDE -> {
                    if (!bounce) ObjectLifetimeOps.expireDynamic(this);
                    x -= vx;
                    vx = -vx;
                }
                case UNDER -> {
                    if (!bounce) ObjectLifetimeOps.expireDynamic(this);
                    y -= vy;
                    vy = Math.abs(vy);
                }
                case TOP -> {
                    if (!bounce) ObjectLifetimeOps.expireDynamic(this);
                    y += (blocks.ground.top() - bottom()) << 8;
                    vy = BOUNCE_SPEED;
                    started = true;
                }
                case NOTHING -> { }
            }
            var level = services().levelManager();
            if (vx!=0) {
                var wall = vx>0 ? ObjectTerrainUtils.checkRightWallDist(level,getX()+touchWidth(),getY())
                        : ObjectTerrainUtils.checkLeftWallDist(level,getX()-touchWidth(),getY());
                if (wall.foundSurface() && wall.distance()<=0) {
                    if (!bounce) ObjectLifetimeOps.expireDynamic(this);
                    x -= vx;
                    vx = -vx;
                }
            }
            if (vy<0) {
                var ceiling = ObjectTerrainUtils.checkObjectCeiling(level,getX(),getY(),touchHeight(),null);
                if (ceiling.foundSurface() && ceiling.distance()<=0) {
                    if (!bounce) ObjectLifetimeOps.expireDynamic(this);
                    y -= vy;
                    vy = -vy;
                }
            }
            if (started) vy = Math.min(0x600,vy+32);
            var floor = services().floorSurface(getX(),getY()+touchHeight(),TerrainSurface.Layer.FOREGROUND,TerrainSurface.Path.PRIMARY);
            if (floor.foundSurface() && floor.distance()<=0 && vy>=0) {
                if (!bounce) ObjectLifetimeOps.expireDynamic(this);
                else {
                    y += floor.distance()<<8;
                    vy = BOUNCE_SPEED;
                    started = true;
                }
            }
        }
        if (++life>=360 || !isOnScreen(64)) ObjectLifetimeOps.expireDynamic(this);
    }

    private static final int BOUNCE_SPEED = -0x380;

    private void attack(Enemy e, PlayableEntity player, boolean fast) {
        var a = e.actions();
        if (player==null || player.getDead()) return;
        int dx = player.getCentreX()-getX(), dy = player.getCentreY()-getY();
        if (!fighting && a.has(BOSS) && Math.abs(dx)<144 && Math.abs(dy)<112 && isOnScreenX()
                && (a.get(EFFECT)!=8 || com.openggf.level.AuthoredRules.goalMet(services(),0,1))) {
            fighting = true;
            homeX = x;
            homeY = y;
            homeDrift = drift;
            CreationArena.enter(services());
        }
        // The screen is locked sideways only. A player who left the fight up or down is let go,
        // and meets the same wounded boss again on coming back.
        apart = fighting && Math.abs(dy)>services().camera().getHeight()+112 ? apart+1 : 0;
        if (apart>180) suspendFight();
        if (SwoopVolley.enabled(e)) return;
        if (!a.has(ATTACK) || Math.abs(dx)>224 || Math.abs(dy)>144 || !isOnScreen(16)) return;
        if (windup==0) {
            timer += fast ? 2 : 1;
            if (timer>=a.get(SECONDS)*60) {
                windup = 9;
                action = 18;
                timer = 0;
            }
        } else if (--windup==0) {
            sound(SOUND);
            double angle = switch (a.get(ATTACK)) {
                case 2 -> StrictMath.atan2(dy,dx);
                case 3 -> direction>0 ? -Math.PI/3 : -2*Math.PI/3;
                default -> direction>0 ? 0 : Math.PI;
            };
            int n = a.get(ATTACK)==4 ? a.get(LIMIT) : 1;
            int speed = a.get(ATTACK)==3 ? 0x500 : 0x280;
            for (int i=0; i<n; i++,angle+=2*Math.PI/n)
                emit(a.target(),true,(int)(StrictMath.cos(angle)*speed),(int)(StrictMath.sin(angle)*speed));
        }
    }

    private void swoop(Enemy enemy) {
        if (!fighting) {
            timer = 0;
            started = false;
            return;
        }
        var a = enemy.actions();
        var phase = SwoopVolley.at(enemy, timer);
        leftForm = phase.left();
        direction = phase.facing();
        int centre = (arenaLeft() + arenaRight()) / 2;
        int margin = Math.max(0, getOnScreenHalfWidth() - 16) << 8;
        int span = Math.min(enemy.range() << 8, Math.max(0, arenaRight() - centre - margin));
        int end = centre + (leftForm ? -span : span);
        int start = leftForm && !started ? homeX : 2 * centre - end;
        x = start + (int) StrictMath.round((end - start) * phase.progress());
        y = homeY + (int) StrictMath.round(phase.descent(a, !started) * 256);
        if (phase.waitTicks() >= 0) started = true;
        int pattern = phase.pattern(a);
        int index = phase.launch(a);
        if (index >= 0 && pattern != SwoopVolley.REST) {
            if (index == 0) surface = floorBelow();
            int speed = SwoopVolley.shotSpeed(pattern);
            if (emit(a.target(), true, direction * speed, 0, pattern, index)) sound(SOUND);
        }
        if (++timer == phase.cycle()) timer = 0;
    }

    private int floorBelow() {
        var solid = blocks();
        for (int down = 0; down <= 144; down += 8) {
            int distance = floor(solid, getX(), getY() + down, 8);
            if (distance != CreationBlocks.NONE) return Math.max(8, down + distance);
        }
        return 72;
    }

    private void puff() {
        if (!services().objectManager().hasFreeDynamicSlot()) return;
        var sounds = services().gameModule().getGameService(CreationSounds.class);
        // A sound of the creator's own was heard once as the boss was beaten.
        int explosion = sounds==null || hasDefeatSound() ? -1 : sounds.id(CreationSound.BOOM);
        int atX = getX() + (fighting ? (burst*13%41)-20 : 0);
        int atY = getY() + (fighting ? (burst*17%33)-16 : 0);
        if (fighting && sounds!=null && services().renderManager().getBossExplosionRenderer()!=null)
            spawnFreeChild(() -> new com.openggf.level.objects.boss.BossExplosionObjectInstance(atX,atY,explosion));
        else spawnFreeChild(() -> new ExplosionObjectInstance(0,atX,atY,services().renderManager(),
                fighting ? explosion : -1));
    }

    private void suspendFight() {
        if (fighting && SwoopVolley.enabled(behaviour())) {
            // Re-enter at the placement height. Otherwise each exit at a low perch
            // would add the same descent to the next fight.
            x = homeX;
            y = homeY;
            timer = 0;
            started = false;
        }
        releaseArena();
    }

    private void releaseArena() {
        if (!fighting) return;
        fighting = false;
        apart = 0;
        CreationArena.release(services());
    }

    boolean holdsArena() { return fighting && !isDestroyed(); }
    /** The camera is locked on this fight. Unloading the boss would leave nobody to win against. */
    @Override public boolean isPersistent() { return fighting || super.isPersistent(); }

    public boolean givesLight() { return !shot && !hidden && behaviour() instanceof Scenery s && s.actions().has(LIGHT); }
    public int hitsLeft() { return fighting && behaviour() instanceof Enemy e ? e.hits()-wounds : 0; }
    public int keysNeeded() { return shot || behaviour()==null ? 0 : behaviour().actions().get(KEYS); }

    /** {@code heard} is false for something collected that has a sound of its own; music that lasts plays anyway. */
    private void reward(PlayableEntity player, Pickup p, boolean heard) {
        if (player instanceof AbstractPlayableSprite nativePlayer) {
            switch (p.reward()) {
                case RINGS -> {
                    if (!com.openggf.game.mutators.LevelMutatorPolicyAccess.ringsAllowed(services())) return;
                    nativePlayer.addRings(p.amount());
                    if (heard) services().playSfx(GameSound.RING);
                }
                case EXTRA_LIFE -> {
                    services().gameState().addLife();
                    if (heard) services().playMusic(GameMusic.EXTRA_LIFE);
                }
                case SHIELD -> {
                    if (!player.isSuperSonic()) {
                        nativePlayer.giveShield();
                        var sounds = services().gameModule().getGameService(CreationSounds.class);
                        if (heard && sounds != null) services().playSfx(sounds.shield());
                    }
                }
                case SPEED_SHOES -> {
                    nativePlayer.giveSpeedShoes();
                    var profile = services().audioManager().getAudioProfile();
                    if (profile != null) services().playMusic(profile.getSpeedShoesOnCommandId());
                }
                case INVINCIBILITY -> {
                    var primary = services().playerQuery().mainPlayerOrNull();
                    if (!player.isSuperSonic() && (primary == null || !primary.isSuperSonic())) {
                        nativePlayer.giveInvincibility();
                        var state = services().gameState();
                        var drowning = nativePlayer.getDrowningController();
                        if ((state == null || state.getCurrentBossId() == 0) && progress().arena() == null
                                && (drowning == null || drowning.getRemainingAir() > 12))
                            services().playMusic(GameMusic.INVINCIBILITY);
                    }
                }
            }
        }
    }

    private CreationDefinition sprite() {
        var services = tryServices();
        return services != null ? com.openggf.level.LevelCreations.find(services.currentLevel(),id) : null;
    }

    private CreationBehaviour behaviour() {
        var sprite = sprite();
        return sprite == null ? null : sprite.behaviour();
    }

    @Override public boolean requiresRenderFlagForTouch() { return false; }
    @Override public int getX() { return x >> 8; }
    @Override public int getY() { return y >> 8; }
    private boolean verticalFlip() { return (spawn.renderFlags() & 2) != 0; }
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        return direction < 0 ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }
    @Override public boolean isHighPriority() { return behaviour() instanceof Scenery s && s.inFront(); }
    /** The player draws in bucket 2: front scenery goes over them, everything else behind. */
    @Override public int getPriorityBucket() {
        if (shot) return RenderPriority.bucket(3);
        return RenderPriority.bucket(behaviour() instanceof Scenery s ? s.inFront() ? 1 : 5 : 4);
    }
    @Override public int getOnScreenHalfWidth() {
        var sprite = sprite();
        return sprite == null ? spawn.authoredProperties().width() / 2 : (scaled(sprite.width()) + 1) / 2;
    }
    @Override public int getOnScreenHalfHeight() {
        var sprite = sprite();
        return sprite == null ? spawn.authoredProperties().height() / 2 : (scaled(sprite.height()) + 1) / 2;
    }
    public int touchWidth() { return ball ? 4 : (scaled(sprite().hitbox().width()) + 1) / 2; }
    public int touchHeight() { return ball ? 4 : (scaled(sprite().hitbox().height()) + 1) / 2; }
    private int scaled(int pixels) {
        if (!miniature || pixels == 0) return pixels;
        return Integer.signum(pixels) * Math.max(1, Math.round(Math.abs(pixels) * SwoopVolley.scale(sprite())));
    }
    private boolean flipX(CreationDefinition s) {
        // The touch area and the drawing must turn together, including an off-centre nose.
        boolean reversePose = miniature
                ? leftForm && SwoopVolley.reverse(s, s.animation(Role.IDLE).steps().size() - 1)
                : !shot && role == Role.IDLE.ordinal() && SwoopVolley.enabled(s.behaviour()) && SwoopVolley.reverse(s, step);
        return (direction < 0) != reversePose;
    }
    private int offsetX() {
        if (ball) return 0;
        var s = sprite();
        int offset = scaled(s.hitbox().x() + s.hitbox().width()/2 - s.width()/2);
        return flipX(s) ? -offset : offset;
    }
    private int offsetY() {
        var s = sprite();
        return ball ? 0 : (verticalFlip() ? -1 : 1) * scaled(s.hitbox().y() + s.hitbox().height()/2 - s.height()/2);
    }
    @Override public int getCollisionX() { return getX() + offsetX(); }
    @Override public int getCollisionY() { return getY() + offsetY(); }
    @Override public int getPreUpdateCollisionX() { return getPreUpdateX() + offsetX(); }
    @Override public int getPreUpdateCollisionY() { return getPreUpdateY() + offsetY(); }
    @Override public boolean isSolidFor(PlayableEntity player) { return solid(); }
    private boolean solid() {
        return !shot && !hidden && (behaviour() instanceof Solid || behaviour() instanceof Platform
                || button() && behaviour().actions().get(TRIGGER)!=1);
    }
    // What other sprites of the level find when they come to this one; see CreationBlocks.
    boolean solidNow() { return solid() && !isDestroyed(); }
    int top() { return getCollisionY() - touchHeight(); }
    int bottom() { return getCollisionY() + touchHeight(); }
    int earlierX() { return getCollisionX() - (movedX >> 8); }
    int earlierY() { return getCollisionY() - (movedY >> 8); }
    private CreationBlocks blocks() { return CreationBlocks.around(this, services().objectManager().getActiveObjects()); }
    @Override public boolean isTopSolidOnly() {
        return behaviour() instanceof Solid s && s.topOnly() || behaviour() instanceof Platform p && p.topOnly();
    }
    @Override public SolidObjectParams getSolidParams() {
        if (sprite() == null) return SolidObjectParams.of(0, 0, 0);
        // Full-solid side entry includes the player's eleven-pixel allowance.
        return SolidObjectParams.of(touchWidth() + (isTopSolidOnly() ? 0 : 11),
                touchHeight(), touchHeight(), offsetX(), offsetY());
    }
    @Override public void onSolidContact(PlayableEntity player, SolidContact contact, int frame) {
        if (contact.standing()) started = true;
        if (button() && (behaviour().actions().get(TRIGGER)==0 ? contact.standing() : contact.touchBottom()))
            press(behaviour().actions());
        if (contact.standing() && fall == 0 && behaviour() instanceof Platform p && p.falls()) fall = 1;
    }

    @Override public int getCollisionFlags() {
        if (hidden || flash > 0 || defeat > 0 || isDestroyed()) return 0;
        if (volley == SwoopVolley.LEAP && getY() >= launchY + surface) return 0;
        if (shot) return 0x81;
        return switch (behaviour()) {
            case Hazard ignored -> 0x81;
            case Enemy ignored -> 1;
            case Pickup ignored -> 0x41;
            case Spring ignored -> 0x41;
            case null, default -> 0;
        };
    }
    @Override public int getCollisionProperty() {
        return behaviour() instanceof Enemy e ? Math.max(0, e.hits() - wounds - 1) : 0;
    }
    @Override public void onTouchResponse(PlayableEntity player, TouchResponseResult result, int frame) {
        if (shot || hidden || isDestroyed() || player.getDead()) return;
        if (behaviour() instanceof Pickup p && player instanceof AbstractPlayableSprite nativePlayer) {
            int rings = p.reward()==Reward.RINGS && com.openggf.game.mutators.LevelMutatorPolicyAccess.ringsAllowed(services())
                    ? p.amount() : 0;
            if (!allowsAction(rings,0)) return;
            boolean usual = !p.actions().has(SOUND) && clip(Moment.ACTION) == null;
            if (!usual) sound(SOUND);
            reward(player,p,usual);
            complete(player);
            ObjectLifetimeOps.destroyLatched(this);
        } else if (behaviour() instanceof Spring spring) {
            int dx = direction * switch (spring.direction()) {
                case UP_LEFT, LEFT -> -1;
                case UP_RIGHT, RIGHT -> 1;
                default -> 0;
            };
            int dy = (verticalFlip() ? -1 : 1) * switch (spring.direction()) {
                case LEFT, RIGHT -> 0;
                case DOWN -> 1;
                default -> -1;
            };
            int lock = SpringBounceHelper.CONTROL_LOCK_FRAMES;
            if (dy != 0) {
                SpringBounceHelper.launchUp(player, -spring.power(), lock);
                player.setYSpeed((short) (dy * spring.power()));
            }
            if (dx != 0) {
                player.setXSpeed((short) (dx * spring.power()));
                if (dy == 0) player.setGSpeed(player.getXSpeed());
                if (player instanceof AbstractPlayableSprite nativePlayer) {
                    nativePlayer.setDirection(dx < 0 ? com.openggf.physics.Direction.LEFT : com.openggf.physics.Direction.RIGHT);
                    if (dy == 0) nativePlayer.setMoveLockTimer(lock);
                }
            }
            sound(SOUND);
            action = 18;
        }
    }

    @Override public void onPoweredScreenAttack(PlayableEntity player) {
        powered = true;
        onPlayerAttack(player, null);
    }
    @Override public void onPlayerAttack(PlayableEntity player, TouchResponseResult result) {
        if (getCollisionFlags() != 1 || !(behaviour() instanceof Enemy e)) return;
        if (wounds+1==e.hits() && !allowsAction(0,1)) {
            flash = 24;
            // What is missing may be outside the locked screen, so the player has to be able to fetch it.
            suspendFight();
            return;
        }
        if (++wounds < e.hits()) {
            flash = 48;
            var hit = clip(Moment.HIT);
            if (hit != null) {
                services().playSfx(hit);
                return;
            }
            var sounds = services().gameModule().getGameService(CreationSounds.class);
            if (sounds != null) services().playSfx(sounds.id(CreationSound.HIT));
            return;
        }
        if (hasDefeatSound()) sound(BEATEN_SOUND);
        if (fighting) {
            burst = defeat = 81;
            return;
        }
        var animation = sprite().animation(Role.DEFEAT);
        if (animation.role() == Role.DEFEAT) {
            defeat = 1;
            for (var entry : animation.steps()) defeat += entry.duration();
            sidekickKill = player == services().playerQuery().nativeP2OrNull();
        } else finishEnemy(player);
    }
    private void finishEnemy(PlayableEntity player) {
        // Destruction effects need the position where the last hit landed.
        releaseArena();
        complete(player);
        var config = services().gameModule().getGameService(DestructionEffects.DestructionConfig.class);
        if (hasDefeatSound()) config = new DestructionEffects.DestructionConfig(-1,config.animalFactory(),
                config.useRespawnTracking(),config.pointsFactory(),config.explosionFactory(),config.pointsAllocatedBeforeAnimal());
        int slot = ObjectLifetimeOps.detachSlotForTransfer(this);
        ObjectLifetimeOps.destroyLatched(this);
        if (powered) DestructionEffects.destroyBadnikPowered(getX(), getY(), spawn, slot, player, services(), config);
        else DestructionEffects.destroyBadnik(getX(), getY(), spawn, slot, player, services(), config);
    }

    @Override public void update(int vIntRunCount, PlayableEntity player) {
        if (isDestroyed() || sprite() == null) return;
        movedX = movedY = 0;
        if (generated && (shot || vx!=0 || life>0 || vy!=0 && age==0) && defeat==0) {
            if (flash>0) flash--;
            if (volley != 0) volleyTravel();
            else travel();
            if (!miniature) animate(Role.IDLE);
            return;
        }
        var a = behaviour().actions();
        if (lastPress>0) lastPress--;
        int gate = a.get(GATE);
        if (!fighting && (gate!=0 || a.has(KEYS))) {
            boolean absent = gate!=0 && progress().on((gate-1)%4,tick()) != (gate<=4)
                    || a.has(KEYS) && progress().keys()>=a.get(KEYS);
            if (absent || (hidden || age==0) && (overlaps(player) || overlaps(services().playerQuery().nativeP2OrNull()))) {
                hidden = true;
                return;
            }
            hidden = false;
        }
        int oldX = x, oldY = y;
        if (defeat > 0) {
            if (burst>0 && --burst%8==0) puff();
            if (--defeat == 0) {
                var partner = services().playerQuery().nativeP2OrNull();
                finishEnemy(sidekickKill && partner != null ? partner : player);
                return;
            }
        } else {
            age++;
            if (flash > 0) flash--;
            if (action > 0) action--;
            if (talk > 0) talk--;
            switch (behaviour()) {
                case Platform p -> platform(p);
                case Enemy e -> {
                    boolean fast = a.has(FASTER) && wounds*2>=e.hits();
                    attack(e,player,fast);
                    if (SwoopVolley.enabled(e)) {
                        if (player != null && !player.getDead()) {
                            swoop(e);
                            if (fast) swoop(e);
                        }
                        break;
                    }
                    var blocks = e.movement()==Movement.STILL || e.movement()==Movement.FLY ? null : blocks();
                    if (blocks!=null) ride(blocks);
                    enemy(e,player,blocks);
                    if (fast) {
                        age++;
                        enemy(e,player,blocks);
                    }
                }
                case Scenery s -> {
                    if (button() && a.get(TRIGGER)==1 && (overlaps(player) || overlaps(services().playerQuery().nativeP2OrNull()))) press(a);
                    if (a.get(DEVICE)==2 && isOnScreen(16) && ++timer>=60*a.get(SECONDS)) {
                        timer = 0;
                        action = 18;
                        int aim = a.get(AIM);
                        if (emit(a.target(), false, direction * (aim==1 || aim==3 ? -512 : aim==2 || aim==4 ? 512 : 0),
                                (verticalFlip() ? -1 : 1) * (aim<=2 ? -512 : aim==5 ? 512 : 0))) sound(SOUND);
                    }
                }
                case Talker t -> {
                    int pressed = nearby(t, player, 1);
                    pressed |= nearby(t, services().playerQuery().nativeP2OrNull(), 2);
                    if (given && a.has(VANISH) && talk==0) {
                        puff();
                        ObjectLifetimeOps.destroyLatched(this);
                    } else if ((pressed & ~previousButtons) != 0) {
                        // Speak even when the goal is not met yet: that is how a creator explains it.
                        talk = Math.max(180,t.message().length()*6);
                        sound(SOUND);
                        if (allowsAction(0,0)) complete((pressed&1)!=0 ? player : services().playerQuery().nativeP2OrNull());
                    }
                    previousButtons = pressed;
                }
                default -> { }
            }
        }
        // A lift that starts over at its place carries nobody there.
        if (Math.abs(x - oldX) <= MOST_CARRIED && Math.abs(y - oldY) <= MOST_CARRIED) {
            movedX = x - oldX;
            movedY = y - oldY;
        }
        if (behaviour() instanceof Enemy e && SwoopVolley.enabled(e)) {
            var requested = defeat > 0 ? Role.DEFEAT : flash > 0 ? Role.HURT : Role.IDLE;
            var strip = sprite().animation(requested);
            if (strip.role() != Role.IDLE) animate(requested);
            else {
                role = Role.IDLE.ordinal();
                // A custom hurt strip may have more drawings than the idle strip. When
                // there is no defeat drawing, freeze the last flight pose on impact.
                step = SwoopVolley.at(e, fighting ? timer - 1 : 0).step(strip);
            }
        } else animate(defeat > 0 ? Role.DEFEAT : flash > 0 ? Role.HURT : action + talk > 0 ? Role.ACTION
                : oldX != x || oldY != y ? Role.MOVE : Role.IDLE);
    }

    private int nearby(Talker t, PlayableEntity player, int bit) {
        return player != null && !player.getDead() && Math.abs((short)(player.getCentreX()-getCollisionX())) <= touchWidth()+32
                && Math.abs((short)(player.getCentreY()-getCollisionY())) <= touchHeight()+24
                && (!t.pressUp() || player instanceof AbstractPlayableSprite s && s.isUpPressed()) ? bit : 0;
    }
    public String message() { return talk > 0 && behaviour() instanceof Talker t ? t.message() : null; }
    public int talkRemaining() { return talk; }

    private void platform(Platform p) {
        if (p.falls()) {
            if (fall > 0 && ++fall > 24) {
                if (fall == 25) sound(SOUND);
                vy = Math.min(0x800, vy + GRAVITY);
                y += vy;
                if (!isOnScreen(getOnScreenHalfHeight())) {
                    releaseRider(services().playerQuery().mainPlayerOrNull());
                    releaseRider(services().playerQuery().nativeP2OrNull());
                    y = spawn.y() << 8;
                    fall = vy = 0;
                }
            }
            return;
        }
        if (p.actions().has(WAIT) && !started) { age = 0; return; }
        double angle = 2*Math.PI*(age%p.periodFrames())/p.periodFrames();
        double fraction = 128*(1-StrictMath.cos(angle));
        x = (spawn.x() << 8) + direction * (int)Math.round(p.travelX() * fraction);
        y = (spawn.y() << 8) + (verticalFlip() ? -1 : 1) * (int)Math.round(p.travelY() * (p.actions().has(PATH) ? 128*StrictMath.sin(angle*p.actions().get(PATH)) : fraction));
    }

    private void releaseRider(PlayableEntity player) {
        var objects = services().objectManager();
        if (player == null || !objects.isRidingObject(player, this)) return;
        objects.releaseRidingObject(player, this);
        player.setOnObject(false);
        player.setAir(true);
        player.setYSpeed((short) vy);
    }

    private static final int MOST_CARRIED = 64 << 8;

    /** The block underfoot takes a walker along, home and all, as it does the player. */
    private void ride(CreationBlocks blocks) {
        var block = riding == 0 ? null : blocks.inSlot(riding - 1);
        riding = 0;
        if (block == null) return;
        x += block.movedX;
        y += block.movedY;
        drift += block.movedX;
    }

    private void enemy(Enemy e, PlayableEntity player, CreationBlocks blocks) {
        if (e.movement()==Movement.FLY && e.actions().has(PATH)) {
            double angle = age*e.speed()/(256.0*Math.max(1,e.range()));
            x = (spawn.x()<<8) + (int)(direction*256*e.range()*StrictMath.sin(angle));
            y = (spawn.y()<<8) + (int)(256*e.range()*(e.actions().get(PATH)==1 ? StrictMath.cos(angle) : StrictMath.sin(2*angle)/3));
            if (fighting) {
                // A loop wider than the locked screen follows its edges instead of leaving the fight.
                x = Math.clamp(x,arenaLeft(),arenaRight());
                y = Math.clamp(y,homeY-(96<<8),homeY+(96<<8));
            }
            return;
        }
        if (e.movement() == Movement.STILL) return;
        if (e.movement() == Movement.CHASE) {
            if (player == null || player.getDead()) return;
            int dx = (short)(player.getCentreX()-getX()), dy = (short)(player.getCentreY()-getY());
            double distance = StrictMath.hypot(dx, dy);
            if (distance > 0 && distance <= e.range()) {
                if (dx != 0) direction = Integer.signum(dx);
                x = flown(blocks, x, (int)Math.round(dx * Math.min(256, e.speed()/distance)), false);
                y = flown(blocks, y, (int)Math.round(dy * Math.min(256, e.speed()/distance)), true);
            }
            x += blocks.push(this, false, false) << 8;
            y += blocks.push(this, true, false) << 8;
            return;
        }
        // Resolve the initial take-off before any sideways movement, even on a one-tile island.
        if (e.movement() == Movement.HOP && vy == 0) {
            int floor = floor(blocks, getCollisionX(), bottom(), CreationBlocks.STEP);
            if (floor != CreationBlocks.NONE) {
                y = (getY() + floor) << 8;
                takeOff(e, blocks);
                return;
            }
        }
        // Flying in a straight line goes through everything.
        int push = blocks == null ? 0 : blocks.push(this, false, true);
        if (push != 0) {
            x += push << 8;
            direction = Integer.signum(push);
        }
        int next = x + (hopInPlace ? 0 : direction * e.speed());
        if (Math.abs(next - home()) > e.range() * 256
                || fighting && (direction > 0 ? next > arenaRight() : next < arenaLeft())) {
            direction = -direction;
            next = x;
        }
        if (e.movement() == Movement.FLY) {
            x = next;
            y = (spawn.y() << 8) + (int)(StrictMath.sin(age * Math.PI / 60) * (verticalFlip() ? -2048 : 2048));
            return;
        }
        int foot = bottom();
        int ahead = (next >> 8) + offsetX() + direction * touchWidth();
        boolean walking = e.movement() == Movement.WALK && vy == 0;
        // Probe the next support point. A wide hitbox's leading edge can be many pixels
        // above or below that point on a continuous slope.
        boolean atEdge = walking && turnsAtEdges(e) && !nearFloor(blocks, (next >> 8) + offsetX(), foot);
        var wall = direction > 0
                ? com.openggf.physics.ObjectTerrainUtils.checkRightWallDist(services().levelManager(), ahead, getCollisionY())
                : com.openggf.physics.ObjectTerrainUtils.checkLeftWallDist(services().levelManager(), ahead, getCollisionY());
        if (wall.foundSurface() && wall.distance() <= 0 || atEdge
                || blocks.wall(this, getCollisionX(), (next >> 8) + offsetX())) direction = -direction;
        else x = next;
        vy = Math.min(0x800, vy + GRAVITY);
        int floor = vy < 0 ? CreationBlocks.NONE : floor(blocks, getCollisionX(), foot, vy == GRAVITY ? CreationBlocks.STEP : vy >> 8);
        if (floor != CreationBlocks.NONE) {
            y = (getY() + floor) << 8;
            vy = 0;
            if (e.movement() == Movement.HOP) takeOff(e, blocks);
            else if (blocks.ground != null) riding = blocks.ground.getSlotIndex() + 1;
            if (fighting) comeBack();
            return;
        }
        int fromTop = top();
        y += vy;
        int ceiling = vy < 0 ? blocks.ceiling(this, fromTop, top()) : CreationBlocks.NONE;
        if (ceiling != CreationBlocks.NONE) {
            y += (ceiling - top()) << 8;
            vy = 0;
        }
        if (fighting) comeBack();
    }

    private int arenaLeft() { return progress().arena().x()+16 << 8; }
    private int arenaRight() { return progress().arena().x()+services().camera().getWidth()-16 << 8; }
    private boolean turnsAtEdges(Enemy e) { return e.turnsAtEdges() || returned; }

    /**
     * A boss that falls out of the level returns to where the fight began, as wounded as it was, and
     * minds the edges from then on: the player still gets the fight and is never locked in alone.
     * Falling again means nothing holds it up there, so the player has won.
     */
    private void comeBack() {
        var camera = services().camera();
        if (getY()-getOnScreenHalfHeight() <= Math.max(camera.getMaxY(),camera.getMaxYTarget())+camera.getHeight()) return;
        x = homeX;
        y = homeY;
        drift = homeDrift;
        riding = 0;
        vy = 0;
        flash = 48;
        if (returned && allowsAction(0,1)) {
            burst = defeat = 1;
            if (hasDefeatSound()) sound(BEATEN_SOUND);
        }
        returned = true;
    }

    private int home() { return (spawn.x() << 8) + drift; }

    /** Goes a way along one axis, and stops at a block in between. */
    private int flown(CreationBlocks blocks, int from, int way, boolean vertical) {
        int step = (from + way >> 8) - (from >> 8), free = blocks.reach(this, step, vertical);
        return free == step ? from + way : (from >> 8) + free << 8;
    }

    /** Pixels down to the ground, of the level or a block, from a step up to {@code down}; {@link CreationBlocks#ground} is the block. */
    private int floor(CreationBlocks blocks, int atX, int foot, int down) {
        var level = services().floorSurface(atX, foot, TerrainSurface.Layer.FOREGROUND, TerrainSurface.Path.PRIMARY);
        int terrain = level.foundSurface() && level.distance() >= -CreationBlocks.STEP && level.distance() <= down
                ? level.distance() : CreationBlocks.NONE;
        int block = blocks.floor(atX, foot, down);
        if (block <= terrain) return block;
        blocks.ground = null;
        return terrain;
    }

    private boolean nearFloor(CreationBlocks blocks, int atX, int foot) {
        return floor(blocks, atX, foot, CreationBlocks.STEP) != CreationBlocks.NONE;
    }

    private static final int HOP_SPEED = 0x500;
    private static final int GRAVITY = 0x38;
    // After n steps the displacement is n * (-speed + gravity * (n+1)/2).
    private static final int AIR_FRAMES = Math.ceilDiv(2 * HOP_SPEED, GRAVITY) - 1;

    private void takeOff(Enemy enemy, CreationBlocks blocks) {
        vy = -HOP_SPEED;
        hopInPlace = false;
        if (!enemy.actions().has(ATTACK) && isOnScreen(16)) sound(SOUND);
        if (!turnsAtEdges(enemy)) return;
        if (canLand(enemy, blocks)) return;
        direction = -direction;
        if (!canLand(enemy, blocks)) {
            direction = -direction;
            hopInPlace = true;
        }
    }

    private boolean canLand(Enemy enemy, CreationBlocks blocks) {
        int landing = x + direction * enemy.speed() * AIR_FRAMES;
        return Math.abs(landing - home()) <= enemy.range() * 256
                && (!fighting || landing >= arenaLeft() && landing <= arenaRight())
                && nearFloor(blocks, (landing >> 8) + offsetX(), bottom());
    }

    private static final Role[] ROLES = Role.values();
    private void animate(Role requested) {
        var a = sprite().animation(requested);
        if (role != a.role().ordinal()) {
            role = a.role().ordinal();
            step = animationAge = 0;
            reverse = false;
        } else if (++animationAge >= a.steps().get(step).duration()) {
            animationAge = 0;
            int last = a.steps().size()-1;
            switch (a.loop()) {
                case LOOP -> step = (step+1) % (last+1);
                case ONCE -> step = Math.min(step+1, last);
                case PING_PONG -> {
                    if (step == last) reverse = true;
                    if (step == 0) reverse = false;
                    if (last != 0) step += reverse ? -1 : 1;
                }
            }
        }
    }

    @Override public void appendRenderCommands(List<GLCommand> commands) {
        if (hidden || isDestroyed() || !isOnScreen(128)) return;
        var s = sprite();
        if (s == null) return;
        boolean boss = !shot && s.behaviour() instanceof Enemy && s.behaviour().actions().has(BOSS);
        if (!boss && (flash & 2) != 0) return;
        var art = com.openggf.level.LevelCreations.art((AbstractLevel)services().currentLevel());
        if (ball) {
            art.ball(services().graphicsManager(),s,getX(),getY());
            return;
        }
        var a = s.behaviour().actions();
        int frame = miniature ? SwoopVolley.pose(s, leftForm) : s.animation(ROLES[role]).steps().get(step).frame();
        // Two brief pulses within the usual 48-tick protection window, plus the final impact.
        boolean white = boss && (flash > 42 || flash > 24 && flash <= 28 || burst > 75);
        art.draw(services().graphicsManager(), s, frame,
                getX(), getY(), flipX(s), verticalFlip(), white, miniature);
        if (!shot && (button() || a.has(GATE))) {
            int mark = button() ? a.get(COLOR) : (a.get(GATE)-1)%4;
            art.mark(services().graphicsManager(),mark,progress().on(mark,tick()),getX(),getY()-s.height()/2-2-CreationArt.MARK_SIZE/2);
        }
    }
}
