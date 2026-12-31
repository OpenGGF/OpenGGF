package mansion;

/** Snap one souvenir into the horn. The brass nuts are for permanent
 * tools, so trying a different fitting can never lock a door. */
enum Fitting {
    BARE("bare", "fit.empty", "fit.bare"),
    HAT("cloak", "sticker.cloak", "fit.cloak"),
    POT("parlour", "sticker.parlour", "fit.parlour"),
    FORK("music", "sticker.music", "fit.music"),
    SOCK("laundry", "sticker.laundry", "fit.laundry");

    final String id, name, help;

    Fitting(String id, String name, String help) {
        this.id = id;
        this.name = name;
        this.help = help;
    }

    Room source() {
        return switch (this) {
            case BARE -> null;
            case HAT -> Room.CLOAK;
            case POT -> Room.TEA;
            case FORK -> Room.MUSIC;
            case SOCK -> Room.LAUNDRY;
        };
    }

    boolean available(Journal j) { return this == BARE || j.found(source()); }
}
