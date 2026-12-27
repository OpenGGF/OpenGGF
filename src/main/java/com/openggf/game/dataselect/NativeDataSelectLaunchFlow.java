package com.openggf.game.dataselect;

import com.openggf.GameLoop;
import com.openggf.game.CharacterKey;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameMode;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.ZoneKey;
import com.openggf.game.internal.HostedDataSelect;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.patch.GameplayTeamAvailability;
import com.openggf.game.patch.ModuleResolutionService;
import com.openggf.game.save.*;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.SessionManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Native save-menu launch owner shared by the window and headless presentation hosts. */
public final class NativeDataSelectLaunchFlow {
    private NativeDataSelectLaunchFlow() { }

    /** Platform-specific error routing and manager attachment; gameplay/save decisions stay here. */
    public interface Host {
        ModuleResolutionService.PreparedLaunch prepareLaunch();
        GameModule resolve(ModuleResolutionService.PreparedLaunch launch, GameModule root,
                           GameplayLaunchRequest request);
        /** Explicit host-owned development registrations outside the installed catalogue. */
        default List<String> additionalMainCharacters() { return List.of(); }
        void initialize(GameplayModeContext gameplay);
        RuntimeException unavailableCharacter(String owner, String message, RuntimeException cause);
    }

    public static void launch(DataSelectAction action, EngineContext services, GameLoop loop, Host host) {
        SessionSaveRequests.flushPendingSaves();
        GameModule module = SessionManager.requireCurrentGameModule();
        var hosted = module.getGameService(HostedDataSelect.class);
        Map<String, Object> payload = null;
        if (hosted == null) {
            var saves = new SaveManager(SavePaths.root());
            payload = loadPayload(module, action, saves);
            requireSlotMatchesSelection(module, action, saves, payload);
        }
        SaveSessionContext save = hosted == null ? saveContext(module, action, payload)
                : SaveSessionContext.noSave(module.getGameCode(), action.team(), action.zone(), action.act());
        String game = SessionManager.getCurrentWorldSession().rootGameModule().getGameId().code();
        var prepared = host.prepareLaunch();
        List<String> available = new ArrayList<>(stockCharacters(game));
        available.addAll(services.moduleResolutionService().availableMainCharacters(prepared, game));
        available.addAll(host.additionalMainCharacters());
        var plan = CrossGameFeatureInternalAccess.customTeam();
        if (plan != null) {
            save = customLaunchContext(save, available, plan);
            available.addAll(plan.teamCodes());
        } else if (CrossGameFeatureProvider.isActive()) {
            var donation = services.crossGameFeatures();
            available.addAll(stockCharacters(donation.getDonorGameId()));
            available.removeIf(code -> !CrossGameFeatureInternalAccess.allowsHostedDonorCharacter(donation, code));
        }
        var frontendPatterns = com.openggf.game.internal.FrontendPatternHandoffAccess.capture(
                SessionManager.getCurrentGameplayMode());
        GameplayModeContext gameplay = openSession(save, available, prepared, host);
        if (gameplay == null) return;
        host.initialize(gameplay);
        com.openggf.game.internal.FrontendPatternHandoffAccess.transfer(frontendPatterns, gameplay);
        var destination = hosted == null ? new DataSelectDestination(action.zone(), action.act()) : hosted.start(action);
        if (hosted != null) gameplay.getGameStateManager().startNewGameFromTitle();
        try {
            gameplay.getLevelManager().loadZoneAndActForFreshRuntime(destination.zone(), destination.act());
        } catch (IOException failure) {
            throw new IllegalStateException("Failed to load " + destination + " from data select", failure);
        }
        com.openggf.game.internal.FrontendPatternHandoffAccess.installed(gameplay);
        restoreProgress(gameplay, payload);
        loop.setGameMode(GameMode.LEVEL);
        if (hosted == null) {
            com.openggf.level.NativeLevelLoadAccess.afterCompletion(gameplay.getLevelManager(),
                    () -> saveReason(action.type()).ifPresent(loop::requestSaveForCurrentSession));
        }
    }

