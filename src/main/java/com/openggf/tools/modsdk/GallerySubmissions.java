package com.openggf.tools.modsdk;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.mods.catalogue.CatalogueFiles;
import com.openggf.mods.catalogue.ModCatalogue.Kind;
import com.openggf.mods.catalogue.ModCatalogue.Listing;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.platform.image.PngCodec;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** The evidence for the human review stays in the submission repository. Publish only the approved fields. */
final class GallerySubmissions {
    private static final ObjectMapper JSON = com.openggf.mods.catalogue.ModCatalogue.mapper();

    private record Review(String sha256, String version, String baseGame, Kind kind, String provenance,
                          String licence, String added, String notes, boolean featured) { }

    private GallerySubmissions() { }

    static List<Listing> prepare(Path root, List<Release> releases, Path previews) throws IOException {
        var expected = new HashSet<String>();
        for (var release : releases) expected.add(release.id());
        try (var folders = Files.newDirectoryStream(root)) {
            for (var folder : folders) {
                if (!expected.remove(folder.getFileName().toString()) || !Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Unexpected listing folder " + folder.getFileName());
            }
        }
        if (!expected.isEmpty()) throw new IOException("Missing listing for " + expected.iterator().next());
        var listings = new ArrayList<Listing>();
        for (var release : releases) {
            Path folder = root.resolve(release.id());
            var names = new HashSet<String>();
            try (var items = Files.newDirectoryStream(folder)) {
                for (var item : items) {
                    if (!Files.isRegularFile(item, LinkOption.NOFOLLOW_LINKS) || names.size() >= 4)
                        throw new IOException("Expected listing.json and up to three regular PNG files");
                    names.add(item.getFileName().toString());
                }
            }
            if (!names.remove("listing.json")) throw new IOException("Missing listing.json for " + release.id());
            var text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(
                    CatalogueFiles.read(folder.resolve("listing.json"), 16 * 1024)));
            var review = JSON.readValue(text.toString(), Review.class);
            if (review == null || !release.sha256().equals(review.sha256()) || !release.version().equals(review.version()))
                throw new IOException("Review digest or version does not match " + release.id());
            if (!release.baseGame().equals(review.baseGame()) || release.kind() != review.kind())
                throw new IOException("Review game or pack kind does not match " + release.id());
            if (review.provenance().isBlank()) throw new IOException("Missing asset provenance for " + release.id());
            var shots = new ArrayList<Screenshot>();
            for (int n = 1; n <= names.size(); n++) {
                String name = n + ".png";
                if (!names.contains(name)) throw new IOException("Number screenshots from 1.png without gaps");
                byte[] bytes = CatalogueFiles.read(folder.resolve(name), Screenshot.MAX_SIZE);
                var info = PngCodec.info(bytes);
                Screenshot.checkDimensions(info.width(), info.height());
                byte[] normalised = PngCodec.encode(PngCodec.decode(bytes));
                var shot = new Screenshot(CatalogueFiles.sha256(normalised), normalised.length, info.width(), info.height());
                Path target = previews.resolve(shot.fileName());
                if (Files.notExists(target)) Files.write(target, normalised, StandardOpenOption.CREATE_NEW);
                shots.add(shot);
            }
            listings.add(new Listing(release.id(), review.featured(), review.added(), review.notes(), review.licence(), shots));
        }
        return List.copyOf(listings);
    }
}
