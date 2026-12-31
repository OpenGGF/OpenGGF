package com.openggf.mods.catalogue;

import com.openggf.io.ModAssetRoot;
import com.openggf.mods.catalogue.ModCatalogue.Kind;
import com.openggf.mods.catalogue.ModCatalogue.Official;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** An official feed in a folder, signed with keys made for one test, for boots which read it as a player's would. */
public final class SignedFeed implements AutoCloseable {
    private static final List<String> SETTINGS = List.of("url", "directory", "listKeys", "codeKeys");
    private final Path directory;
    private final KeyPair list, code;
    private int revision;
    private final List<String> withdrawn = new ArrayList<>();

    public SignedFeed(Path directory) throws Exception {
        this.directory = directory;
        var keys = KeyPairGenerator.getInstance("Ed25519");
        list = keys.generateKeyPair();
        code = keys.generateKeyPair();
        Files.createDirectories(directory.resolve("packages"));
        Files.createDirectories(directory.resolve("previews"));
        CatalogueClient.marketTest = true;
        System.setProperty("openggf.marketplace.directory", directory.toString());
        System.setProperty("openggf.marketplace.listKeys", encoded(list));
        System.setProperty("openggf.marketplace.codeKeys", encoded(code));
    }

    /** Takes effect in the next published list. */
    public void withdraw(Path jar) throws Exception { withdrawn.add(CatalogueFiles.sha256(Files.readAllBytes(jar))); }

    public void publish(Path... jars) throws Exception {
        byte[] picture = PngCodec.encode(PixelImage.blank(104, 60));
        var cover = new Screenshot(CatalogueFiles.sha256(picture), picture.length, 104, 60);
        Files.write(directory.resolve("previews").resolve(cover.fileName()), picture);
        var releases = new ArrayList<Release>();
        var details = new ArrayList<Official>();
        for (Path jar : jars) {
            Release release;
            try (var assets = ModAssetRoot.jar(jar.getParent(), jar, CataloguePack.LIMITS, Files.size(jar))) {
                release = CataloguePack.validate(assets, CataloguePack.Check.INSTALL, Kind.GAME).release();
            }
            releases.add(release);
            details.add(new Official(release.id(), "0.8.1", Map.of(), Map.of(), "", cover, Base64.getEncoder().encodeToString(
                    sign(code, Official.statement(release, "0.8.1", Map.of(), Map.of(), "")))));
            Files.copy(jar, directory.resolve("packages").resolve(release.fileName()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        byte[] json = new ModCatalogue(ModCatalogue.OFFICIAL_FORMAT, ++revision, soon(), releases, withdrawn, List.of(), details).encode();
        Files.write(directory.resolve(CatalogueVerifier.INDEX), json);
        Files.write(directory.resolve(CatalogueVerifier.SIGNATURE), sign(list, json));
    }

    private static String encoded(KeyPair pair) {
        return Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
    }

    private static byte[] sign(KeyPair key, byte[] bytes) throws Exception {
        var signer = Signature.getInstance("Ed25519");
        signer.initSign(key.getPrivate());
        signer.update(bytes);
        return signer.sign();
    }

    /** Fills the ordinary data feed too, with a key of its own. */
    public void publishData(Path... jars) throws Exception {
        Path data = directory.resolveSibling(directory.getFileName() + "-data");
        Files.createDirectories(data.resolve("packages"));
        var key = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        var releases = new ArrayList<Release>();
        for (Path jar : jars) {
            try (var assets = ModAssetRoot.jar(jar.getParent(), jar)) { releases.add(CataloguePack.inspect(assets)); }
            Files.copy(jar, data.resolve("packages").resolve(releases.getLast().fileName()));
        }
        byte[] json = new ModCatalogue(ModCatalogue.FORMAT, 1, soon(), releases, List.of()).encode();
        Files.write(data.resolve(CatalogueVerifier.INDEX), json);
        Files.write(data.resolve(CatalogueVerifier.SIGNATURE), sign(key, json));
        System.setProperty(CatalogueClient.DIRECTORY_PROPERTY, data.toString());
        System.setProperty(CatalogueClient.KEY_PROPERTY, encoded(key));
    }

    private static String soon() {
        return Instant.now().plusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString();
    }

    private final Set<String> heldBack = FormerlyBundled.heldBack;

    /** Mods which this build can't offer yet, until the feed is closed. */
    public void holdBack(String... ids) { FormerlyBundled.heldBack = Set.of(ids); }

    /** What a build without a marketplace does, whatever the checked-in settings are. */
    public void turnOff() {
        close();
        System.setProperty("openggf.marketplace.url", "");
    }

    @Override public void close() {
        CatalogueClient.marketTest = false;
        FormerlyBundled.heldBack = heldBack;
        System.clearProperty(CatalogueClient.DIRECTORY_PROPERTY);
        System.clearProperty(CatalogueClient.KEY_PROPERTY);
        for (String name : SETTINGS) System.clearProperty("openggf.marketplace." + name);
    }
}