    /**
     * A saved roster takes precedence if each foreign member has the right source at that
     * position. Otherwise use the configured team for this run as a unit. A launch-only
     * projection keeps the original slot team on autosave and never shifts donor positions.
     */
    static SaveSessionContext customLaunchContext(SaveSessionContext save, List<String> available,
                                                  DonationPlan plan) {
        var saved = save.selectedTeam();
        var requested = new ArrayList<String>();
        requested.add(saved.mainCharacter());
        requested.addAll(saved.sidekicks());
        var members = plan.members();
        var nativeCharacters = DonationPlan.stockCharacters(plan.host());
        for (int slot = 0; slot < requested.size(); slot++) {
            String code = requested.get(slot);
            // An extra built-in main (e.g. KiS2) cannot activate its patch as a follower.
            boolean hostSuppliesRole = slot == 0 || code.contains(":") || nativeCharacters.contains(code);
            if (hostSuppliesRole && available.contains(code)) continue;
            if (slot >= members.size() || !members.get(slot).character().persisted().equals(code)) {
                var team = new GameplayLaunchTeam(members.getFirst().character(),
                        members.stream().skip(1).map(m -> m.character()).toList());
                return SaveSessionLaunchTeamAccess.withLaunchTeam(save, team);
            }
        }
        return save;
    }

    public static GameplayModeContext openSession(SaveSessionContext save, List<String> available,
            ModuleResolutionService.PreparedLaunch prepared, Host host) {
        var previous = SessionManager.getCurrentWorldSession();
        GameModule root = previous.rootGameModule();
        var dataSource = previous.getDataSource();
        String game = root.getGameId().code();
        SaveSessionContext sanitized = GameplayTeamAvailability.sanitizeForLaunch(save, game, available);
        SelectedTeam team = sanitized.selectedTeam();
        GameModule resolved = host.resolve(prepared, root,
                new GameplayLaunchRequest(game, team.mainCharacter(), team.sidekicks()));
        if (resolved == null) return null;
        ZoneKey destination = resolved.getZoneRegistry().zoneKey(sanitized.startZone());
        GameplayLaunchTeam launchTeam = resolved.getGameplayPolicyProvider().launchTeam(destination)
                .orElseGet(() -> new GameplayLaunchTeam(character(team.mainCharacter()),
                        team.sidekicks().stream().map(NativeDataSelectLaunchFlow::character).toList()));
        SaveSessionContext launchContext;
        try {
            launchContext = GameplayTeamAvailability.requireForLaunch(sanitized, launchTeam,
                    resolved.getPlayableCharacterRegistry());
        } catch (GameplayTeamBootstrap.UnavailableRequiredCharacter unavailable) {
            String owner = destination instanceof ZoneKey.Mod mod ? mod.ownerModId()
                    : unavailable.key().ownerModId().orElse("engine");
            throw host.unavailableCharacter(owner, unavailable.getMessage(), unavailable);
        }
        return SessionManager.openGameplaySession(root, resolved, dataSource, launchContext);
    }

    public static void loadAvailableTeams(DataSelectSessionController controller, String extraTeams) {
        var plan = CrossGameFeatureInternalAccess.customTeam();
        if (plan != null) {
            var codes = plan.teamCodes();
            controller.useConfiguredTeam(new SelectedTeam(codes.getFirst(), codes.subList(1, codes.size())));
            return;
        }
        var registered = registeredTeams();
        if (CrossGameFeatureProvider.isActive()) {
            var donation = GameServices.crossGameFeatures();
            controller.loadAvailableTeams(extraTeams, registered,
                    code -> CrossGameFeatureInternalAccess.allowsHostedDonorCharacter(donation, code));
        } else {
            controller.loadAvailableTeams(extraTeams, registered, code -> true);
        }
    }

