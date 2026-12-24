// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import willitrun.core.Wad;
import willitrun.world.Defs;
import willitrun.world.GameState;

/**
 * d_englsh.h: the game's words by their BEX names. An IWAD with a DEHACKED lump (Freedoom) brings its own, which
 * replace these. Every HUD message passes through {@link #translate}, so other parts can use the original's text.
 */
final class Strings {
    private final Map<String, String> byName = new HashMap<>();
    private final Map<String, String> byOriginal = new HashMap<>();
    /** Prefix of the level names: HUSTR_, or PHUSTR_ and THUSTR_ for the two halves of Final Doom. */
    private final String levels;

    Strings(Wad wad) {
        defaults();
        if (wad.check("DEHACKED") >= 0) readDehacked(new String(wad.lump("DEHACKED"), StandardCharsets.ISO_8859_1));
        // Freedoom carries the marker textures of both Final Doom games, so it has to be ruled out first.
        boolean free = wad.check("FREEDOOM") >= 0 || wad.check("DEHACKED") >= 0;
        levels = free ? "HUSTR_" : wad.check("REDTNT2") >= 0 ? "THUSTR_" : wad.check("CAMO1") >= 0 ? "PHUSTR_" : "HUSTR_";
    }

    String get(String name) { return byName.getOrDefault(name, ""); }

    /** DEH_String: this WAD's wording of an original text, or the text itself. */
    String translate(String original) { return byOriginal.getOrDefault(original, original); }

    /** HU_TITLE: the running level's name. */
    String levelName(GameState game) {
        return get(game.mode == Defs.COMMERCIAL ? levels + game.map : "HUSTR_E" + game.episode + "M" + game.map);
    }

    /** True for a text this class would offer as a level's name, in any letter case. */
    boolean isLevelName(String text) {
        for (Map.Entry<String, String> e : byName.entrySet())
            if (e.getKey().contains("HUSTR_") && saveName(e.getValue()).equalsIgnoreCase(text)) return true;
        return false;
    }

    /** A level name in the 23 characters a save slot holds: a long one goes without its "MAP01: ". */
    static String saveName(String text) {
        if (text.length() > 23) text = text.substring(text.indexOf(": ") < 0 ? 0 : text.indexOf(": ") + 2);
        return text.substring(0, Math.min(23, text.length()));
    }

    /** Finale text for the level just finished: 'E', 'C', 'P' or 'T' and the original's number. */
    String finaleText(GameState game, int number) {
        if (game.mode != Defs.COMMERCIAL) return get("E" + number + "TEXT");
        return get((levels.length() == 6 ? "C" : levels.substring(0, 1)) + number + "TEXT");
    }

    private void put(String name, String text) { byName.put(name, text); }

