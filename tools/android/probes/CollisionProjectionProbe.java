// Two collision reads per step and a fresh publication. Inputs are synthetic, no ROM or rendering.
package com.openggf.level.objects;

import com.openggf.android.CostProbe;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.graphics.GLCommand;

import java.lang.reflect.Proxy;
import java.util.List;

public final class CollisionProjectionProbe extends CostProbe {
    private static final class Trial {
        static class Actor extends AbstractObjectInstance {
            final int id;
            Actor(int id) {
                super(new ObjectSpawn(96 + id, 64, 1, 0, 0, false, 64), "probe");
                this.id = id;
            }
            @Override public void appendRenderCommands(List<GLCommand> commands) {}
        }
        static final class Publisher extends Actor implements TouchResponseProvider {
            Publisher(int id) { super(id); }
            @Override public int getCollisionFlags() { return 0x11; }
            @Override public int getCollisionProperty() { return 0; }
            @Override public boolean publishesTouchResponseListEntryThisFrame() { return true; }
        }

        private static final Sonic3kGameModule MODULE = new Sonic3kGameModule();
        private final ObjectManager manager;
        private final ObjectCollisionResponseList list;
        private final Actor[] actors;
        private final boolean changing;
        private final int words;
        private final Publisher replacement;
        private final String label;

        private Trial(int size, int words, boolean changing) {
            this.words = words;
            this.changing = changing;
            this.label = (changing ? "change" : "steady") + "-" + size + "-" + words;
            var services = (ObjectServices) Proxy.newProxyInstance(ObjectServices.class.getClassLoader(),
                    new Class<?>[]{ ObjectServices.class }, (p, method, args) -> {
                        switch (method.getName()) {
                            case "gameModule": return MODULE;
                            case "objectManager": return manager();
                            case "worldSession":
                            case "configuration":
                            case "bonusStageProviderOrNull":
                            case "levelManager": return null;
                            default: throw new AssertionError(method);
                        }
                    });
            manager = new ObjectManager(List.of(), MODULE.createObjectRegistry(), 0, null, null, null, null, services);
            list = manager.initialCollisionResponseList();
            list.setUsePrevious(true);
            actors = new Actor[size];
            for (int i = 0; i < size; i++) {
                Actor a = i < words ? new Publisher(i) : new Actor(i);
                actors[i] = a;
                if ((i & 1) == 0) {
                    a.setSlotIndex(4 + i);
                    manager.bindObjectServices(a);
                    manager.registerActiveObject(a.getSpawn(), a);
                } else manager.addDynamicObjectAtSlot(a, 4 + i);
            }
            replacement = new Publisher(size);
            if (changing) manager.addDynamicObjectAtSlot(replacement, 4 + size);
            publish();
            if (!list.usesPrevious() || list.playerReadView().size() != words)
                throw new AssertionError("expected a populated native list of " + words);
        }
        private ObjectManager manager() { return manager; }
        private void publish() {
            list.resetCurrentBuild();
            for (int i = 0; i < words; i++) list.addToCurrentBuild(actors[i], manager.objectCallbacks());
            list.captureCompletedBuild();
        }
        private long observe(long digest, boolean changed, boolean check) {
            List<ObjectInstance> actual = list.playerReadView();
            int n = actual.size();
            if (check && n != words - (changed ? 1 : 0)) throw new AssertionError(label + " count " + n);
            digest = 31 * digest + n;
            for (int i = 0; i < n; i++) {
                Actor actor = (Actor) actual.get(i);
                if (check) {
                    // First listed address becomes empty; the second is occupied by another owner.
                    Actor expected = changed ? (i == 0 ? replacement : actors[i + 1]) : actors[i];
                    if (actor != expected) throw new AssertionError(label + " wrong owner at " + i);
                }
                digest = 31 * digest + actor.id;
            }
            return digest;
        }
        private long run(int steps, boolean check) {
            long hash = 1;
            for (int n = 0; n < steps; n++) {
                hash = observe(hash, false, check);
                if (changing) {
                    actors[0].setDestroyed(true);
                    actors[1].setSlotIndex(5 + actors.length);
                    replacement.setSlotIndex(5);
                }
                hash = observe(hash, changing, check);
                if (changing) {
                    replacement.setSlotIndex(4 + actors.length);
                    actors[1].setSlotIndex(5);
                    actors[0].setDestroyed(false);
                }
                publish();
            }
            return hash;
        }
    }

    @Override protected void exercise() {
        // Actor count, listed slots, change between players, steps in each round.
        int[][] cases = {{12, 1, 0, 3000}, {16, 2, 0, 2200}, {20, 3, 0, 1600},
                {24, 4, 0, 1200}, {36, 10, 0, 500}, {36, 10, 1, 500}, {64, 24, 1, 160}};
        for (int[] spec : cases) {
            var p = new Trial(spec[0], spec[1], spec[2] != 0);
            int count = spec[3];
            long expected = p.run(count, true);
            measure("collision-" + p.label, count, 4, 7, n -> {
                long actual = p.run(n, false);
                if (actual != expected) throw new AssertionError("owner digest " + p.label);
                return actual;
            });
        }
    }
}
