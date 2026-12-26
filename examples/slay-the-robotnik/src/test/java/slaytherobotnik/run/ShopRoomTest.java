package slaytherobotnik.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import slaytherobotnik.content.Content;
import slaytherobotnik.core.RelicTier;

class ShopRoomTest {
    @Test void vipCardImmediatelyDiscountsTheRemainingStock() {
        Run run = Run.start(Content.build(), "sonic", 99);
        var state = run.state();
        var pool = state.relicPools().get(RelicTier.SHOP);
        String vip = "relic:vip_card";
        assertTrue(pool.remove(vip));
        pool.addFirst(vip);
        state.gainRings(1000);
        ShopRoom shop = new ShopRoom(run);
        var before = shop.items();
        int index = before.indexOf(before.stream().filter(i -> vip.equals(i.relicId())).findFirst().orElseThrow());
        int purse = state.rings();
        assertTrue(shop.buy(index));
        assertEquals(purse - before.get(index).price(), state.rings());
        for (int i = 0; i < before.size(); i++) {
            if (i != index) assertEquals(before.get(i).price() / 2, shop.items().get(i).price());
        }
        int price = before.getFirst().price() / 2;
        assertTrue(state.spendRings(state.rings() - price));
        assertTrue(shop.buy(0));
        assertEquals(0, state.rings());
        assertEquals(before.get(1).price() / 2, shop.items().get(1).price());
    }
}
