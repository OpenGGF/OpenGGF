package com.openggf.tools.modsdk;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;

/**
 * Writes {@code air-template-sprites.txt}, which lets {@code ggfmod import-air} leave out sprites that a mod
 * copied unchanged from A.I.R.'s modding template. The file holds hashes only, never pictures.
 *
 * <p>Give it a folder holding an empty {@code mod.json} ({@code {}}) and the template's {@code sprites}
 * folder, from {@code Oxygen/sonic3air/_master_image_template/doc/modding} in A.I.R.'s source.
 */
final class AirTemplateFingerprints {
    private static final Path RESOURCE = Path.of("src/main/resources/com/openggf/tools/modsdk/air-template-sprites.txt");

    private AirTemplateFingerprints() { }

    public static void main(String[] args) throws Exception {
        var fingerprints = new TreeSet<String>();
        try (AirMod template = AirMod.open(Path.of(args[0]))) {
            for (boolean inColour : new boolean[] {false, true}) {
                AirSprites sprites = AirSprites.read(template, inColour);
                if (!sprites.broken.isEmpty() || !sprites.absent.isEmpty())
                    throw new IllegalStateException("Unreadable template sprites: " + sprites.broken + sprites.absent);
                sprites.pictures.values().stream().filter(picture -> !picture.blank())
                        .forEach(picture -> fingerprints.add(picture.fingerprint()));
            }
        }
        Files.writeString(RESOURCE, """
                # The first 8 bytes of a SHA-256 for each sprite in Sonic 3 A.I.R.'s modding template.
                # Written by AirTemplateFingerprints from sonic3air commit %s.
                """.formatted(args[1]) + String.join("\n", fingerprints) + "\n");
        System.out.println(fingerprints.size() + " fingerprints");
    }
}
