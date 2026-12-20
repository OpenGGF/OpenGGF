package starpost.scene;

import java.util.List;
import starpost.core.Item;

/** Dandel's seed stall: this season's seeds, one packet per press. */
final class ShopMenu extends ListMenu {
    @Override
    protected String title(Shell shell) {
        return shell.t("shop.dandel.title");
    }

    @Override
    protected List<Item> rows(Shell shell) {
        return shell.catalog.seedsFor(shell.game.calendar.season());
    }

    @Override
    protected String right(Shell shell, Item item) {
        return shell.catalog.seedPrice(item.id()) + "";
    }

    @Override
    protected String footer(Shell shell) {
        return shell.t("shop.dandel.footer");
    }

    @Override
    protected void choose(Shell shell, Item item) {
        int price = shell.catalog.seedPrice(item.id());
        if (shell.game.rings < price) {
            shell.toast(shell.t("shop.no_rings"));
            shell.sfx(Sfx.ERROR);
        } else if (!shell.game.inventory.fits(item, 1)) {
            shell.toast(shell.t("shop.no_room"));
            shell.sfx(Sfx.ERROR);
        } else {
            shell.game.rings -= price;
            shell.game.inventory.add(item, 1);
            shell.sfx(Sfx.REGISTER);
        }
    }
}
