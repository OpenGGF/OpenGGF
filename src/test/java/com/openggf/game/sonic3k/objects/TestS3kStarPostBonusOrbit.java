package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestS3kStarPostBonusOrbit {
    @Test
    void firstDispatchAdvancesAgeBeforeScaling() throws ReflectiveOperationException {
        var star = newBonusStar();

        star.update(1, null);

        // loc_2D50A scales the negative X offset by age 1 on the first pass.
        assertEquals(0x1FF, coordinate(star, "currentX"));
        assertEquals(0x330, coordinate(star, "currentY"));
    }

    @Test
    void masksTheNegatedOrbitPhaseBeforeLogicalShifting() throws ReflectiveOperationException {
        var star = newBonusStar();
        for (int age = 1; age <= 129; age++) {
            star.update(age, null);
        }

        // At angle $054A, loc_2D53A folds phase $A to 6 and adds -2 to sin >> 5.
        assertEquals(0x1F8, coordinate(star, "currentX"));
        assertEquals(0x335, coordinate(star, "currentY"));
    }

    private static Sonic3kStarPostBonusStarChild newBonusStar() {
        var post = new Sonic3kStarPostObjectInstance(new ObjectSpawn(0x200, 0x360, 0x34, 0, 0, false, 0));
        var star = new Sonic3kStarPostBonusStarChild(post, 0x40, Sonic3kStarPostObjectInstance.BonusStarVariant.YELLOW);
        star.setServices(new StubObjectServices());
        return star;
    }

    private static int coordinate(Sonic3kStarPostBonusStarChild star, String name)
            throws ReflectiveOperationException {
        var field = Sonic3kStarPostBonusStarChild.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(star);
    }
}
