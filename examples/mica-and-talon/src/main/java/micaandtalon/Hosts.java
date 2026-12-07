package micaandtalon;

import com.openggf.game.CharacterPresentation.Host;

import java.util.Locale;

/** Which art set each native presentation host reads. */
final class Hosts {
    /** Whether a host has a drawn title mascot. Sonic CD's title screen keeps native Sonic for now. */
    static boolean hasTitle(Host host) {
        return host != Host.SCD;
    }

    private Hosts() { }

    /**
     * The file prefix of a host's HUD icon, 1-up face and sign poses. Sonic CD's lives icon and 1-up
     * face are 16x16 like Sonic 1's, and its 48x32 sign face and 32x32 spin poses match Sonic 1's
     * board, so it reuses those drawings; each sign backing is re-matched to the CD palette at draw time.
     */
    static String art(Host host) {
        return host == Host.SCD ? "s1" : host.name().toLowerCase(Locale.ROOT);
    }
}
