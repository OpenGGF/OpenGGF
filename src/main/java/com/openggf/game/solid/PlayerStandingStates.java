package com.openggf.game.solid;

/** Canonical standing values used by the solid execution registry. */
final class PlayerStandingStates {
    private PlayerStandingStates() { }

    private static final PlayerStandingState[][] INTERNED = buildInternTable();

    static PlayerStandingState intern(ContactKind kind, boolean standing, boolean pushing) {
        return INTERNED[kindIndex(kind)][(standing ? 2 : 0) | (pushing ? 1 : 0)];
    }

    private static PlayerStandingState[][] buildInternTable() {
        ContactKind[] kinds = ContactKind.values();
        var states = new PlayerStandingState[kinds.length + 1][4];
        // Record constructors also accept null kinds. Keep those values round-trippable.
        fillRow(states[0], null);
        for (ContactKind kind : kinds) {
            fillRow(states[kindIndex(kind)], kind);
        }
        states[kindIndex(ContactKind.NONE)][0] = PlayerStandingState.NONE;
        return states;
    }

    private static void fillRow(PlayerStandingState[] row, ContactKind kind) {
        for (int flags = 0; flags < row.length; flags++) {
            row[flags] = new PlayerStandingState(kind, (flags & 2) != 0, (flags & 1) != 0);
        }
    }

    private static int kindIndex(ContactKind kind) {
        return kind == null ? 0 : kind.ordinal() + 1;
    }
}
