package com.openggf.mods.code;

import com.openggf.mods.ModManifest;

import java.io.IOException;

/** The normal owner transaction registers declared campaign data without loading creator classes. */
public final class ModCampaignRegistration {
    private ModCampaignRegistration() { }

    /**
     * Runs the registration of a mod without code and drops the result, so that a package which could
     * never be switched on is refused before it is installed. Needs no ROM and publishes nothing.
     */
    public static void verify(ModManifest manifest, com.openggf.io.ModAssetRoot assets) throws IOException {
        var context = new ModContext(manifest.id(), manifest.baseGame(), assets, manifest.insertAfter(),
                manifest.type() == com.openggf.mods.ModType.STANDALONE);
        try {
            manifest.artOverrides().forEach((key, path) ->
                    context.registerManifestArtOverride(key, new BakedSheetRef(path)));
            register(manifest, context);
            context.freeze().prepareObjectArt(assets).prepareZones(assets);
        } catch (ModRegistrationException | IllegalArgumentException refused) {
            throw new IOException(refused.getMessage(), refused);
        }
    }

    public static void register(ModManifest manifest, ModContext context) throws IOException {
        if (manifest.campaign() == null) return;
        var campaign = ModCampaignDefinition.read(context.modAssets(), manifest.campaign(), manifest.baseGame());
        for (var target : manifest.sfxOverrides().keySet()) {
            if (target.act() > campaign.levels().size()) {
                throw new IOException("Sound effect refers to a missing act: " + target.key());
            }
        }
        var definitions = campaign.validateLevels(context.modAssets());
        var scenes = new java.util.LinkedHashSet<String>();
        for (var definition : definitions) for (var object : definition.objects()) {
            if (object.authoredProperties() instanceof com.openggf.level.objects.authored.AuthoredObjectProperties.StageplayTrigger trigger) {
                if (!trigger.blocking()) throw new IOException("Authored Stageplay requires blocking playback: " + trigger.resource());
                scenes.add(trigger.resource());
            }
        }
        AuthoredStageplayServices.register(context, java.util.List.copyOf(scenes));
        context.registerZone(campaign.contribution(manifest.insertAfter()));
    }
}