    private static List<SelectedTeam> registeredTeams() {
        var world = SessionManager.getCurrentWorldSession();
        // A hosted campaign takes its team from Game Setup, including on a fresh slot.
        if (world == null || world.getGameModule().getGameService(HostedDataSelect.class) != null) {
            return List.of();
        }
        var registry = world.getPlayableCharacterRegistry();
        boolean allowSidekicks = GameplayTeamBootstrap.sidekicksAvailable(world.getGameModule());
        List<SelectedTeam> teams = new ArrayList<>();
        for (var definition : registry.definitions().values()) {
            if (definition.key().isBuiltin()) continue;
            String main = definition.key().persisted();
            var partner = definition.defaultSidekick();
            if (allowSidekicks && partner != null && registry.find(partner).isPresent()) {
                teams.add(new SelectedTeam(main, List.of(partner.persisted())));
            }
            teams.add(new SelectedTeam(main, List.of()));
        }
        return teams;
    }

    public static List<String> stockCharacters(String game) {
        return switch (game) {
            case "s1" -> List.of("sonic");
            case "s2" -> List.of("sonic", "tails");
            case "s3k" -> List.of("sonic", "tails", "knuckles");
            default -> List.of("sonic");
        };
    }

    private static CharacterKey character(String persisted) {
        String canonical = persisted.equalsIgnoreCase("sonic") || persisted.equalsIgnoreCase("tails")
                || persisted.equalsIgnoreCase("knuckles") ? persisted.toLowerCase(java.util.Locale.ROOT) : persisted;
        return CharacterKey.parsePersisted(canonical);
    }

    public static Optional<SaveReason> saveReason(DataSelectActionType type) {
        return switch (type) {
            case NEW_SLOT_START -> Optional.of(SaveReason.NEW_SLOT_START);
            case LOAD_SLOT -> Optional.of(SaveReason.EXISTING_SLOT_LOAD);
            case CLEAR_RESTART -> Optional.of(SaveReason.CLEAR_RESTART_COMMIT);
            case NONE, NO_SAVE_START, DELETE_SLOT -> Optional.empty();
        };
    }

    public static SaveSessionContext saveContext(GameModule module, DataSelectAction action,
                                                 Map<String, Object> payload) {
        SelectedTeam team = payload == null ? action.team() : teamFromPayload(payload, action.team());
        // A missing mod zone resolves to a stock start. Keep that fallback playable
        // without letting the launch commit or later autosaves replace the mod slot.
        boolean fallback = action.type() == DataSelectActionType.LOAD_SLOT && payload != null
                && payload.get("savedZone") instanceof Map<?, ?> tagged
                && tagged.containsKey("mod")
                && module.getZoneRegistry().zoneKey(action.zone()) instanceof ZoneKey.Stock;
        SaveSessionContext context = action.slot() > 0 && !fallback
                ? SaveSessionContext.forSlot(module.getGameCode(), action.slot(), team, action.zone(), action.act())
                : SaveSessionContext.noSave(module.getGameCode(), team, action.zone(), action.act());
        if (payload != null && Boolean.TRUE.equals(payload.get("clear"))) context.markClear();
        return context;
    }

    public static Map<String, Object> loadPayload(GameModule module, DataSelectAction action, SaveManager saves) {
        if (action.slot() <= 0) return null;
        return switch (action.type()) {
            case LOAD_SLOT, CLEAR_RESTART -> {
                try {
                    SaveSlotSummary summary = saves.readSlotSummary(module.getGameCode(), action.slot());
                    yield summary.isLoadable() ? summary.payload() : null;
                } catch (IOException failure) {
                    throw new IllegalStateException("Failed to read save slot " + action.slot()
                            + " for data select launch", failure);
                }
            }
            case NONE, NO_SAVE_START, NEW_SLOT_START, DELETE_SLOT -> null;
        };
    }