    /** The [STRINGS] section only: "NAME = text", with \n for a new line and a final \ to continue on the next. */
    private void readDehacked(String text) {
        boolean inStrings = false;
        String[] lines = text.replace("\r", "").split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            while (line.endsWith("\\") && i + 1 < lines.length)
                line = line.substring(0, line.length() - 1) + lines[++i].stripLeading();
            if (line.startsWith("[")) inStrings = line.startsWith("[STRINGS]");
            int equals = line.indexOf('=');
            if (!inStrings || equals < 0 || line.startsWith("#")) continue;
            String name = line.substring(0, equals).strip();
            String original = byName.get(name);
            if (original == null) continue;
            String value = line.substring(equals + 1).strip().replace("\\n", "\n");
            byName.put(name, value);
            byOriginal.put(original, value);
        }
    }

    private void defaults() {
        put("QUITMSG", "are you sure you want to\nquit this great game?");
        put("QSAVESPOT", """
                you haven't picked a quicksave slot yet!

                press a key.""");
        put("SAVEDEAD", """
                you can't save if you aren't playing!

                press a key.""");
        put("QSPROMPT", """
                quicksave over your game named

                '%s'?

                press y or n.""");
        put("QLPROMPT", """
                do you want to quickload the game named

                '%s'?

                press y or n.""");
        put("NIGHTMARE", """
                are you sure? this skill level
                isn't even remotely fair.

                press y or n.""");
        put("SWSTRING", """
                this is the shareware version of doom.

                you need to order the entire trilogy.

                press a key.""");
        put("MSGOFF", "Messages OFF");
        put("MSGON", "Messages ON");
        put("ENDGAME", """
                are you sure you want to end the game?

                press y or n.""");
        put("GAMMALVL0", "Gamma correction OFF");
        put("GAMMALVL1", "Gamma correction level 1");
        put("GAMMALVL2", "Gamma correction level 2");
        put("GAMMALVL3", "Gamma correction level 3");
        put("GAMMALVL4", "Gamma correction level 4");
        put("EMPTYSTRING", "empty slot");
        put("GGSAVED", "game saved.");
        put("GOTARMOR", "Picked up the armor.");
        put("GOTMEGA", "Picked up the MegaArmor!");
        put("GOTHTHBONUS", "Picked up a health bonus.");
        put("GOTARMBONUS", "Picked up an armor bonus.");
        put("GOTSTIM", "Picked up a stimpack.");
        put("GOTMEDINEED", "Picked up a medikit that you REALLY need!");
        put("GOTMEDIKIT", "Picked up a medikit.");
        put("GOTSUPER", "Supercharge!");
        put("GOTBLUECARD", "Picked up a blue keycard.");
        put("GOTYELWCARD", "Picked up a yellow keycard.");
        put("GOTREDCARD", "Picked up a red keycard.");
        put("GOTBLUESKUL", "Picked up a blue skull key.");
        put("GOTYELWSKUL", "Picked up a yellow skull key.");
        put("GOTREDSKULL", "Picked up a red skull key.");
        put("GOTINVUL", "Invulnerability!");
        put("GOTBERSERK", "Berserk!");
        put("GOTINVIS", "Partial Invisibility");
        put("GOTSUIT", "Radiation Shielding Suit");
        put("GOTMAP", "Computer Area Map");
        put("GOTVISOR", "Light Amplification Visor");
        put("GOTMSPHERE", "MegaSphere!");
        put("GOTCLIP", "Picked up a clip.");
        put("GOTCLIPBOX", "Picked up a box of bullets.");
        put("GOTROCKET", "Picked up a rocket.");
        put("GOTROCKBOX", "Picked up a box of rockets.");
        put("GOTCELL", "Picked up an energy cell.");
        put("GOTCELLBOX", "Picked up an energy cell pack.");
        put("GOTSHELLS", "Picked up 4 shotgun shells.");
        put("GOTSHELLBOX", "Picked up a box of shotgun shells.");
        put("GOTBACKPACK", "Picked up a backpack full of ammo!");
        put("GOTBFG9000", "You got the BFG9000!  Oh, yes.");
        put("GOTCHAINGUN", "You got the chaingun!");
        put("GOTCHAINSAW", "A chainsaw!  Find some meat!");
        put("GOTLAUNCHER", "You got the rocket launcher!");
        put("GOTPLASMA", "You got the plasma gun!");
        put("GOTSHOTGUN", "You got the shotgun!");
        put("GOTSHOTGUN2", "You got the super shotgun!");
        put("PD_BLUEO", "You need a blue key to activate this object");
        put("PD_REDO", "You need a red key to activate this object");
        put("PD_YELLOWO", "You need a yellow key to activate this object");
        put("PD_BLUEK", "You need a blue key to open this door");
        put("PD_REDK", "You need a red key to open this door");
        put("PD_YELLOWK", "You need a yellow key to open this door");
        put("HUSTR_E1M1", "E1M1: Hangar");
        put("HUSTR_E1M2", "E1M2: Nuclear Plant");
        put("HUSTR_E1M3", "E1M3: Toxin Refinery");
        put("HUSTR_E1M4", "E1M4: Command Control");
        put("HUSTR_E1M5", "E1M5: Phobos Lab");
        put("HUSTR_E1M6", "E1M6: Central Processing");
        put("HUSTR_E1M7", "E1M7: Computer Station");
        put("HUSTR_E1M8", "E1M8: Phobos Anomaly");
        put("HUSTR_E1M9", "E1M9: Military Base");
        put("HUSTR_E2M1", "E2M1: Deimos Anomaly");
        put("HUSTR_E2M2", "E2M2: Containment Area");
        put("HUSTR_E2M3", "E2M3: Refinery");
        put("HUSTR_E2M4", "E2M4: Deimos Lab");
        put("HUSTR_E2M5", "E2M5: Command Center");
        put("HUSTR_E2M6", "E2M6: Halls of the Damned");
        put("HUSTR_E2M7", "E2M7: Spawning Vats");
        put("HUSTR_E2M8", "E2M8: Tower of Babel");
        put("HUSTR_E2M9", "E2M9: Fortress of Mystery");
        put("HUSTR_E3M1", "E3M1: Hell Keep");
        put("HUSTR_E3M2", "E3M2: Slough of Despair");
        put("HUSTR_E3M3", "E3M3: Pandemonium");
        put("HUSTR_E3M4", "E3M4: House of Pain");
        put("HUSTR_E3M5", "E3M5: Unholy Cathedral");
        put("HUSTR_E3M6", "E3M6: Mt. Erebus");
        put("HUSTR_E3M7", "E3M7: Limbo");
        put("HUSTR_E3M8", "E3M8: Dis");
        put("HUSTR_E3M9", "E3M9: Warrens");
        put("HUSTR_E4M1", "E4M1: Hell Beneath");
        put("HUSTR_E4M2", "E4M2: Perfect Hatred");
        put("HUSTR_E4M3", "E4M3: Sever The Wicked");
        put("HUSTR_E4M4", "E4M4: Unruly Evil");
        put("HUSTR_E4M5", "E4M5: They Will Repent");
        put("HUSTR_E4M6", "E4M6: Against Thee Wickedly");
        put("HUSTR_E4M7", "E4M7: And Hell Followed");
        put("HUSTR_E4M8", "E4M8: Unto The Cruel");
        put("HUSTR_E4M9", "E4M9: Fear");
        put("HUSTR_1", "level 1: entryway");
        put("HUSTR_2", "level 2: underhalls");
        put("HUSTR_3", "level 3: the gantlet");
        put("HUSTR_4", "level 4: the focus");
        put("HUSTR_5", "level 5: the waste tunnels");
        put("HUSTR_6", "level 6: the crusher");
        put("HUSTR_7", "level 7: dead simple");
        put("HUSTR_8", "level 8: tricks and traps");
        put("HUSTR_9", "level 9: the pit");
        put("HUSTR_10", "level 10: refueling base");
        put("HUSTR_11", "level 11: 'o' of destruction!");
        put("HUSTR_12", "level 12: the factory");
        put("HUSTR_13", "level 13: downtown");
        put("HUSTR_14", "level 14: the inmost dens");
        put("HUSTR_15", "level 15: industrial zone");
        put("HUSTR_16", "level 16: suburbs");
        put("HUSTR_17", "level 17: tenements");
        put("HUSTR_18", "level 18: the courtyard");
        put("HUSTR_19", "level 19: the citadel");
        put("HUSTR_20", "level 20: gotcha!");
        put("HUSTR_21", "level 21: nirvana");
        put("HUSTR_22", "level 22: the catacombs");
        put("HUSTR_23", "level 23: barrels o' fun");
        put("HUSTR_24", "level 24: the chasm");
        put("HUSTR_25", "level 25: bloodfalls");
        put("HUSTR_26", "level 26: the abandoned mines");
        put("HUSTR_27", "level 27: monster condo");
        put("HUSTR_28", "level 28: the spirit world");
        put("HUSTR_29", "level 29: the living end");
        put("HUSTR_30", "level 30: icon of sin");
        put("HUSTR_31", "level 31: wolfenstein");
        put("HUSTR_32", "level 32: grosse");
        put("PHUSTR_1", "level 1: congo");
        put("PHUSTR_2", "level 2: well of souls");
        put("PHUSTR_3", "level 3: aztec");
        put("PHUSTR_4", "level 4: caged");
        put("PHUSTR_5", "level 5: ghost town");
        put("PHUSTR_6", "level 6: baron's lair");
        put("PHUSTR_7", "level 7: caughtyard");
        put("PHUSTR_8", "level 8: realm");
        put("PHUSTR_9", "level 9: abattoire");
        put("PHUSTR_10", "level 10: onslaught");
        put("PHUSTR_11", "level 11: hunted");
        put("PHUSTR_12", "level 12: speed");
        put("PHUSTR_13", "level 13: the crypt");
        put("PHUSTR_14", "level 14: genesis");
        put("PHUSTR_15", "level 15: the twilight");
        put("PHUSTR_16", "level 16: the omen");
        put("PHUSTR_17", "level 17: compound");
        put("PHUSTR_18", "level 18: neurosphere");
        put("PHUSTR_19", "level 19: nme");
        put("PHUSTR_20", "level 20: the death domain");
        put("PHUSTR_21", "level 21: slayer");
        put("PHUSTR_22", "level 22: impossible mission");
        put("PHUSTR_23", "level 23: tombstone");
        put("PHUSTR_24", "level 24: the final frontier");
        put("PHUSTR_25", "level 25: the temple of darkness");
        put("PHUSTR_26", "level 26: bunker");
        put("PHUSTR_27", "level 27: anti-christ");
        put("PHUSTR_28", "level 28: the sewers");
        put("PHUSTR_29", "level 29: odyssey of noises");
        put("PHUSTR_30", "level 30: the gateway of hell");
        put("PHUSTR_31", "level 31: cyberden");
        put("PHUSTR_32", "level 32: go 2 it");
        put("THUSTR_1", "level 1: system control");
        put("THUSTR_2", "level 2: human bbq");
        put("THUSTR_3", "level 3: power control");
        put("THUSTR_4", "level 4: wormhole");
        put("THUSTR_5", "level 5: hanger");
        put("THUSTR_6", "level 6: open season");
        put("THUSTR_7", "level 7: prison");
        put("THUSTR_8", "level 8: metal");
        put("THUSTR_9", "level 9: stronghold");
        put("THUSTR_10", "level 10: redemption");
        put("THUSTR_11", "level 11: storage facility");
        put("THUSTR_12", "level 12: crater");
        put("THUSTR_13", "level 13: nukage processing");
        put("THUSTR_14", "level 14: steel works");
        put("THUSTR_15", "level 15: dead zone");
        put("THUSTR_16", "level 16: deepest reaches");
        put("THUSTR_17", "level 17: processing area");
        put("THUSTR_18", "level 18: mill");
        put("THUSTR_19", "level 19: shipping/respawning");
        put("THUSTR_20", "level 20: central processing");
        put("THUSTR_21", "level 21: administration center");
        put("THUSTR_22", "level 22: habitat");
        put("THUSTR_23", "level 23: lunar mining project");
        put("THUSTR_24", "level 24: quarry");
        put("THUSTR_25", "level 25: baron's den");
        put("THUSTR_26", "level 26: ballistyx");
        put("THUSTR_27", "level 27: mount pain");
        put("THUSTR_28", "level 28: heck");
        put("THUSTR_29", "level 29: river styx");
        put("THUSTR_30", "level 30: last call");
        put("THUSTR_31", "level 31: pharaoh");
        put("THUSTR_32", "level 32: caribbean");
        put("AMSTR_FOLLOWON", "Follow Mode ON");
        put("AMSTR_FOLLOWOFF", "Follow Mode OFF");
        put("AMSTR_GRIDON", "Grid ON");
        put("AMSTR_GRIDOFF", "Grid OFF");
        put("AMSTR_MARKEDSPOT", "Marked Spot");
        put("AMSTR_MARKSCLEARED", "All Marks Cleared");
        put("STSTR_MUS", "Music Change");
        put("STSTR_NOMUS", "IMPOSSIBLE SELECTION");
        put("STSTR_DQDON", "Degreelessness Mode On");
        put("STSTR_DQDOFF", "Degreelessness Mode Off");
        put("STSTR_KFAADDED", "Very Happy Ammo Added");
        put("STSTR_FAADDED", "Ammo (no keys) Added");
        put("STSTR_NCON", "No Clipping Mode ON");
        put("STSTR_NCOFF", "No Clipping Mode OFF");
        put("STSTR_BEHOLD", "inVuln, Str, Inviso, Rad, Allmap, or Lite-amp");
        put("STSTR_BEHOLDX", "Power-up Toggled");
        put("STSTR_CHOPPERS", "... doesn't suck - GM");
        put("STSTR_CLEV", "Changing Level...");
        put("E1TEXT", """
                Once you beat the big badasses and
                clean out the moon base you're supposed
                to win, aren't you? Aren't you? Where's
                your fat reward and ticket home? What
                the hell is this? It's not supposed to
                end this way!

                It stinks like rotten meat, but looks
                like the lost Deimos base.  Looks like
                you're stuck on The Shores of Hell.
                The only way out is through.

                To continue the DOOM experience, play
                The Shores of Hell and its amazing
                sequel, Inferno!
                """);
        put("E2TEXT", """
                You've done it! The hideous cyber-
                demon lord that ruled the lost Deimos
                moon base has been slain and you
                are triumphant! But ... where are
                you? You clamber to the edge of the
                moon and look down to see the awful
                truth.

                Deimos floats above Hell itself!
                You've never heard of anyone escaping
                from Hell, but you'll make the bastards
                sorry they ever heard of you! Quickly,
                you rappel down to  the surface of
                Hell.

                Now, it's on to the final chapter of
                DOOM! -- Inferno.""");
        put("E3TEXT", """
                The loathsome spiderdemon that
                masterminded the invasion of the moon
                bases and caused so much death has had
                its ass kicked for all time.

                A hidden doorway opens and you enter.
                You've proven too tough for Hell to
                contain, and now Hell at last plays
                fair -- for you emerge from the door
                to see the green fields of Earth!
                Home at last.

                You wonder what's been happening on
                Earth while you were battling evil
                unleashed. It's good that no Hell-
                spawn could have come through that
                door with you ...""");
        put("E4TEXT", """
                the spider mastermind must have sent forth
                its legions of hellspawn before your
                final confrontation with that terrible
                beast from hell.  but you stepped forward
                and brought forth eternal damnation and
                suffering upon the horde as a true hero
                would in the face of something so evil.

                besides, someone was gonna pay for what
                happened to daisy, your pet rabbit.

                but now, you see spread before you more
                potential pain and gibbitude as a nation
                of demons run amok among our cities.

                next stop, hell on earth!""");
        put("C1TEXT", """
                YOU HAVE ENTERED DEEPLY INTO THE INFESTED
                STARPORT. BUT SOMETHING IS WRONG. THE
                MONSTERS HAVE BROUGHT THEIR OWN REALITY
                WITH THEM, AND THE STARPORT'S TECHNOLOGY
                IS BEING SUBVERTED BY THEIR PRESENCE.

                AHEAD, YOU SEE AN OUTPOST OF HELL, A
                FORTIFIED ZONE. IF YOU CAN GET PAST IT,
                YOU CAN PENETRATE INTO THE HAUNTED HEART
                OF THE STARBASE AND FIND THE CONTROLLING
                SWITCH WHICH HOLDS EARTH'S POPULATION
                HOSTAGE.""");
        put("C2TEXT", """
                YOU HAVE WON! YOUR VICTORY HAS ENABLED
                HUMANKIND TO EVACUATE EARTH AND ESCAPE
                THE NIGHTMARE.  NOW YOU ARE THE ONLY
                HUMAN LEFT ON THE FACE OF THE PLANET.
                CANNIBAL MUTATIONS, CARNIVOROUS ALIENS,
                AND EVIL SPIRITS ARE YOUR ONLY NEIGHBORS.
                YOU SIT BACK AND WAIT FOR DEATH, CONTENT
                THAT YOU HAVE SAVED YOUR SPECIES.

                BUT THEN, EARTH CONTROL BEAMS DOWN A
                MESSAGE FROM SPACE: "SENSORS HAVE LOCATED
                THE SOURCE OF THE ALIEN INVASION. IF YOU
                GO THERE, YOU MAY BE ABLE TO BLOCK THEIR
                ENTRY.  THE ALIEN BASE IS IN THE HEART OF
                YOUR OWN HOME CITY, NOT FAR FROM THE
                STARPORT." SLOWLY AND PAINFULLY YOU GET
                UP AND RETURN TO THE FRAY.""");
        put("C3TEXT", """
                YOU ARE AT THE CORRUPT HEART OF THE CITY,
                SURROUNDED BY THE CORPSES OF YOUR ENEMIES.
                YOU SEE NO WAY TO DESTROY THE CREATURES'
                ENTRYWAY ON THIS SIDE, SO YOU CLENCH YOUR
                TEETH AND PLUNGE THROUGH IT.

                THERE MUST BE A WAY TO CLOSE IT ON THE
                OTHER SIDE. WHAT DO YOU CARE IF YOU'VE
                GOT TO GO THROUGH HELL TO GET TO IT?""");
        put("C4TEXT", """
                THE HORRENDOUS VISAGE OF THE BIGGEST
                DEMON YOU'VE EVER SEEN CRUMBLES BEFORE
                YOU, AFTER YOU PUMP YOUR ROCKETS INTO
                HIS EXPOSED BRAIN. THE MONSTER SHRIVELS
                UP AND DIES, ITS THRASHING LIMBS
                DEVASTATING UNTOLD MILES OF HELL'S
                SURFACE.

                YOU'VE DONE IT. THE INVASION IS OVER.
                EARTH IS SAVED. HELL IS A WRECK. YOU
                WONDER WHERE BAD FOLKS WILL GO WHEN THEY
                DIE, NOW. WIPING THE SWEAT FROM YOUR
                FOREHEAD YOU BEGIN THE LONG TREK BACK
                HOME. REBUILDING EARTH OUGHT TO BE A
                LOT MORE FUN THAN RUINING IT WAS.
                """);
        put("C5TEXT", """
                CONGRATULATIONS, YOU'VE FOUND THE SECRET
                LEVEL! LOOKS LIKE IT'S BEEN BUILT BY
                HUMANS, RATHER THAN DEMONS. YOU WONDER
                WHO THE INMATES OF THIS CORNER OF HELL
                WILL BE.""");
        put("C6TEXT", """
                CONGRATULATIONS, YOU'VE FOUND THE
                SUPER SECRET LEVEL!  YOU'D BETTER
                BLAZE THROUGH THIS ONE!
                """);
        put("P1TEXT", """
                You gloat over the steaming carcass of the
                Guardian.  With its death, you've wrested
                the Accelerator from the stinking claws
                of Hell.  You relax and glance around the
                room.  Damn!  There was supposed to be at
                least one working prototype, but you can't
                see it. The demons must have taken it.

                You must find the prototype, or all your
                struggles will have been wasted. Keep
                moving, keep fighting, keep killing.
                Oh yes, keep living, too.""");
        put("P2TEXT", """
                Even the deadly Arch-Vile labyrinth could
                not stop you, and you've gotten to the
                prototype Accelerator which is soon
                efficiently and permanently deactivated.

                You're good at that kind of thing.""");
        put("P3TEXT", """
                You've bashed and battered your way into
                the heart of the devil-hive.  Time for a
                Search-and-Destroy mission, aimed at the
                Gatekeeper, whose foul offspring is
                cascading to Earth.  Yeah, he's bad. But
                you know who's worse!

                Grinning evilly, you check your gear, and
                get ready to give the bastard a little Hell
                of your own making!""");
        put("P4TEXT", """
                The Gatekeeper's evil face is splattered
                all over the place.  As its tattered corpse
                collapses, an inverted Gate forms and
                sucks down the shards of the last
                prototype Accelerator, not to mention the
                few remaining demons.  You're done. Hell
                has gone back to pounding bad dead folks\s
                instead of good live ones.  Remember to
                tell your grandkids to put a rocket
                launcher in your coffin. If you go to Hell
                when you die, you'll need it for some
                final cleaning-up ...""");
        put("P5TEXT", """
                You've found the second-hardest level we
                got. Hope you have a saved game a level or
                two previous.  If not, be prepared to die
                aplenty. For master marines only.""");
        put("P6TEXT", """
                Betcha wondered just what WAS the hardest
                level we had ready for ya?  Now you know.
                No one gets out alive.""");
        put("T1TEXT", """
                You've fought your way out of the infested
                experimental labs.   It seems that UAC has
                once again gulped it down.  With their
                high turnover, it must be hard for poor
                old UAC to buy corporate health insurance
                nowadays..

                Ahead lies the military complex, now
                swarming with diseased horrors hot to get
                their teeth into you. With luck, the
                complex still has some warlike ordnance
                laying around.""");
        put("T2TEXT", """
                You hear the grinding of heavy machinery
                ahead.  You sure hope they're not stamping
                out new hellspawn, but you're ready to
                ream out a whole herd if you have to.
                They might be planning a blood feast, but
                you feel about as mean as two thousand
                maniacs packed into one mad killer.

                You don't plan to go down easy.""");
        put("T3TEXT", """
                The vista opening ahead looks real damn
                familiar. Smells familiar, too -- like
                fried excrement. You didn't like this
                place before, and you sure as hell ain't
                planning to like it now. The more you
                brood on it, the madder you get.
                Hefting your gun, an evil grin trickles
                onto your face. Time to take some names.""");
        put("T4TEXT", """
                Suddenly, all is silent, from one horizon
                to the other. The agonizing echo of Hell
                fades away, the nightmare sky turns to
                blue, the heaps of monster corpses start\s
                to evaporate along with the evil stench\s
                that filled the air. Jeeze, maybe you've
                done it. Have you really won?

                Something rumbles in the distance.
                A blue light begins to glow inside the
                ruined skull of the demon-spitter.""");
        put("T5TEXT", """
                What now? Looks totally different. Kind
                of like King Tut's condo. Well,
                whatever's here can't be any worse
                than usual. Can it?  Or maybe it's best
                to let sleeping gods lie..""");
        put("T6TEXT", """
                Time for a vacation. You've burst the
                bowels of hell and by golly you're ready
                for a break. You mutter to yourself,
                Maybe someone else can kick Hell's ass
                next time around. Ahead lies a quiet town,
                with peaceful flowing water, quaint
                buildings, and presumably no Hellspawn.

                As you step off the transport, you hear
                the stomp of a cyberdemon's iron shoe.""");
        put("CC_ZOMBIE", "ZOMBIEMAN");
        put("CC_SHOTGUN", "SHOTGUN GUY");
        put("CC_HEAVY", "HEAVY WEAPON DUDE");
        put("CC_IMP", "IMP");
        put("CC_DEMON", "DEMON");
        put("CC_LOST", "LOST SOUL");
        put("CC_CACO", "CACODEMON");
        put("CC_HELL", "HELL KNIGHT");
        put("CC_BARON", "BARON OF HELL");
        put("CC_ARACH", "ARACHNOTRON");
        put("CC_PAIN", "PAIN ELEMENTAL");
        put("CC_REVEN", "REVENANT");
        put("CC_MANCU", "MANCUBUS");
        put("CC_ARCH", "ARCH-VILE");
        put("CC_SPIDER", "THE SPIDER MASTERMIND");
        put("CC_CYBER", "THE CYBERDEMON");
        put("CC_HERO", "OUR HERO");
        put("BGFLATE1", "FLOOR4_8");
        put("BGFLATE2", "SFLR6_1");
        put("BGFLATE3", "MFLR8_4");
        put("BGFLATE4", "MFLR8_3");
        put("BGFLAT06", "SLIME16");
        put("BGFLAT11", "RROCK14");
        put("BGFLAT20", "RROCK07");
        put("BGFLAT30", "RROCK17");
        put("BGFLAT15", "RROCK13");
        put("BGFLAT31", "RROCK19");
        put("BGCASTCALL", "BOSSBACK");
    }
}
