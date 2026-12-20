package threeislands.core;

/**
 * Items are the classic monitors. {@code icon} is the S3K {@code Map_Monitor} frame
 * (4 rings, 5 shoes, 6 flame, 7 lightning, 8 bubble, 9 invincibility, 10 super/1-up),
 * or -1 for an item drawn as a blue sphere.
 */
public enum Item {
    SUPER_RING("Super Ring", 30, Kinds.HEAL, 40, Kinds.ALLY, 4, "Ten rings' worth of energy: restores 40 HP."),
    RING_BUNDLE("Ring Bundle", 90, Kinds.HEAL, 35, Kinds.ALL_ALLIES, 4, "Restores 35 HP to the whole party."),
    BLUE_SPHERE("Blue Sphere", 50, Kinds.RESTORE_EP, 12, Kinds.ALLY, -1, "A Special Stage sphere: restores 12 EP."),
    SPEED_SHOES("Speed Shoes", 40, Kinds.HASTE, 3, Kinds.ALL_ALLIES, 5, "The party acts sooner for 3 turns."),
    FLAME_SHIELD("Flame Shield", 60, Kinds.SHIELD, Kinds.FIRE, Kinds.ALLY, 6,
            "Blocks one hit; the holder's attacks burn with Fire."),
    BUBBLE_SHIELD("Bubble Shield", 60, Kinds.SHIELD, Kinds.WATER, Kinds.ALLY, 8,
            "Blocks one hit; the holder's attacks splash with Water."),
    LIGHTNING_SHIELD("Lightning Shield", 60, Kinds.SHIELD, Kinds.ELEC, Kinds.ALLY, 7,
            "Blocks one hit; the holder's attacks crackle with Lightning."),
    INVINCIBILITY("Invincibility", 120, Kinds.INVINCIBLE, 2, Kinds.ALLY, 9, "One ally takes no damage for 2 turns."),
    ONE_UP("1-Up", 100, Kinds.REVIVE, 50, Kinds.FALLEN_ALLY, 10, "Revives a fallen ally with half their HP.");

    public final String label;
    public final int price;
    public final int effect;
    public final int amount;
    public final int target;
    public final int icon;
    public final String description;

    Item(String label, int price, int effect, int amount, int target, int icon, String description) {
        this.label = label;
        this.price = price;
        this.effect = effect;
        this.amount = amount;
        this.target = target;
        this.icon = icon;
        this.description = description;
    }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public String label(com.openggf.mods.ModMessages messages) {
        return messages == null ? label : messages.text("item." + key() + ".name");
    }

    public String description(com.openggf.mods.ModMessages messages) {
        return messages == null ? description : messages.text("item." + key() + ".desc");
    }
}
