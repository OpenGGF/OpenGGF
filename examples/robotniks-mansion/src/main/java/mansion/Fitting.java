package mansion;

/** Snap one souvenir into the horn. The brass nuts are for permanent
 * tools, so trying a different fitting can never lock a door. */
enum Fitting {
    BARE(null), HAT(Room.CLOAK), POT(Room.TEA), FORK(Room.MUSIC), SOCK(Room.LAUNDRY);

    final Room source;
    final String id, name, help;

    Fitting(Room source) {
        this.source = source;
        id = source == null ? "bare" : source.id;
        name = source == null ? "fit.empty" : "sticker." + id;
        help = "fit." + id;
    }

    boolean available(Journal j) { return source == null || j.found(source); }
}
