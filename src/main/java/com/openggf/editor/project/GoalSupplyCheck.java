package com.openggf.editor.project;

import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.ObjectRegistryCatalog;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationBehaviour.*;
import com.openggf.level.objects.creation.CreationLibrary;
import java.nio.file.Path;
import java.util.List;
import static com.openggf.editor.project.EditorLevelCheck.*;
import static com.openggf.game.modzone.ModLevelSettings.Rule.*;
import static com.openggf.level.objects.creation.CreationBehaviour.Option.*;

/** Count placed rewards, following the same completion chain as the runtime.
 * A projectile only borrows a picture. A maker can replenish its supply. */
final class GoalSupplyCheck implements Contributor {
    private record Supply(int rings, int enemies, boolean finish) { }

    private static Supply supply(ObjectSpawn spawn, CreationLibrary library) {
        if (!(spawn.authoredProperties() instanceof AuthoredObjectProperties.Creation ref))
            return new Supply(0,0,false);
        int rings=0, enemies=0;
        boolean repeat=false;
        var sprite=library.find(ref.creationId());
        // Library validation rejects cycles, including links to the sprite itself.
        while (sprite!=null) {
            var b=sprite.behaviour();
            var a=b.actions();
            if (b instanceof Scenery && a.get(DEVICE)==2) {
                repeat=true;
                sprite=library.find(a.target());
                continue;
            }
            if (!(b instanceof Enemy || b instanceof Talker || b instanceof Pickup)) break;
            if (b instanceof Enemy) enemies+=repeat ? 999 : 1;
            if (b instanceof Pickup p && p.reward()==Reward.RINGS) rings+=repeat ? 999 : p.amount();
            if (a.get(EFFECT)==1) rings+=repeat ? 999 : 10;
            if (a.get(EFFECT)==8) return new Supply(rings,enemies,true);
            if (a.get(EFFECT)!=6) break;
            sprite=library.find(a.result());
        }
        return new Supply(rings,enemies,false);
    }

    static boolean finishes(ObjectSpawn spawn, CreationLibrary library) { return supply(spawn,library).finish(); }

    @Override public void contribute(EditorProjectDocument doc, Path root, GameModule module, List<Finding> findings) {
        var meta=doc.metadata();
        var rules=meta.settings();
        if (rules.value(FINISH_RINGS)==0 && rules.value(FINISH_ENEMIES)==0) return;
        GameId game=meta.gameId();
        var registry=(module==null ? GameModuleRegistry.createStockModule(game) : module).createObjectRegistry();
        var context=new ObjectRegistryCatalog.Context(meta.sourceZone(),meta.sourceAct());
        int rings=rules.value(START_RINGS)+doc.level().getRings().size(), enemies=0;
        for (var spawn:doc.level().getObjects()) {
            if (spawn.objectKey()==null) {
                var role=ObjectRegistryCatalog.entry(registry,context,spawn.objectId()).semantics().role();
                if (role==ObjectRegistryCatalog.Role.BADNIK) enemies++;
                if (spawn.objectId()==(game==GameId.S3K ? 1 : 0x26)
                        && (spawn.subtype() & 15)==(game==GameId.S1 ? 6 : game==GameId.S2 ? 4 : 3)) rings+=10;
            } else {
                var supply=supply(spawn,doc.creations());
                rings+=supply.rings();
                enemies+=supply.enemies();
            }
        }
        if (rings<rules.value(FINISH_RINGS)) findings.add(new Finding(Code.RING_SHORTAGE,Severity.WARNING,
                UiMessages.text("editor.creation.goal_rings"),UiMessages.text("editor.creation.goal_ring_help"),null,null));
        if (enemies<rules.value(FINISH_ENEMIES)) findings.add(new Finding(Code.ENEMY_SHORTAGE,Severity.WARNING,
                UiMessages.text("editor.creation.goal_enemies"),UiMessages.text("editor.creation.goal_enemy_help"),null,null));
    }
}
