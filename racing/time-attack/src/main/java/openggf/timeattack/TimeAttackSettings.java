package openggf.timeattack;

import com.openggf.mods.ModStorage;
import com.openggf.mods.run.CharacterLooks;
import com.openggf.net.identity.DisplayNames;
import com.openggf.net.identity.PlayerAppearance;
import com.openggf.net.protocol.ReadyRules;
import com.openggf.net.protocol.ChatMode;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The Time Attack mod's own settings (the engine has no {@code timeAttack.*} keys): the port for
 * player-hosted rooms, the last LAN invite, the multiplayer display name and look, the master
 * server choice ({@link MasterSelection}) and its development-only trust-all switch, the
 * multiplayer minimap and the ready rule for rooms this player owns.
 *
 * <p>The master server is stored as {@code masterMode} ({@code default}, {@code custom} or
 * {@code off}) plus the last custom text {@code masterCustom}. The build default host is supplied
 * by the running build ({@link #setBuildDefaultMaster}) and is never written to the file.
 *
 * <p>The display name is stored canonical ({@link DisplayNames#sanitize}), as hosts require. The
 * look is a base colour ({@code lookBase}, the name and ghost colour; empty for the stock look)
 * and, per {@code game:character}, an optional custom palette ({@code lookPalette.s3k:sonic}).
 * Without a custom palette a character's body ramp follows the base colour
 * ({@link CharacterLooks#withBaseColour}); see {@link #appearanceFor}.
 *
 * <p>Custom round-end vote pools are per game: {@code votePool.<game>.<n>=<zone:act>,...|<name>}
 * (numbered from 1 in the order the owner created them) and the pool hosted rooms use,
 * {@code votePoolChoice.<game>=<name>} (absent or empty for the game's default pool). See
 * {@link VotePool}.
 *
 * <p>Stored as UTF-8 {@code key=value} lines in the mod's private storage file
 * {@value #FILE_NAME}; unknown keys and unreadable values fall back to the defaults.
 */
public final class TimeAttackSettings {
    /** Storage file name inside the mod's private storage. */
    public static final String FILE_NAME = "settings.txt";
    private static final String RECOVERY_FILE = "settings-recovered.txt";
    public static final int DEFAULT_HOST_PORT = 27888;
    /** Longest accepted text value (a full IPv6 LAN invite fits in 192 characters). */
    public static final int MAX_TEXT_LENGTH = 192;
    /** Most custom palettes kept, so a hand-edited file cannot grow the settings without bound. */
    public static final int MAX_CUSTOM_PALETTES = 64;
    /** Most custom vote pools kept per game. */
    public static final int MAX_VOTE_POOLS_PER_GAME = 8;

    private int retryKey = com.openggf.mods.scene.SceneKeys.R;
    private int hostPort = DEFAULT_HOST_PORT;
    private String displayName = "";
    private String masterMode = "default";
    private String masterCustom = "";
    /** The running build's default master address; never persisted. */
    private String buildDefaultMaster = "";
    private boolean masterTrustInsecure;
    private boolean minimap = true;
    private ReadyRules readyRule = ReadyRules.DEFAULT_BY_SIZE;
    private ChatMode chatMode = ChatMode.FULL_CHAT;
    private int lookBase = PlayerAppearance.NO_BASE_COLOUR;
    private final Map<String, List<PlayerAppearance.Entry>> customPalettes = new TreeMap<>();
    private final Map<String, List<VotePool>> votePools = new TreeMap<>();
    private final Map<String, String> votePoolChoices = new TreeMap<>();
    private static final int RETRY_TICKS = 60;
    private String publishedEncoding = encode();
    private boolean publicationConfirmed;
    private String saveFile = FILE_NAME;
    private boolean pendingPublication;
    private int retryTicks;
    private String publicationNotice = "";
    private String publicationNoticeId = "";

    static boolean settingsFile(String file) {
        return FILE_NAME.equals(file) || file.matches("settings-recovered(-[0-9]+)?\\.txt");
    }

    /** Reads the stored settings, or the defaults when none are stored or the store is null. */
    public static TimeAttackSettings load(ModStorage storage) {
        if (storage == null) {
            return new TimeAttackSettings();
        }
        var primary = storage.read(FILE_NAME);
        if (primary.isPresent()) return parse(primary.get());
        var files = storage.list();
        if (!files.contains(FILE_NAME)) {
            // The user may have removed the damaged original and left only a numbered recovery.
            for (String file : files) {
                if (!settingsFile(file)) continue;
                var recovered = storage.read(file);
                if (recovered.isEmpty()) continue;
                var settings = parse(recovered.get());
                settings.saveFile = file;
                return settings;
            }
            return new TimeAttackSettings();
        }

        // If the binary limit prevents checking a recovery file, preserve it too.
        String file = RECOVERY_FILE;
        for (int n = 2; ; n++) {
            var replacement = storage.read(file);
            if (replacement.isPresent() || !files.contains(file)
                    || storage.readBytes(file).map(TimeAttackSettings::damagedText).orElse(false)) {
                var settings = replacement.map(TimeAttackSettings::parse).orElseGet(TimeAttackSettings::new);
                settings.saveFile = file;
                return settings;
            }
            file = "settings-recovered-" + n + ".txt";
        }
    }

    // Only replace an existing recovery file when its bytes confirm damage.
    private static boolean damagedText(byte[] bytes) {
        if (bytes.length > ModStorage.MAX_TEXT_BYTES) return true;
        try {
            StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes));
            return false;
        } catch (java.nio.charset.CharacterCodingException invalid) {
            return true;
        }
    }

    /** Checked publication: refusals and nonfatal storage faults retain the current accepted values. */
    public boolean save(ModStorage storage) {
        String candidate = encode();
        boolean saved;
        try {
            // A restored original takes priority over the recovery file.
            if (!FILE_NAME.equals(saveFile) && storage != null && storage.read(FILE_NAME).isPresent()) {
                publicationNotice = "Save not confirmed";
                publicationNoticeId = "settings.pub.unconfirmed";
                pendingPublication = false;
                return false;
            }
            saved = storage != null && storage.write(saveFile, candidate);
        } catch (RuntimeException failure) {
            saved = false;
        }
        if (saved) {
            publishedEncoding = candidate;
            publicationConfirmed = true;
            pendingPublication = false;
            publicationNotice = "Saved";
            publicationNoticeId = "settings.pub.saved";
        } else {
            pendingPublication = !publicationConfirmed || !candidate.equals(publishedEncoding);
            retryTicks = RETRY_TICKS;
            publicationNotice = pendingPublication ? "Changes active - save pending" : "Save not confirmed";
            publicationNoticeId = pendingPublication ? "settings.pub.pending" : "settings.pub.unconfirmed";
        }
        return saved;
    }

    /** Pumped by the owning session even while a settings/browser/lobby page is open. */
    public boolean retryPending(ModStorage storage) {
        return pendingPublication() && --retryTicks <= 0 && save(storage);
    }

    /** An owner exit/resume flush bypasses the retry delay, retaining failure state on refusal. */
    public boolean flushPending(ModStorage storage) {
        return !pendingPublication() || save(storage);
    }

    public boolean pendingPublication() {
        // Reverting to the confirmed values cancels an obsolete failed snapshot.
        if (pendingPublication && publicationConfirmed && encode().equals(publishedEncoding)) {
            pendingPublication = false;
            publicationNotice = "";
            publicationNoticeId = "";
        }
        return pendingPublication;
    }

    public String publicationNotice() {
        pendingPublication();
        return publicationNotice;
    }

    public String publicationNoticeId() {
        pendingPublication();
        return publicationNoticeId;
    }

    public String publicationNotice(com.openggf.mods.ModMessages messages) {
        String id = publicationNoticeId();
        if (id.isEmpty()) return "";
        return messages == null ? publicationNotice : messages.text(id);
    }

    /** Parses {@link #encode()} output; malformed lines and values keep their defaults. */
    public static TimeAttackSettings parse(String text) {
        TimeAttackSettings settings = new TimeAttackSettings();
        if (text == null) {
            return settings;
        }
        Map<String, TreeMap<Integer, VotePool>> storedPools = new TreeMap<>();
        for (String rawLine : text.split("\n", -1)) {
            String line = rawLine.strip();
            int equals = line.indexOf('=');
            if (line.isEmpty() || line.startsWith("#") || equals <= 0) {
                continue;
            }
            String key = line.substring(0, equals).strip();
            String value = line.substring(equals + 1).strip();
            switch (key) {
                case "retryKey" -> {
                    try { settings.setRetryKey(RetryKey.parse(value)); }
                    catch (IllegalArgumentException ignored) { }
                }
                case "hostPort" -> {
                    try {
                        settings.setHostPort(Integer.parseInt(value));
                    } catch (IllegalArgumentException ignored) {
                        // keep the default port
                    }
                }
                case "displayName" -> settings.setDisplayName(value);
                case "masterMode" -> {
                    String mode = MasterSelection.normalizedMode(value);
                    if (mode.equals("default") || mode.equals("custom") || mode.equals("off")) settings.masterMode = mode;
                }
                case "masterCustom" -> settings.masterCustom = singleLine(value, MAX_TEXT_LENGTH);
                case "masterTrustInsecure" -> settings.masterTrustInsecure = "true".equalsIgnoreCase(value);
                case "minimap" -> settings.minimap = !"false".equalsIgnoreCase(value);
                case "readyRule" -> {
                    ReadyRules rule = ReadyRules.parse(value);
                    if (rule != null) settings.readyRule = rule;
                }
                case "chatMode" -> {
                    ChatMode mode = ChatMode.parse(value);
                    if (mode != null) settings.chatMode = mode;
                }
                case "lookBase" -> {
                    try { settings.setLookBase(value.isEmpty() ? PlayerAppearance.NO_BASE_COLOUR
                            : PlayerAppearance.decode(value).baseColour()); }
                    catch (IllegalArgumentException ignored) { }
                }
                default -> {
                    if (key.startsWith(PALETTE_PREFIX)) {
                        settings.parsePalette(key.substring(PALETTE_PREFIX.length()), value);
                    } else if (key.startsWith(POOL_PREFIX)) {
                        parsePool(storedPools, key.substring(POOL_PREFIX.length()), value);
                    } else if (key.startsWith(POOL_CHOICE_PREFIX)) {
                        String game = key.substring(POOL_CHOICE_PREFIX.length());
                        if (validGame(game) && !value.isEmpty()) settings.votePoolChoices.put(game, value);
                    }
                }
            }
        }
        storedPools.forEach((game, numbered) -> numbered.values().forEach(pool -> {
            List<VotePool> pools = settings.votePools.computeIfAbsent(game, ignored -> new ArrayList<>());
            if (pools.size() < MAX_VOTE_POOLS_PER_GAME && indexOf(pools, pool.name()) < 0) pools.add(pool);
        }));
        // A choice naming no stored pool falls back to the default pool.
        settings.votePoolChoices.entrySet().removeIf(choice ->
                indexOf(settings.votePools(choice.getKey()), choice.getValue()) < 0);
        settings.publishedEncoding = settings.encode();
        settings.publicationConfirmed = true;
        return settings;
    }

    private static final String PALETTE_PREFIX = "lookPalette.";
    private static final String POOL_PREFIX = "votePool.";
    private static final String POOL_CHOICE_PREFIX = "votePoolChoice.";

    /** {@code <game>.<n>} = {@code <zone:act>,...|<name>}; malformed or excess entries are dropped. */
    private static void parsePool(Map<String, TreeMap<Integer, VotePool>> stored, String key, String value) {
        int dot = key.indexOf('.');
        int bar = value.indexOf('|');
        if (dot <= 0 || bar < 0) return;
        String game = key.substring(0, dot);
        String number = key.substring(dot + 1);
        if (!validGame(game) || !number.matches("[0-9]{1,3}")) return;
        String acts = value.substring(0, bar).strip();
        try {
            VotePool pool = new VotePool(value.substring(bar + 1).strip(),
                    acts.isEmpty() ? List.of() : List.of(acts.split(",", -1)));
            stored.computeIfAbsent(game, ignored -> new TreeMap<>()).putIfAbsent(Integer.parseInt(number), pool);
        } catch (IllegalArgumentException ignored) {
            // an unreadable pool is dropped; hosting falls back to the default pool
        }
    }

    private void parsePalette(String key, String value) {
        if (!validKey(key) || customPalettes.size() >= MAX_CUSTOM_PALETTES) return;
        try {
            // Reuse the canonical wire grammar: any base colour, then the stored entries.
            customPalettes.put(key, PlayerAppearance.decode(value.isEmpty() ? "000" : "000." + value).palette());
        } catch (IllegalArgumentException ignored) {
            // an unreadable palette falls back to the preset ramp
        }
    }

    /** The stored form: one {@code key=value} line per setting. */
    public String encode() {
        StringBuilder out = new StringBuilder("# Time Attack settings\n")
                .append("retryKey=").append(retryKey).append('\n')
                .append("hostPort=").append(hostPort).append('\n')
                .append("displayName=").append(displayName).append('\n')
                .append("masterMode=").append(masterMode).append('\n')
                .append("masterCustom=").append(masterCustom).append('\n')
                .append("masterTrustInsecure=").append(masterTrustInsecure).append('\n')
                .append("minimap=").append(minimap).append('\n')
                .append("readyRule=").append(readyRule.name()).append('\n')
                .append("chatMode=").append(chatMode.name()).append('\n')
                .append("lookBase=").append(lookBase == PlayerAppearance.NO_BASE_COLOUR ? ""
                        : new PlayerAppearance(lookBase, List.of()).encode()).append('\n');
        votePools.forEach((game, pools) -> {
            for (int i = 0; i < pools.size(); i++) {
                out.append(POOL_PREFIX).append(game).append('.').append(i + 1).append('=')
                        .append(String.join(",", pools.get(i).acts())).append('|')
                        .append(pools.get(i).name()).append('\n');
            }
        });
        votePoolChoices.forEach((game, name) ->
                out.append(POOL_CHOICE_PREFIX).append(game).append('=').append(name).append('\n'));
        customPalettes.forEach((key, entries) -> {
            String encoded = new PlayerAppearance(0, entries).encode();
            out.append(PALETTE_PREFIX).append(key).append('=')
                    .append(encoded.length() > 3 ? encoded.substring(4) : "").append('\n');
        });
        return out.toString();
    }

    /** Preferred communication mode for newly hosted rooms; personal filters belong to the engine. */
    public ChatMode chatMode() { return chatMode; }

    public void setChatMode(ChatMode mode) { chatMode = Objects.requireNonNull(mode, "mode"); }

    public int retryKey() { return retryKey; }

    public void setRetryKey(int code) {
        if (!RetryKey.supported(code)) throw new IllegalArgumentException("Unsupported retry key: " + code);
        retryKey = code;
    }

    public int hostPort() {
        return hostPort;
    }

    /** @throws IllegalArgumentException unless {@code port} is 1-65535 */
    public void setHostPort(int port) {
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("port must be 1-65535");
        }
        hostPort = port;
    }

    public String displayName() {
        return displayName;
    }

    /** Stores the canonical form of {@code name} ({@link DisplayNames#sanitize}); empty clears it. */
    public void setDisplayName(String name) {
        displayName = DisplayNames.sanitize(name);
    }

    /** The look's base colour (Mega Drive {@code 0x0BGR}), or {@link PlayerAppearance#NO_BASE_COLOUR} for the stock look. */
    public int lookBase() {
        return lookBase;
    }

    /** @throws IllegalArgumentException unless {@code colour} is a Mega Drive colour or NO_BASE_COLOUR */
    public void setLookBase(int colour) {
        if (colour != PlayerAppearance.NO_BASE_COLOUR) new PlayerAppearance(colour, List.of());
        lookBase = colour;
    }

    /** The custom palette entries for {@code gameId}'s {@code character}, or null when it follows the base colour. */
    public List<PlayerAppearance.Entry> customPalette(String gameId, String character) {
        return character == null ? null : customPalettes.get(key(gameId, character));
    }

    /**
     * Sets or (with null) clears the custom palette of {@code gameId}'s {@code character}.
     *
     * @param entries overridden entries, strictly ascending by index
     */
    public void setCustomPalette(String gameId, String character, List<PlayerAppearance.Entry> entries) {
        String key = key(gameId, character);
        if (!validKey(key)) throw new IllegalArgumentException("bad game/character: " + key);
        if (entries == null) {
            customPalettes.remove(key);
            return;
        }
        List<PlayerAppearance.Entry> canonical = new PlayerAppearance(0, entries).palette();
        if (!customPalettes.containsKey(key) && customPalettes.size() >= MAX_CUSTOM_PALETTES) {
            throw new IllegalStateException("too many custom palettes");
        }
        customPalettes.put(key, canonical);
    }

    /**
     * The canonical look to announce when racing {@code character} in {@code gameId}: stock when
     * no base colour is set; otherwise the base colour with the character's custom palette, or
     * with its body ramp following the base colour.
     */
    public PlayerAppearance appearanceFor(String gameId, String character) {
        if (lookBase == PlayerAppearance.NO_BASE_COLOUR) return PlayerAppearance.STOCK;
        if (gameId == null || character == null) return new PlayerAppearance(lookBase, List.of());
        List<PlayerAppearance.Entry> custom = customPalette(gameId, character);
        return custom != null ? new PlayerAppearance(lookBase, custom)
                : CharacterLooks.withBaseColour(gameId, character, lookBase);
    }

    private static String key(String gameId, String character) {
        return Objects.requireNonNull(gameId, "gameId").toLowerCase(Locale.ROOT) + ":"
                + Objects.requireNonNull(character, "character").toLowerCase(Locale.ROOT);
    }

    private static boolean validKey(String key) {
        return key.length() <= 40 && key.matches("[a-z0-9]+:[a-z0-9_]+");
    }

    /** The custom vote pools saved for {@code gameId}, in creation order. */
    public List<VotePool> votePools(String gameId) {
        return List.copyOf(votePools.getOrDefault(gameId, List.of()));
    }

    /** The saved pool of {@code gameId} named {@code name}. */
    public Optional<VotePool> votePool(String gameId, String name) {
        List<VotePool> pools = votePools(gameId);
        int index = indexOf(pools, name);
        return index < 0 ? Optional.empty() : Optional.of(pools.get(index));
    }

    /**
     * Saves {@code pool} for {@code gameId}, replacing the pool named {@code replacing} (null to add
     * a new one). A renamed pool that rooms were hosted with stays chosen.
     *
     * @throws IllegalArgumentException when another pool already has the name, or the game is invalid
     * @throws IllegalStateException when the game already has {@link #MAX_VOTE_POOLS_PER_GAME} pools
     */
    public void putVotePool(String gameId, String replacing, VotePool pool) {
        Objects.requireNonNull(pool, "pool");
        if (!validGame(gameId)) throw new IllegalArgumentException("bad game: " + gameId);
        List<VotePool> pools = votePools.getOrDefault(gameId, new ArrayList<>());
        int existing = replacing == null ? -1 : indexOf(pools, replacing);
        int clash = indexOf(pools, pool.name());
        if (clash >= 0 && clash != existing) {
            throw new IllegalArgumentException("A pool named " + pool.name() + " already exists");
        }
        if (existing >= 0) {
            pools.set(existing, pool);
            if (replacing.equals(votePoolChoices.get(gameId))) votePoolChoices.put(gameId, pool.name());
            return;
        }
        if (pools.size() >= MAX_VOTE_POOLS_PER_GAME) {
            throw new IllegalStateException("At most " + MAX_VOTE_POOLS_PER_GAME + " pools per game");
        }
        pools.add(pool);
        votePools.put(gameId, pools);
    }

    /** Deletes the pool; a room choice naming it returns to the default pool. */
    public void removeVotePool(String gameId, String name) {
        List<VotePool> pools = votePools.get(gameId);
        int index = pools == null ? -1 : indexOf(pools, name);
        if (index < 0) return;
        pools.remove(index);
        if (pools.isEmpty()) votePools.remove(gameId);
        if (name.equals(votePoolChoices.get(gameId))) votePoolChoices.remove(gameId);
    }

    /** The name of the pool hosted rooms of {@code gameId} use, or empty for the default pool. */
    public String votePoolChoice(String gameId) {
        return votePoolChoices.getOrDefault(gameId, "");
    }

    /**
     * Chooses the pool hosted rooms of {@code gameId} use; null or empty selects the default pool.
     *
     * @throws IllegalArgumentException when no saved pool has that name
     */
    public void setVotePoolChoice(String gameId, String name) {
        if (name == null || name.isEmpty()) {
            votePoolChoices.remove(gameId);
            return;
        }
        if (votePool(gameId, name).isEmpty()) throw new IllegalArgumentException("No pool named " + name);
        votePoolChoices.put(gameId, name);
    }

    private static int indexOf(List<VotePool> pools, String name) {
        for (int i = 0; i < pools.size(); i++) {
            if (pools.get(i).name().equals(name)) return i;
        }
        return -1;
    }

    private static boolean validGame(String gameId) {
        return gameId != null && gameId.matches("[a-z0-9]{1,16}");
    }

    /** The stored master choice; a custom mode without text is the build default. */
    public MasterSelection masterSelection() {
        return switch (masterMode) {
            case "off" -> new MasterSelection.Off();
            case "custom" -> masterCustom.isEmpty() ? new MasterSelection.BuildDefault()
                    : new MasterSelection.Custom(masterCustom);
            default -> new MasterSelection.BuildDefault();
        };
    }

    /** Selecting the build default or Off keeps the last custom text for a later switch back. */
    public void setMasterSelection(MasterSelection selection) {
        Objects.requireNonNull(selection, "selection");
        if (selection instanceof MasterSelection.Custom custom) masterCustom = custom.address();
        masterMode = selection.modeName();
    }

    /** The last custom master text, kept while another mode is selected (may be empty). */
    public String customMasterText() {
        return masterCustom;
    }

    /** The running build's default master address, or empty when the build has none. */
    public String buildDefaultMaster() {
        return buildDefaultMaster;
    }

    /** Installs the running build's default; it is never persisted. */
    public void setBuildDefaultMaster(String address) {
        buildDefaultMaster = singleLine(address, MAX_TEXT_LENGTH);
    }

    /**
     * The address to connect to: the build default, the custom text, or empty when the master is
     * Off (or the build default is selected in a build that has none).
     */
    public Optional<String> masterAddress() {
        return switch (masterSelection()) {
            case MasterSelection.Off ignored -> Optional.empty();
            case MasterSelection.Custom custom -> Optional.of(custom.address());
            case MasterSelection.BuildDefault ignored -> buildDefaultMaster.isEmpty()
                    ? Optional.empty() : Optional.of(buildDefaultMaster);
        };
    }

    public boolean masterTrustInsecure() {
        return masterTrustInsecure;
    }

    public void setMasterTrustInsecure(boolean trustInsecure) {
        masterTrustInsecure = trustInsecure;
    }

    public boolean minimap() {
        return minimap;
    }

    public void setMinimap(boolean show) {
        minimap = show;
    }

    /** The ready rule this player last chose for rooms they own. */
    public ReadyRules readyRule() {
        return readyRule;
    }

    public void setReadyRule(ReadyRules rule) {
        readyRule = Objects.requireNonNull(rule, "rule");
    }

    private static String singleLine(String value, int maxLength) {
        String text = Objects.requireNonNullElse(value, "").replace('\r', ' ').replace('\n', ' ').strip();
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }
}
