package com.openggf.game.soniccd;

import com.openggf.game.GameServices;
import com.openggf.game.dataselect.DataSelectAction;
import com.openggf.game.dataselect.DataSelectDestination;
import com.openggf.game.dataselect.DataSelectHostProfile;
import com.openggf.game.dataselect.HostSlotPreview;
import com.openggf.game.internal.HostedDataSelect;
import com.openggf.game.save.SaveSlotState;
import com.openggf.game.save.SaveSlotSummary;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.soniccd.audio.CdSubCpuAudio;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.soniccd.special.CdSpecialStageAssets;
import com.openggf.game.soniccd.title.CdTitleScreen;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.IntStream;

/** The borrowed presentation describes CD's single native campaign checkpoint. */
final class CdDataSelect implements DataSelectHostProfile, HostedDataSelect {
    static final int CONTINUE_ACT = 0;
    private final CdSceneCoordinator scenes;
    private final CdTitleScreen title;
    private final Supplier<CdDiscDataSource> disc;

    CdDataSelect(CdSceneCoordinator scenes, CdTitleScreen title, Supplier<CdDiscDataSource> disc) {
        this.scenes = scenes;
        this.title = title;
        this.disc = disc;
    }

    @Override public String gameCode() { return "scd"; }

    @Override public int slotCount() { return 1; }

    @Override
    public List<SelectedTeam> builtInTeams() {
        var config = GameServices.configuration();
        return List.of(new SelectedTeam(ActiveGameplayTeamResolver.resolveMainCharacterCode(config),
                ActiveGameplayTeamResolver.resolveSidekicks(config)));
    }

    @Override public SaveSlotSummary summarizeFreshSlot(int slot) { return SaveSlotSummary.empty(slot); }

    @Override
    public boolean isPayloadValid(Map<String, Object> payload) {
        return payload.get("zone") instanceof Integer zone && zone >= 0 && zone < CdZone.values().length
                && Integer.valueOf(CONTINUE_ACT).equals(payload.get("act"));
    }

    @Override
    public HostSlotPreview resolveSlotPreview(Map<String, Object> payload) {
        return payload.get("zone") instanceof Integer zone ? HostSlotPreview.numberedZone(zone + 1) : null;
    }

    @Override
    public int resolveSelectedSlotIconIndex(Map<String, Object> payload, DataSelectDestination clearDestination) {
        return isPayloadValid(payload) ? (int) payload.get("zone") : -1;
    }

    @Override public boolean requestedFromTitle() { return title.dataSelectRequested(); }

    @Override
    public SaveSlotSummary summarize(int slot) {
        var ram = scenes.flow().backupRam();
        if (ram.saveDisabled()) return SaveSlotSummary.unavailable(slot);
        var save = ram.readVariables();
        int zone = save.savedLevel() >>> 8;
        if (zone >= CdZone.values().length) return SaveSlotSummary.unavailable(slot);
        if (zone == 0 && save.goodFutures() == 0 && save.timeStones() == 0) {
            return SaveSlotSummary.empty(slot);
        }
        var team = builtInTeams().getFirst();
        return new SaveSlotSummary(slot, SaveSlotState.VALID, Map.of(
                "zone", zone, "act", CONTINUE_ACT, "period", CdPeriod.PRESENT.name(), "lives", 3,
                "timeStones", save.timeStones(), "goodFutures", save.goodFutures(),
                "mainCharacter", team.mainCharacter(), "sidekicks", team.sidekicks()));
    }

    @Override
    public void delete(int slot) {
        scenes.flow().deleteCampaignCheckpoint();
    }

    @Override
    public List<Integer> collectibleIndices(Map<String, Object> payload) {
        int stones = payload.get("timeStones") instanceof Integer mask ? mask : 0;
        return IntStream.range(0, CdSpecialStageAssets.TIME_STONE_COUNT)
                .filter(bit -> (stones & (1 << bit)) != 0).boxed().toList();
    }

    @Override
    public CollectibleArt collectibleArt(int iconSize) throws IOException {
        return CdSpecialStageAssets.load(disc.get()).timeStoneIcons(iconSize);
    }

    @Override
    public void stopTitleMusic() {
        GameServices.audio().playMusic(CdSubCpuAudio.commandId("SCMD_STOPCDDA"));
    }

    @Override
    public DataSelectDestination start(DataSelectAction action) {
        var stage = scenes.startFromDataSelect(action.type());
        return new DataSelectDestination(SonicCdZoneRegistry.zoneIndex(stage), SonicCdZoneRegistry.actIndex(stage));
    }
}
