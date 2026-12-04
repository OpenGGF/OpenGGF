package com.openggf.game.arena;

import com.openggf.game.ModApi;

/**
 * The native solo competition mode a hosted arena runs. Both are shipped ROM paths;
 * neither writes cartridge records or opens the game's own menus or results in a hosted run.
 */
@ModApi
public enum ArenaMode {
    /** Solo Match Race, with or without items. */
    MATCH_RACE,
    /** Native Time Attack: one player, no items. */
    TIME_ATTACK
}