    /**
     * The menu chose this action from a summary read earlier. A slot-backed
     * launch commits a save as soon as its level loads, so it must not start
     * unless the slot still holds what the menu offered: a Continue or Clear
     * Restart needs a valid payload, and a new game needs an empty slot.
     * Otherwise the launch commit would replace real progress with defaults.
     * The failure reaches GameLoop before any session opens, and it restores
     * Data Select with its load-failure message.
     */
    private static void requireSlotMatchesSelection(GameModule module, DataSelectAction action,
                                                    SaveManager saves, Map<String, Object> payload) {
        if (action.slot() <= 0) return;
        switch (action.type()) {
            case LOAD_SLOT, CLEAR_RESTART -> {
                if (payload == null || !matchesSelection(module.getDataSelectHostProfile(), action, payload)) {
                    throw new IllegalStateException("Save slot " + action.slot()
                            + " is unavailable or has changed since selection");
                }
            }
            case NEW_SLOT_START -> {
                SaveSlotState state;
                try {
                    state = saves.readSlotSummary(module.getGameCode(), action.slot()).state();
                } catch (IOException failure) {
                    throw new IllegalStateException("Failed to read save slot " + action.slot()
                            + " for data select launch", failure);
                }
                if (state != SaveSlotState.EMPTY) {
                    throw new IllegalStateException("Save slot " + action.slot()
                            + " is no longer empty (" + state + ")");
                }
            }
            case NONE, NO_SAVE_START, DELETE_SLOT -> { }
        }
    }

    // A successful read and matching hash do not rule out a newer save.
    // Taking the old destination with the new progress would write the
    // player back to the earlier act on the first save after loading.
    private static boolean matchesSelection(DataSelectHostProfile profile, DataSelectAction action,
                                            Map<String, Object> payload) {
        if (profile == null) return true;
        if (!profile.isPayloadValid(payload) || !SavePayloadReader.readTeam(payload).equals(action.team())) {
            return false;
        }
        var destination = new DataSelectDestination(action.zone(), action.act());
        if (action.type() == DataSelectActionType.CLEAR_RESTART) {
            return Boolean.TRUE.equals(payload.get("clear"))
                    && profile.clearRestartDestinations(payload).contains(destination);
        }
        return !Boolean.TRUE.equals(payload.get("clear"))
                && destination.equals(profile.resolveLoadDestination(payload));
    }

    public static void restoreProgress(GameplayModeContext gameplay, Map<String, Object> payload) {
        if (gameplay == null || payload == null) return;
        var state = gameplay.getGameStateManager();
        int lives = integer(payload, "lives", state.getLives());
        int continues = integer(payload, "continues", state.getContinues());
        var provider = gameplay.getWorldSession() == null ? null
                : gameplay.getWorldSession().getGameModule().getSaveSnapshotProvider();
        if (provider == null || !provider.restoreProgress(state, lives, continues, payload)) {
            state.restoreSaveProgress(lives, continues, integers(payload.get("chaosEmeralds")),
                    integers(payload.get("superEmeralds")),
                    payload.get("emeraldsConverted") instanceof Boolean converted ? converted : null);
        }
    }

    private static SelectedTeam teamFromPayload(Map<String, Object> payload, SelectedTeam fallback) {
        if (!(payload.get("mainCharacter") instanceof String main)) return fallback;
        Object raw = payload.get("sidekicks");
        return new SelectedTeam(main, raw instanceof List<?> list
                ? list.stream().map(String::valueOf).toList() : List.of());
    }

    private static int integer(Map<String, Object> payload, String key, int fallback) {
        return payload.get(key) instanceof Number value ? value.intValue() : fallback;
    }

    private static List<Integer> integers(Object raw) {
        if (!(raw instanceof List<?> list)) return List.of();
        return list.stream().filter(Number.class::isInstance).map(Number.class::cast).map(Number::intValue).toList();
    }
}
