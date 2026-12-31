package com.openggf.mods.scene.art;

import com.openggf.mods.scene.RomSpriteRequest;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.platform.HexBytes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Fixed source ranges for the sprite recipes in {@link StockSceneArt}. */
record StockSceneArtSource(int artBytes, int mappingBytes, int dplcBytes, String sha256) {
    // SHA-256 over the named skdisasm art file as stored, then the mapping table and any
    // DPLC table (pointers through the last frame). Use fixed lengths from the stock image
    // so a changed pointer or piece count cannot direct the verification reads.
    static StockSceneArtSource forRecipe(StockSceneArt recipe) {
        return switch (recipe) {
            case S3K_MONITOR -> new StockSceneArtSource(1114, 180, 0,
                    "1eb7b066018c442f2e3c625ba0cfd366c109a4bba1a4b3f715f26125dcf078ee");
            case S3K_AIZ_ROCK -> new StockSceneArtSource(2120, 136, 0,
                    "3c251caecf682c938454f4bcad8fe5b4bccc91277b71851f8f2e6b9bd9d7efee");
            case S3K_BLOOMINATOR -> new StockSceneArtSource(578, 182, 0,
                    "fcd2a904dd78c6f817ae0f17b57ebe1b8bd3b217ea347659ff82c34301d1f762");
            case S3K_RING -> new StockSceneArtSource(572, 84, 0,
                    "b9c83cea4c2790e5296581407468113ba92fdd8857514fae43339e0bf152cf60");
            case S3K_ROBOTNIK_SHIP -> new StockSceneArtSource(1372, 370, 0,
                    "8c79b8b86e5dfcd92c55a4388d245e899986724bdc7b7f07182e2473a92d5b28");
            case S3K_EGG_CAPSULE -> new StockSceneArtSource(1188, 250, 0,
                    "dad21083e30b6fe1a6c94d91863cd016e84edbac764d6f24126be3dc4cfdfdc4");
            case S3K_EXPLOSION -> new StockSceneArtSource(934, 50, 0,
                    "79588f896e0c2088daa44e2c039685181e7c5c9b033ab8022cdca07eb628ecb7");
            case S3K_EGG_ROBO -> new StockSceneArtSource(1378, 134, 0,
                    "f8a2bc99e580c3dcf8e01627beeafe16201a2bd495c2a4b6a244ce09d49eca31");
            case S3K_SNALE_BLASTER -> new StockSceneArtSource(594, 164, 0,
                    "9876cdf4c622787954211ca7906f7e27501f7d16e0357d814cf01865d5e2b237");
            case S3K_MONKEY_DUDE -> new StockSceneArtSource(498, 124, 0,
                    "e4119e7a879ad0f1c0d02c71c6d29078fb22bd381130c23cff43d1dd48880f3e");
            case S3K_BUGGERNAUT -> new StockSceneArtSource(370, 114, 0,
                    "d280254c955b3e141f0ffe19222f1629c08900c110bc2c8f5844d04ecaa3c0bd");
            case S3K_TURBO_SPIKER -> new StockSceneArtSource(1058, 200, 0,
                    "a11e19737c843b3c849692d13b02139ee866431bf07e5162865a75b476276c41");
            case S3K_ORBINAUT -> new StockSceneArtSource(226, 20, 0,
                    "6d3b9281a53be011952ebc8a4b099b6d67b038a88bcd56a2371eec2948d8b021");
            case S3K_BLUE_FLICKY -> new StockSceneArtSource(306, 30, 0,
                    "6faf017bf95c1787c1e442307d8dbc6b18c4640561a0e8899f7efcee86a0f9fd");
            case S3K_DASH_DUST -> new StockSceneArtSource(5952, 238, 164,
                    "37530018f04b55993e1d75377f87de9ba57be0bc838458aaf71c68c123ac138c");
        };
    }

    boolean matches(SceneRomArt rom, RomSpriteRequest request) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(rom.read(request.artAddress(), artBytes));
            digest.update(rom.read(request.mappingAddress(), mappingBytes));
            if (dplcBytes != 0) {
                digest.update(rom.read(request.dplcAddress(), dplcBytes));
            }
            return sha256.equals(HexBytes.format(digest.digest()));
        } catch (IllegalArgumentException | UnsupportedOperationException unavailable) {
            return false;
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
