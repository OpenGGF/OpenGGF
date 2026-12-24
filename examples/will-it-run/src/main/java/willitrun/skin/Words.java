// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

/** The message line, for what the pickups now look like. */
final class Words {
    private Words() { }

    static String instead(String text) {
        return switch (text) {
            case "Picked up a health bonus." -> "Got a ring!";
            case "Picked up an armor bonus." -> "Got a starpost light.";
            case "Picked up a stimpack." -> "Got three rings!";
            case "Picked up a medikit." -> "Super ring!";
            case "Picked up a medikit that you REALLY need!" -> "Super ring! Just in time.";
            case "Picked up the armor." -> "Shield!";
            case "Picked up the MegaArmor!" -> "Blue shield!";
            case "Supercharge!" -> "Giant blue sphere!";
            case "MegaSphere!" -> "Perfect!";
            case "Invulnerability!" -> "Invincible!";
            case "Berserk!" -> "Speed shoes!";
            case "Partial Invisibility" -> "Hard to see";
            case "Radiation Shielding Suit" -> "Bubble shield: the floor can't hurt you";
            case "Computer Area Map" -> "The whole map!";
            case "Light Amplification Visor" -> "Bright lights";
            case "Picked up a clip." -> "Got some sparks.";
            case "Picked up a box of bullets." -> "Lightning monitor!";
            case "Picked up 4 shotgun shells." -> "Got a few flames.";
            case "Picked up a box of shotgun shells." -> "Fire monitor!";
            case "Picked up a rocket." -> "Got a bouncing ball.";
            case "Picked up a box of rockets." -> "Super monitor!";
            case "Picked up an energy cell." -> "Got a blue sphere.";
            case "Picked up an energy cell pack." -> "Three blue spheres!";
            case "Picked up a backpack full of ammo!" -> "Extra life! You can carry twice as much.";
            case "You got the shotgun!" -> "Fire shield!";
            case "You got the super shotgun!" -> "A double fire shield!";
            case "You got the chaingun!" -> "Lightning shield!";
            case "You got the rocket launcher!" -> "Bouncing balls!";
            case "You got the plasma gun!" -> "Bubble shield!";
            case "You got the BFG9000!  Oh, yes." -> "Super Sonic!  Oh, yes.";
            case "A chainsaw!  Find some meat!" -> "Spin dash!  Find some badniks!";
            case "Picked up a blue keycard.", "Picked up a blue skull key." -> "Got the blue Chaos Emerald!";
            case "Picked up a yellow keycard.", "Picked up a yellow skull key." -> "Got the yellow Chaos Emerald!";
            case "Picked up a red keycard.", "Picked up a red skull key." -> "Got the red Chaos Emerald!";
            case "You need a blue key to activate this object", "You need a blue key to open this door" -> "You need the blue Chaos Emerald";
            case "You need a red key to activate this object", "You need a red key to open this door" -> "You need the red Chaos Emerald";
            case "You need a yellow key to activate this object", "You need a yellow key to open this door" -> "You need the yellow Chaos Emerald";
            default -> text;
        };
    }
}
