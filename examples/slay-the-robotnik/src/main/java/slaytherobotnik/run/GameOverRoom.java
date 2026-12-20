package slaytherobotnik.run;

/** The player died. {@code killedById} is the encounter ID (for localisation); {@code killedBy} is its English name. */
public record GameOverRoom(String killedById, String killedBy, int score) implements Room {
}
