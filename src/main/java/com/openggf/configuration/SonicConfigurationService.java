package com.openggf.configuration;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.lwjgl.glfw.GLFW.*;

@com.openggf.game.ModApi
public class SonicConfigurationService {
	static final int MAX_PRESENTATION_FPS = 1_000_000_000;
	private static final Logger LOGGER = Logger.getLogger(SonicConfigurationService.class.getName());
	private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};
	private static SonicConfigurationService sonicConfigurationService;

	private Map<String, Object> config;
	private Map<String, Object> defaults = new HashMap<>();
	private boolean loadedFromExistingFile;
	private boolean migratedFromLegacyJson;
	private boolean defaultInsertedSinceLastApply;
	/**
	 * True when startup could not safely inspect, read, or quarantine an existing
	 * configuration file. While set, this session keeps Discord Rich Presence off,
	 * skips legacy migration, and refuses to write {@code config.yaml}.
	 */
	private boolean configReadFailed;
	/** Whether the loaded file already declared the sparse user-settings format. */
	private boolean sparseFormatDeclared;
	/** Original YAML with unrecognized fields, retained until a replacement is safely published. */
	private Path configSourceNeedingPreservation;
	private final Path configDirectoryOverride;
	/**
	 * Settings file selected beside a native executable (or beside a macOS app
	 * bundle), or null when settings live in the override/working directory.
	 */
	private final File nativeConfigFile;
	private final ConfigFileReader yamlReader;
	private final Map<String, Object> sessionOverrides = new HashMap<>();
	/**
	 * Engine-internal provenance of the session team overrides: the owner that last wrote them,
	 * or null. Any other write or clear of those overrides voids it.
	 */
	private Object sessionTeamOwner;
	private final DisplaySettingsTrial displaySettingsTrial = new DisplaySettingsTrial(this);

	DisplaySettingsTrial displaySettingsTrial() { return displaySettingsTrial; }
	// Derived (non-persisted) display values; read before `config`, never saved.
	private final Map<String, Object> transientResolved = new HashMap<>();
	private static final int KEY_COUNT = SonicConfiguration.values().length;
	private static final Object UNSET = new Object();
	private volatile ResolvedCache resolvedCache = new ResolvedCache(0L);

	/**
	 * Lock-free per-revision cache of resolved configuration values. Every mutation
	 * publishes a fresh instance with an incremented {@link #revision}, so readers
	 * see same-frame updates immediately with O(1) array lookups. Integer and Double
	 * slots hold immutable boxed values (boxed at most once per key per revision) so
	 * cross-thread publication on weakly-ordered architectures is single-slot safe.
	 */
	private static final class ResolvedCache {
		final long revision;
		final Object[] values = new Object[KEY_COUNT];
		final String[] strings = new String[KEY_COUNT];
		final byte[] booleans = new byte[KEY_COUNT]; // 0 = unset, 1 = false, 2 = true
		final Integer[] ints = new Integer[KEY_COUNT];
		final Double[] doubles = new Double[KEY_COUNT];
		final KeyChord[] keyChords = new KeyChord[KEY_COUNT];

		ResolvedCache(long revision) {
			this.revision = revision;
			java.util.Arrays.fill(values, UNSET);
		}
	}

	long revision() {
		return resolvedCache.revision;
	}

	private SonicConfigurationService() {
		this(null, null);
	}

	private SonicConfigurationService(Path configDirectoryOverride, ConfigFileReader yamlReader) {
		// Native image: config.yaml lives next to the executable binary.
		this(configDirectoryOverride, yamlReader,
				configDirectoryOverride == null && System.getProperty("org.graalvm.nativeimage.imagecode") != null
						? findConfigNextToExecutable()
						: null);
	}

	private SonicConfigurationService(Path configDirectoryOverride, ConfigFileReader yamlReader,
			File nativeConfigFile) {
		this.configDirectoryOverride = configDirectoryOverride == null
				? null
				: configDirectoryOverride.toAbsolutePath();
		this.nativeConfigFile = nativeConfigFile;
		this.yamlReader = yamlReader == null ? this::readYamlFlat : yamlReader;
		if (nativeConfigFile != null) {
			loadYamlConfig(nativeConfigFile, "executable directory");
		} else {
			// JAR mode (or no resolvable executable): config.yaml in the working directory
			loadYamlConfig(resolveRelativeFile("config.yaml"), "working directory");
		}

		// Migrate a legacy flat config.json (keys are enum names) to config.yaml on first run.
		if (config == null && !configReadFailed) {
			loadLegacyJsonConfig(resolveLegacyConfigFile());
		}

		boolean legacyMaterialisedFile = loadedFromExistingFile && !sparseFormatDeclared;
		if (config == null) {
			// A fresh install starts with no user settings at all: every read
			// falls through to the registered default, and the bundled
			// template is published beside the file as config.yaml.example
			// for reference rather than copied into it.
			config = new HashMap<>();
		}

		applyMavenOutputOverrides();

		publishBundledConfigExample();

		// Migrate deprecated key encodings/defaults before applying defaults.
		ConfigMigrationService migrationService = new ConfigMigrationService();
		boolean configChanged = false;
		if (migrationService.migrateDeprecatedJumpBindings(config)) {
			configChanged = true;
		}
		if (migrationService.detectAwtKeyCodes(config)) {
			migrationService.migrateConfig(config);
			configChanged = true;
		}
		if (migrationService.migrateDeprecatedS1PreviewCoordLogKey(config)) {
			configChanged = true;
		}
		if (migrationService.migrateDeprecatedDisplayColorProfileToggleKey(config)) {
			configChanged = true;
		}
		if (migrationService.migrateDeprecatedCaptureToggleKey(config)) {
			configChanged = true;
		}
		if (normalizeDisplayShaderSelection(config)) {
			configChanged = true;
		}
		if (migrationService.migrateLaunchProfileToggles(config)) {
			configChanged = true;
		}

		boolean renamedKeys = applyDefaults();
		validateEnumeratedValues();
		if (legacyMaterialisedFile
				&& !getBoolean(SonicConfiguration.CONFIG_PRESERVE_EXPLICIT_DEFAULTS)
				&& migrationService.convertMaterialisedDefaults(config, defaults)) {
			configChanged = true;
		}

		if (!configReadFailed && (configChanged || renamedKeys || migratedFromLegacyJson || legacyMaterialisedFile)) {
			boolean persisted = saveConfigInternal();
			if (migratedFromLegacyJson && persisted) {
				File legacy = resolveLegacyConfigFile();
				if (!Files.notExists(legacy.toPath())) {
					try {
						Path backup = moveToUniqueSibling(legacy.toPath(), ".bak");
						LOGGER.info("Migrated legacy config.json to config.yaml (backup at "
								+ backup.getFileName() + ")");
					} catch (IOException e) {
						LOGGER.log(Level.WARNING,
								"Saved config.yaml but could not back up the old legacy config.json; leaving it in place", e);
					}
				}
			}
		}
		resolveDisplayAspect();
	}

	private void loadYamlConfig(File file, String locationDescription) {
		Path path = file.toPath();
		if (Files.notExists(path) && !Files.isSymbolicLink(path)) {
			return;
		}
		if (!Files.exists(path)) {
			LOGGER.warning("Could not determine whether config.yaml exists in " + locationDescription
					+ "; leaving it in place");
			configReadFailed = true;
			return;
		}
		if (Files.isDirectory(path)) {
			LOGGER.warning("config.yaml in " + locationDescription + " is a directory; skipping YAML load");
			return;
		}
		try {
			config = this.yamlReader.read(file);
			loadedFromExistingFile = true;
		} catch (JsonProcessingException e) {
			LOGGER.log(Level.WARNING, "Failed to parse config.yaml from " + locationDescription, e);
			if (!quarantineUnreadableConfig(file)) {
				configReadFailed = true;
			}
		} catch (IOException e) {
			LOGGER.log(Level.WARNING,
					"Transient I/O while loading config.yaml from " + locationDescription + "; leaving it in place",
					e);
			configReadFailed = true;
		}
	}

	private void loadLegacyJsonConfig(File legacy) {
		Path path = legacy.toPath();
		if (Files.notExists(path) && !Files.isSymbolicLink(path)) {
			return;
		}
		if (!Files.exists(path)) {
			LOGGER.warning("Could not determine whether legacy config.json exists; skipping migration");
			configReadFailed = true;
			return;
		}
		try {
			ObjectMapper jsonMapper = EngineMappers.json();
			config = jsonMapper.readValue(legacy, MAP_TYPE);
			loadedFromExistingFile = true;
			migratedFromLegacyJson = true;
		} catch (JsonProcessingException e) {
			LOGGER.log(Level.WARNING, "Failed to parse legacy config.json for migration", e);
		} catch (IOException e) {
			LOGGER.log(Level.WARNING,
					"Transient I/O while reading legacy config.json for migration; leaving it in place", e);
			configReadFailed = true;
		}
	}

	public int getInt(SonicConfiguration sonicConfiguration) {
		ResolvedCache cache = resolvedCache;
		int ord = sonicConfiguration.ordinal();
		Integer cached = cache.ints[ord];
		if (cached != null) {
			return cached;
		}
		int resolved = resolveInt(sonicConfiguration);
		cache.ints[ord] = resolved;
		return resolved;
	}

	/**
	 * Reads a KEY binding as a chord, so the modifiers a shortcut requires live
	 * in its configured value rather than being hardcoded at its call site.
	 *
	 * <p>Honours everything {@link #getInt} honours: session overrides and the
	 * transient overlay, the DERIVED fallback that sends JUMP to P1_A when unset,
	 * and the fall-back-to-registered-default rule for an unresolvable value.
	 * Returns an unbound chord when the value is explicitly empty — which is how
	 * a shortcut is deliberately unbound — or when the default is itself unbound.
	 */
	public KeyChord getKeyChord(SonicConfiguration sonicConfiguration) {
		ResolvedCache cache = resolvedCache;
		int ord = sonicConfiguration.ordinal();
		KeyChord cached = cache.keyChords[ord];
		if (cached != null) {
			return cached;
		}
		KeyChord resolved = resolveKeyChord(sonicConfiguration);
		cache.keyChords[ord] = resolved;
		return resolved;
	}

	/**
	 * Drops all resolved-value caches and advances {@link #revision()} atomically.
	 */
	private void invalidateResolvedCaches() {
		resolvedCache = new ResolvedCache(resolvedCache.revision + 1L);
	}

	private KeyChord resolveKeyChord(SonicConfiguration sonicConfiguration) {
		if (sonicConfiguration == SonicConfiguration.JUMP && !hasExplicitValue(SonicConfiguration.JUMP)) {
			return getKeyChord(SonicConfiguration.P1_A);
		}
		if (sonicConfiguration == SonicConfiguration.P2_JUMP && !hasExplicitValue(SonicConfiguration.P2_JUMP)) {
			return getKeyChord(SonicConfiguration.P2_A);
		}
		Object value = getConfigValue(sonicConfiguration);
		KeyChord chord = KeyChord.parse(value);
		if (chord.isBound()) {
			return chord;
		}
		// resolveInt falls back to the registered default rather than reporting
		// unbound -- but only for a NON-EMPTY value. An explicitly empty value
		// returns -1 with no default lookup, so the same gate belongs here or a
		// player who writes `toggleKey: ""` to unbind a shortcut gets -1 from
		// getInt and the default chord from here, and the shortcut keeps firing.
		// isEmpty(), NOT trim().isEmpty(): resolveInt's gate is `!str.isEmpty()`
		// on an untrimmed getString(), so a whitespace-only value takes the
		// fall-back-to-default path there and must take it here too.
		if (value == null || value.toString().isEmpty()) {
			return chord;
		}
		// The other spelling of the same intent, and the one the shipped config
		// uses: P1_B, P1_C, P2_B and P2_C default to -1. resolveInt returns it
		// verbatim -- an Integer goes straight through sanitizeIntValue and the
		// string form parses to -1 before the default lookup -- so falling back
		// here would report a binding the player switched off as still bound.
		if (isExplicitlyUnbound(value)) {
			return chord;
		}
		return KeyChord.parse(defaults.get(sonicConfiguration.name()));
	}

	/** True for a value resolveInt reads as the literal key code -1. */
	private static boolean isExplicitlyUnbound(Object value) {
		if (value instanceof Number number) {
			return number.intValue() == KeyChord.NO_KEY;
		}
		try {
			// Untrimmed, exactly as resolveInt parses getString()'s result: a
			// padded " -1 " throws there and falls back to the default, so it
			// must fall back here too.
			return Integer.parseInt(value.toString()) == KeyChord.NO_KEY;
		} catch (NumberFormatException ignored) {
			return false;
		}
	}

	private int resolveInt(SonicConfiguration sonicConfiguration) {
		if (sonicConfiguration == SonicConfiguration.JUMP && !hasExplicitValue(SonicConfiguration.JUMP)) {
			return getInt(SonicConfiguration.P1_A);
		}
		if (sonicConfiguration == SonicConfiguration.P2_JUMP && !hasExplicitValue(SonicConfiguration.P2_JUMP)) {
			return getInt(SonicConfiguration.P2_A);
		}
		Object value = getConfigValue(sonicConfiguration);
		if (sonicConfiguration == SonicConfiguration.FPS) {
			if (FrameRateResolver.automaticPresentation(this)) return FrameRateResolver.simulation(this);
			try { return sanitizeIntValue(sonicConfiguration, Integer.parseInt(value.toString())); }
			catch (NumberFormatException ignored) { return 60; }
		}
		if (value instanceof Integer) {
			return sanitizeIntValue(sonicConfiguration, (Integer) value);
		} else {
			String str = getString(sonicConfiguration);

			// KEY values such as "1" are GLFW key names first, not raw integer
			// codes. Numeric raw codes remain supported when no key name matches.
			// KeyChord applies exactly that order and additionally understands a
			// value carrying modifiers, which is otherwise neither a name nor an
			// integer; getInt returns its bare key so unconverted bindings that
			// read a key code are unaffected by the modifiers.
			if (ConfigCatalog.meta(sonicConfiguration).type() == ConfigType.KEY) {
				KeyChord chord = KeyChord.parse(str);
				if (chord.isBound()) {
					return chord.keyCode();
				}
			}

			// Step 1: try numeric parse
			try {
				return sanitizeIntValue(sonicConfiguration, Integer.parseInt(str));
			} catch (NumberFormatException ignored) {
			}

			// Step 2: try GLFW key name resolution
			OptionalInt resolved = GlfwKeyNameResolver.resolve(str);
			if (resolved.isPresent()) {
				return resolved.getAsInt();
			}

			// Step 3: fall back to default with warning
			if (!str.isEmpty()) {
				int intDefault = resolveKeyCode(defaults.get(sonicConfiguration.name()));
				if (intDefault > 0) {
					LOGGER.warning("'" + str + "' could not be interpreted as a valid input for "
							+ sonicConfiguration.name() + ". Defaulting to '"
							+ GlfwKeyNameResolver.nameOf(intDefault) + "'");
					return intDefault;
				} else {
					LOGGER.warning("'" + str + "' could not be interpreted as a valid input for "
							+ sonicConfiguration.name() + ". Defaulting to unbound");
				}
			}
			return -1;
		}
	}

	private int sanitizeIntValue(SonicConfiguration sonicConfiguration, int value) {
		if (sonicConfiguration == SonicConfiguration.FPS) {
			return Math.clamp(value, 1, MAX_PRESENTATION_FPS);
		}
		return value;
	}

	/**
	 * Creates an independent configuration service with the same loading rules as
	 * the process singleton. Intended for standalone tools that are not wired
	 * through {@code EngineContext}.
	 */
	public static SonicConfigurationService createStandalone() {
		return new SonicConfigurationService();
	}

	public static SonicConfigurationService createStandalone(Path configDirectory) {
		return new SonicConfigurationService(configDirectory, null);
	}

	static SonicConfigurationService createStandalone(Path configDirectory, ConfigFileReader yamlReader) {
		return new SonicConfigurationService(configDirectory, yamlReader);
	}

	/** Native-image settings selection for an explicit executable, as resolved at native startup. */
	static SonicConfigurationService createForNativeExecutable(File executable) {
		return new SonicConfigurationService(null, null, resolveNativeConfigForExecutable(executable));
	}

	public short getShort(SonicConfiguration sonicConfiguration) {
		Object value = getConfigValue(sonicConfiguration);
		if (value instanceof Short) {
			return ((Short) value).shortValue();
		} else if (value instanceof Integer) {
			return (short) getInt(sonicConfiguration);
		} else {
			try {
				return Short.parseShort(getString(sonicConfiguration));
			} catch (NumberFormatException e) {
				return -1;
			}
		}
	}

	public String getString(SonicConfiguration sonicConfiguration) {
		ResolvedCache cache = resolvedCache;
		int ord = sonicConfiguration.ordinal();
		String cached = cache.strings[ord];
		if (cached != null) {
			return cached;
		}
		Object value = getConfigValue(sonicConfiguration);
		String resolved = value != null ? value.toString() : StringUtils.EMPTY;
		cache.strings[ord] = resolved;
		return resolved;
	}

	public double getDouble(SonicConfiguration sonicConfiguration) {
		ResolvedCache cache = resolvedCache;
		int ord = sonicConfiguration.ordinal();
		Double cached = cache.doubles[ord];
		if (cached != null) {
			return cached;
		}
		double resolved;
		Object value = getConfigValue(sonicConfiguration);
		if (value instanceof Double) {
			resolved = ((Double) value);
		} else {
			try {
				resolved = Double.parseDouble(getString(sonicConfiguration));
			} catch (NumberFormatException e) {
				resolved = -1.00d;
			}
		}
		cache.doubles[ord] = resolved;
		return resolved;
	}

	public boolean getBoolean(SonicConfiguration sonicConfiguration) {
		ResolvedCache cache = resolvedCache;
		int ord = sonicConfiguration.ordinal();
		byte cached = cache.booleans[ord];
		if (cached != 0) {
			return cached == 2;
		}
		boolean resolved;
        if (sonicConfiguration == SonicConfiguration.LIVE_REWIND_ENABLED
                && "off".equals(getString(SonicConfiguration.REWIND_BUDGET_SCOPE))) {
			resolved = false;
		} else {
			Object value = getConfigValue(sonicConfiguration);
			if (value instanceof Boolean) {
				resolved = ((Boolean) value);
			} else if (value instanceof Number) {
				resolved = ((Number) value).intValue() != 0;
			} else {
				resolved = Boolean.parseBoolean(getString(sonicConfiguration));
			}
		}
		cache.booleans[ord] = (byte) (resolved ? 2 : 1);
		return resolved;
	}

	public Object getConfigValue(SonicConfiguration sonicConfiguration) {
		ResolvedCache cache = resolvedCache;
		int ord = sonicConfiguration.ordinal();
		Object cached = cache.values[ord];
		if (cached != UNSET) {
			return cached;
		}
		Object resolved = resolveRawConfigValue(sonicConfiguration);
		cache.values[ord] = resolved;
		return resolved;
	}

	private Object resolveRawConfigValue(SonicConfiguration sonicConfiguration) {
		if (configReadFailed && sonicConfiguration == SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED) {
			return Boolean.FALSE;
		}
		String name = sonicConfiguration.name();
		if (sessionOverrides.containsKey(name)) {
			return sessionOverrides.get(name);
		}
		Object overlay = transientResolved.get(name);
		if (overlay != null) {
			return overlay;
		}
		if (config != null && config.containsKey(name)) {
			return config.get(name);
		}
		return defaults.get(name);
	}

	private boolean hasExplicitValue(SonicConfiguration sonicConfiguration) {
		String name = sonicConfiguration.name();
		return sessionOverrides.containsKey(name)
				|| transientResolved.containsKey(name)
				|| (config != null && config.containsKey(name));
	}

	/**
	 * Returns the default value for a configuration key, or {@code null} if
	 * no default is registered.
	 */
	public Object getDefaultValue(SonicConfiguration key) {
		return defaults.get(key.name());
	}

	/**
	 * Resolves DISPLAY_ASPECT into the derived SCREEN_WIDTH_PIXELS (and, when
	 * DISPLAY_WINDOW_AUTOSIZE is true with a widescreen preset,
	 * SCREEN_WIDTH/SCREEN_HEIGHT). Derived values are stored in an in-memory
	 * overlay only and are NEVER written to config.yaml. SCREEN_WIDTH_PIXELS is
	 * therefore a derived value here, not a user setting; a manual
	 * SCREEN_WIDTH_PIXELS in config.yaml is superseded by the preset. Idempotent.
	 * Height pixels stay 224.
	 *
	 * <p>When {@code TEST_MODE_ENABLED} is {@code true} the aspect is always
	 * forced to {@code NATIVE_4_3} regardless of the persisted value.
	 * Trace replay tests and the test-mode trace picker are parity-critical and
	 * only valid at 320×224; a developer's widescreen {@code DISPLAY_ASPECT}
	 * must never leak into those runs.
	 */
	public void resolveDisplayAspect() {
		WidescreenAspect aspect = WidescreenAspect.parse(getString(SonicConfiguration.DISPLAY_ASPECT));
		if (getBoolean(SonicConfiguration.TEST_MODE_ENABLED)) {
			if (aspect != WidescreenAspect.NATIVE_4_3) {
				LOGGER.info("TEST_MODE_ENABLED: forcing DISPLAY_ASPECT to NATIVE_4_3 (320x224) for this run.");
			}
			aspect = WidescreenAspect.NATIVE_4_3;
		}
		boolean autosize = getBoolean(SonicConfiguration.DISPLAY_WINDOW_AUTOSIZE);
		int currentWindowW = persistedInt(SonicConfiguration.SCREEN_WIDTH, 640);
		int currentWindowH = persistedInt(SonicConfiguration.SCREEN_HEIGHT, 448);
		DisplayWindowPolicy.Resolved resolved =
				DisplayWindowPolicy.resolve(aspect, autosize, currentWindowW, currentWindowH,
						aspect == WidescreenAspect.FILL_SCREEN
								? DisplayWindowPolicy.gameplaySurface(com.openggf.platform.PlatformRuntime.window()) : null,
						!"FIT".equals(getString(SonicConfiguration.DISPLAY_SCALING)));
		// Pixel dimensions are always derived; height pixels are always 224 (the
		// aspect system never changes vertical resolution, so any persisted
		// SCREEN_HEIGHT_PIXELS is intentionally superseded).
		transientResolved.put(SonicConfiguration.SCREEN_WIDTH_PIXELS.name(), resolved.pixelWidth());
		transientResolved.put(SonicConfiguration.SCREEN_HEIGHT_PIXELS.name(), 224);
		if (resolved.windowWidth() != currentWindowW || resolved.windowHeight() != currentWindowH) {
			// Widescreen preset with autosize derived a new window; overlay it.
			transientResolved.put(SonicConfiguration.SCREEN_WIDTH.name(), resolved.windowWidth());
			transientResolved.put(SonicConfiguration.SCREEN_HEIGHT.name(), resolved.windowHeight());
			LOGGER.info("Display aspect " + aspect + " -> " + resolved.pixelWidth() + "x224, window "
					+ resolved.windowWidth() + "x" + resolved.windowHeight()
					+ " (in-memory only); set DISPLAY_WINDOW_AUTOSIZE=false to keep a custom window.");
		} else {
			// Window unchanged (NATIVE, autosize off, or already matching): clear any
			// stale derived window so reads fall through to the persisted config.
			transientResolved.remove(SonicConfiguration.SCREEN_WIDTH.name());
			transientResolved.remove(SonicConfiguration.SCREEN_HEIGHT.name());
			if (aspect != WidescreenAspect.NATIVE_4_3) {
				LOGGER.info("Display aspect " + aspect + " -> " + resolved.pixelWidth()
						+ "x224 (window preserved).");
			}
		}
		invalidateResolvedCaches();
	}

	/** Reads an int from the persisted {@code config} map only, bypassing the transient overlay. */
	private int persistedInt(SonicConfiguration key, int fallback) {
		Object v = (config != null) ? config.get(key.name()) : null;
		if (v == null) {
			v = defaults.get(key.name());
		}
		if (v instanceof Number n) {
			return n.intValue();
		}
		if (v != null) {
			try {
				return Integer.parseInt(v.toString());
			} catch (NumberFormatException ignored) {
				// fall through
			}
		}
		return fallback;
	}

	public void setConfigValue(SonicConfiguration key, Object value) {
		if (config == null) {
			config = new HashMap<>();
		}
		config.put(key.name(), value);
		invalidateResolvedCaches();
	}

	/** Persisted preferences, deliberately excluding session/derived overlays. */
	Map<SonicConfiguration, Object> settingsSnapshot() {
		Map<SonicConfiguration, Object> values = new EnumMap<>(SonicConfiguration.class);
		for (SonicConfiguration key : ConfigCatalog.emitOrder()) {
			values.put(key, config.getOrDefault(key.name(), defaults.get(key.name())));
		}
		if (configReadFailed) {
			values.put(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED, Boolean.FALSE);
		}
		return values;
	}

	/** Publish a validated settings patch before making it visible to readers. */
	void applySettings(Map<SonicConfiguration, Object> changes) throws IOException {
		applySettings(changes, Map.of());
	}

	Object hubPreference(HubPreference preference) {
		return config.get(preference.storageKey());
	}

	void applySettings(Map<SonicConfiguration, Object> changes, Map<HubPreference, String> preferences)
			throws IOException {
		if (configReadFailed) {
			throw new IOException(
					"Cannot persist settings after startup configuration read failure; original file left in place");
		}
		Map<String, Object> candidate = new HashMap<>(config);
		changes.forEach((key, value) -> candidate.put(key.name(), value));
		preferences.forEach((key, value) -> candidate.put(key.storageKey(), value));
        // The scope selector replaces the old UI switch. Publish its legacy
        // launch/tool gate atomically without showing a duplicate unsaved row.
        if (changes.containsKey(SonicConfiguration.REWIND_BUDGET_SCOPE))
            candidate.put(SonicConfiguration.LIVE_REWIND_ENABLED.name(),
                    !"off".equals(changes.get(SonicConfiguration.REWIND_BUDGET_SCOPE)));
		preserveUnknownConfigFields();
		writeStringAtomically(resolveConfigFile().toPath(), new ConfigYamlWriter().write(candidate));
		configSourceNeedingPreservation = null;
		config = candidate;
		invalidateResolvedCaches();
	}

	public void setSessionOverride(SonicConfiguration key, Object value) {
		sessionOverrides.put(key.name(), value);
		if (key == SonicConfiguration.MAIN_CHARACTER_CODE || key == SonicConfiguration.SIDEKICK_CHARACTER_CODE) {
			sessionTeamOwner = null;
		}
		invalidateResolvedCaches();
	}

	@com.openggf.game.EngineOnly
	public void clearSessionOverride(SonicConfiguration key) {
		sessionOverrides.remove(key.name());
		if (key == SonicConfiguration.MAIN_CHARACTER_CODE || key == SonicConfiguration.SIDEKICK_CHARACTER_CODE) {
			sessionTeamOwner = null;
		}
		invalidateResolvedCaches();
	}

	public void clearSessionOverrides() {
		sessionOverrides.clear();
		sessionTeamOwner = null;
		invalidateResolvedCaches();
	}

	void claimSessionTeam(Object owner) {
		sessionTeamOwner = owner;
	}

	Object sessionTeamOwner() {
		return sessionTeamOwner;
	}

	public boolean hasSessionOverride(SonicConfiguration key) {
		return sessionOverrides.containsKey(key.name());
	}

	public void saveConfig() {
		saveConfigInternal();
	}

	/**
	 * Persists the current user map and reports whether the replacement was
	 * published. Migration callers must not retire their legacy source until
	 * this boundary succeeds.
	 */
	private boolean saveConfigInternal() {
		if (configReadFailed) {
			LOGGER.warning(
					"Skipping config.yaml save after startup configuration read failure; leaving existing file in place");
			return false;
		}
		File target = resolveConfigFile();
		try {
			String yaml = new ConfigYamlWriter().write(config);
			preserveUnknownConfigFields();
			writeStringAtomically(target.toPath(), yaml);
			configSourceNeedingPreservation = null;
			return true;
		} catch (IOException e) {
			LOGGER.log(Level.WARNING, "Failed to save config.yaml", e);
			return false;
		}
	}

	/** Never erase fields this build does not understand without keeping their original bytes. */
	private void preserveUnknownConfigFields() throws IOException {
		Path source = configSourceNeedingPreservation;
		if (source == null) return;
		if (!Files.isRegularFile(source)) {
			throw new IOException("Cannot preserve original configuration: " + source);
		}
		for (int index = 0; index < 1000; index++) {
			String suffix = index == 0 ? ".bak" : ".bak." + index;
			Path backup = source.resolveSibling(source.getFileName().toString() + suffix);
			try {
				// COPY, never move: failure to publish the new YAML leaves the live source intact.
				Files.copy(source, backup);
				LOGGER.info("Preserved configuration with unknown fields at " + backup.getFileName());
				return;
			} catch (java.nio.file.FileAlreadyExistsException occupied) {
				// Another build or save owns this backup; reserve the next name without replacing it.
			}
		}
		throw new IOException("Could not reserve a configuration backup beside " + source);
	}

	static void writeStringAtomically(Path target, String content) throws IOException {
		Path absoluteTarget = target.toAbsolutePath();
		Path parent = absoluteTarget.getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		Path temp = Files.createTempFile(parent, absoluteTarget.getFileName() + ".", ".tmp");
		try {
			Files.writeString(temp, content, StandardCharsets.UTF_8);
			try {
				Files.move(temp, absoluteTarget,
						StandardCopyOption.ATOMIC_MOVE,
						StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, absoluteTarget, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	private static boolean quarantineUnreadableConfig(File configFile) {
		if (configFile == null) {
			return false;
		}
		try {
			Path quarantined = moveToUniqueSibling(configFile.toPath(), ".corrupt");
			LOGGER.warning("Unreadable config.yaml moved to " + quarantined.getFileName());
			return true;
		} catch (IOException moveFailure) {
			LOGGER.log(Level.WARNING,
					"Failed to quarantine unreadable config.yaml; leaving it in place", moveFailure);
			return false;
		}
	}

	private static Path moveToUniqueSibling(Path source, String suffix) throws IOException {
		Path absoluteSource = source.toAbsolutePath();
		Path target = uniqueSibling(absoluteSource.resolveSibling(
				absoluteSource.getFileName().toString() + suffix));
		try {
			Files.move(absoluteSource, target, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(absoluteSource, target);
		}
		return target;
	}

	private static Path uniqueSibling(Path preferred) throws IOException {
		if (Files.notExists(preferred) && !Files.isSymbolicLink(preferred)) {
			return preferred;
		}
		for (int i = 1; i < 1000; i++) {
			Path candidate = preferred.resolveSibling(preferred.getFileName().toString() + "." + i);
			if (Files.notExists(candidate) && !Files.isSymbolicLink(candidate)) {
				return candidate;
			}
		}
		throw new IOException("Could not find unique backup name for " + preferred);
	}

	/** Whether configuration was read from an existing file when this service was created. */
	boolean loadedFromExistingFile() {
		return loadedFromExistingFile;
	}

	public void ensureConfigFileExists() {
		if (configReadFailed) {
			LOGGER.warning(
					"Skipping config.yaml creation after startup configuration read failure; leaving existing configuration in place");
			return;
		}
		Path target = resolveConfigFile().toPath();
		if (Files.notExists(target) && !Files.isSymbolicLink(target)) {
			saveConfig();
		}
	}

	@com.openggf.game.EngineOnly
	public synchronized static SonicConfigurationService getInstance() {
		if (sonicConfigurationService == null) {
			sonicConfigurationService = new SonicConfigurationService();
		}
		return sonicConfigurationService;
	}

	/**
	 * Resets the singleton instance. Used by tests that need a fresh
	 * configuration with defaults re-applied.
	 */
	static void resetStaticInstance() {
		sonicConfigurationService = null;
	}

	public void resetToDefaults() {
		config = new HashMap<>();
		defaults = new HashMap<>();
		sessionOverrides.clear();
		applyMavenOutputOverrides();
		invalidateResolvedCaches();
		applyDefaults();
		// Re-derive SCREEN_WIDTH_PIXELS (and related) from the freshly-set
		// DISPLAY_ASPECT=NATIVE_4_3 default so any widescreen value left in
		// transientResolved from the singleton constructor is discarded.
		// Without this call a developer's ULTRA_21_9 config.yaml would leave
		// SCREEN_WIDTH_PIXELS=528 in the overlay even after the test harness
		// calls resetToDefaults(), silently widening trace and headless test runs.
		resolveDisplayAspect();
	}

	/** Warn on ENUM-typed values outside their allowed set and reset them to the registered default. */
	private void validateEnumeratedValues() {
		for (SonicConfiguration key : ConfigCatalog.emitOrder()) {
			ConfigKeyMeta meta = ConfigCatalog.meta(key);
			if (meta.type() != ConfigType.ENUM) {
				continue;
			}
			Object value = config.get(key.name());
			if (value == null) {
				continue;
			}
			if (!meta.allowedValues().contains(value.toString())) {
				Object fallback = defaults.get(key.name());
				LOGGER.warning("Invalid value '" + value + "' for " + meta.path()
						+ "; allowed " + meta.allowedValues() + ". Defaulting to '" + fallback + "'.");
				config.remove(key.name());
				invalidateResolvedCaches();
			}
		}
	}

	private boolean normalizeDisplayShaderSelection(Map<String, Object> config) {
		if (config == null) {
			return false;
		}
		String key = SonicConfiguration.DISPLAY_SHADER_SELECTION.name();
		Object value = config.get(key);
		boolean parsedFromUnquotedOff = Boolean.FALSE.equals(value)
				|| (value instanceof String str && "false".equalsIgnoreCase(str.trim()));
		if (!parsedFromUnquotedOff) {
			return false;
		}
		config.put(key, "OFF");
		invalidateResolvedCaches();
		return true;
	}

	private boolean applyDefaults() {
		if (config == null) {
			config = new HashMap<>();
		}
		defaultInsertedSinceLastApply = false;
		putDefault(SonicConfiguration.UI_LANGUAGE, "auto");
		// Fill in core defaults if missing to keep tests and headless runs stable.
		putDefault(SonicConfiguration.SCREEN_WIDTH, 640);
		putDefault(SonicConfiguration.SCREEN_WIDTH_PIXELS, 320);
		putDefault(SonicConfiguration.SCREEN_HEIGHT, 448);
		putDefault(SonicConfiguration.SCREEN_HEIGHT_PIXELS, 224);
		putDefault(SonicConfiguration.SCALE, 1.0);
		// Keep the release default off; developers can enable this for debug keys.
		putDefault(SonicConfiguration.DEBUG_VIEW_ENABLED, false);
		putDefault(SonicConfiguration.EDITOR_ENABLED, false);
		putDefault(SonicConfiguration.SKIP_MOD_ZONE_TITLE_CARDS, true);
		putDefault(SonicConfiguration.DISPLAY_COLOR_PROFILE, "RAW_RGB");
		putDefault(SonicConfiguration.DISPLAY_COLOR_EXPANSION, "FULL");
		putDefaultKey(SonicConfiguration.DISPLAY_COLOR_PROFILE_TOGGLE_KEY, GLFW_KEY_V);
		putDefaultKey(SonicConfiguration.DISPLAY_INTERPOLATION_TOGGLE_KEY, GLFW_KEY_N);
		putDefault(SonicConfiguration.DISPLAY_ASPECT, "NATIVE_4_3");
		putDefault(SonicConfiguration.WIDESCREEN_DEADZONE_MODE, "PROPORTIONAL");
		putDefault(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
		putDefault(SonicConfiguration.OBJECT_SLOT_CAPACITY, "AUTO");
		putDefault(SonicConfiguration.WIDESCREEN_DORMANT_STYLE, "NORMAL");
		putDefault(SonicConfiguration.DISPLAY_HUD_ANCHOR, "DEFAULT");
		putDefault(SonicConfiguration.DISPLAY_HUD_TIME_HUNDREDTHS, false);
		putDefault(SonicConfiguration.DISPLAY_INPUT_VISUALISER, false);
		putDefault(SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS, false);
		putDefault(SonicConfiguration.DISPLAY_SPRITE_SCANLINE_LIMIT, false);
		putDefault(SonicConfiguration.DISPLAY_HUB_SCREENSAVER, true);
		putDefault(SonicConfiguration.S2_SPECIAL_STAGE_DISPLAY, "ORIGINAL");
		putDefault(SonicConfiguration.S3K_SPECIAL_STAGE_DISPLAY, "ORIGINAL");
		putDefault(SonicConfiguration.SCD_SPECIAL_STAGE_DISPLAY, "ORIGINAL");
		putDefaultKey(SonicConfiguration.SPECIAL_STAGE_DISPLAY_TOGGLE_KEY, GLFW_KEY_H);
		putDefault(SonicConfiguration.DISPLAY_WINDOW_AUTOSIZE, true);
		putDefault(SonicConfiguration.DISPLAY_WINDOW_MODE, "WINDOWED");
		putDefault(SonicConfiguration.DISPLAY_SCALING, "INTEGER");
		putDefault(SonicConfiguration.DISPLAY_SHADER_LIBRARY_ROOT, "shaders");
		putDefault(SonicConfiguration.DISPLAY_SHADER_SELECTION, "OFF");
		putDefaultKey(SonicConfiguration.DISPLAY_SHADER_NEXT_KEY, GLFW_KEY_RIGHT_BRACKET);
		putDefaultKey(SonicConfiguration.DISPLAY_SHADER_PREVIOUS_KEY, GLFW_KEY_LEFT_BRACKET);
		putDefaultKey(SonicConfiguration.DISPLAY_SHADER_PICKER_KEY, GLFW_KEY_BACKSLASH);
		putDefault(SonicConfiguration.DISPLAY_SHADER_DEFAULT_PHASE, "PRESENTATION");
		putDefault(SonicConfiguration.DAC_INTERPOLATE, false);
		putDefault(SonicConfiguration.FM6_DAC_OFF, true); // Default true for Sonic 2 parity
		putDefault(SonicConfiguration.AUDIO_ENABLED, true);
        putDefault(SonicConfiguration.AUDIO_MUSIC_VOLUME, 100);
        putDefault(SonicConfiguration.AUDIO_SFX_VOLUME, 100);
        putDefault(SonicConfiguration.AUDIO_HUB_MUSIC_ENABLED, false);
        putDefault(SonicConfiguration.AUDIO_HUB_MUSIC_VOLUME, 20);
        putDefault(SonicConfiguration.AUDIO_SONIC_CD_SOUNDTRACK, "GAME");
        putDefault(SonicConfiguration.MULTIPLAYER_CENSOR_PROFANITY, true);
        putDefault(SonicConfiguration.MULTIPLAYER_CHAT_DISABLED, false);
        putDefault(SonicConfiguration.HUB_LAST_GAME, "s2");
        putDefault(SonicConfiguration.HUB_SONIC_CD_USA, "");
        putDefault(SonicConfiguration.HUB_SONIC_CD_JAPAN, "");
        putDefault(SonicConfiguration.HUB_SONIC_CD_EUROPE, "");
        putDefault(SonicConfiguration.HUB_DISMISSED_NOTICES, "");
        putDefault(SonicConfiguration.SETUP_GUIDE, "");
        putDefault(SonicConfiguration.HUB_CONTINUE_S1_CHARACTER, "");
        putDefault(SonicConfiguration.HUB_CONTINUE_S1_ZONE, -1);
        putDefault(SonicConfiguration.HUB_CONTINUE_S1_ACT, 0);
        putDefault(SonicConfiguration.HUB_CONTINUE_S2_CHARACTER, "");
        putDefault(SonicConfiguration.HUB_CONTINUE_S2_ZONE, -1);
        putDefault(SonicConfiguration.HUB_CONTINUE_S2_ACT, 0);
        putDefault(SonicConfiguration.HUB_CONTINUE_S3K_CHARACTER, "");
        putDefault(SonicConfiguration.HUB_CONTINUE_S3K_ZONE, -1);
        putDefault(SonicConfiguration.HUB_CONTINUE_S3K_ACT, 0);
		putDefault(SonicConfiguration.AUDIO_INTERNAL_RATE_OUTPUT, false);
		putDefault(SonicConfiguration.AUDIO_FM_CORE, "fast");
		putDefault(SonicConfiguration.AUDIO_FM_CORE_TOGGLE_KEY, "");
		putDefault(SonicConfiguration.REGION, "NTSC");
		putDefaultKey(SonicConfiguration.UP, GLFW_KEY_UP);
		putDefaultKey(SonicConfiguration.DOWN, GLFW_KEY_DOWN);
		putDefaultKey(SonicConfiguration.LEFT, GLFW_KEY_LEFT);
		putDefaultKey(SonicConfiguration.RIGHT, GLFW_KEY_RIGHT);
		putDefaultKey(SonicConfiguration.P1_A, GLFW_KEY_SPACE);
		putDefault(SonicConfiguration.P1_B, "");
		putDefault(SonicConfiguration.P1_C, "");
		putDefault(SonicConfiguration.P1_X, "");
		putDefault(SonicConfiguration.P1_Y, "");
		putDefault(SonicConfiguration.P1_Z, "");
		putDefaultKey(SonicConfiguration.START, GLFW_KEY_ENTER);
		putDefaultKey(SonicConfiguration.P2_UP, GLFW_KEY_I);
		putDefaultKey(SonicConfiguration.P2_DOWN, GLFW_KEY_K);
		putDefaultKey(SonicConfiguration.P2_LEFT, GLFW_KEY_J);
		putDefaultKey(SonicConfiguration.P2_RIGHT, GLFW_KEY_L);
		putDefaultKey(SonicConfiguration.P2_A, GLFW_KEY_RIGHT_SHIFT);
		putDefault(SonicConfiguration.P2_B, "");
		putDefault(SonicConfiguration.P2_C, "");
		putDefault(SonicConfiguration.P2_X, "");
		putDefault(SonicConfiguration.P2_Y, "");
		putDefault(SonicConfiguration.P2_Z, "");
		putDefaultKey(SonicConfiguration.P2_START, GLFW_KEY_BACKSPACE);
		putDefault(SonicConfiguration.CONTROLLER_ENABLED, true);
		putDefault(SonicConfiguration.CONTROLLER_DEADZONE, 0.35);
		putDefault(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
		putDefault(SonicConfiguration.CONTROLLER_PLAYER2, "auto");
		putDefaultKey(SonicConfiguration.TEST, GLFW_KEY_T);
		putDefaultKey(SonicConfiguration.NEXT_ACT, GLFW_KEY_PAGE_UP);
		putDefaultKey(SonicConfiguration.NEXT_ZONE, GLFW_KEY_PAGE_DOWN);
		putDefaultKey(SonicConfiguration.DEBUG_MODE_KEY, GLFW_KEY_D);
		putDefault(SonicConfiguration.LEVEL_DEBUG_MODE, "rom");
		putDefault(SonicConfiguration.FPS, "AUTO");
		putDefault(SonicConfiguration.DISPLAY_PACING, "AUTO");
		putDefault(SonicConfiguration.DISPLAY_INTERPOLATION, false);
		putDefault(SonicConfiguration.LOAD_TIME_SIMULATION, "FAST");
		putDefault(SonicConfiguration.CONFIG_PRESERVE_EXPLICIT_DEFAULTS, false);
		putDefaultKey(SonicConfiguration.SPECIAL_STAGE_KEY, GLFW_KEY_TAB);
		putDefaultKey(SonicConfiguration.SPECIAL_STAGE_COMPLETE_KEY, GLFW_KEY_END);
		putDefaultKey(SonicConfiguration.SPECIAL_STAGE_FAIL_KEY, GLFW_KEY_DELETE);
		putDefaultKey(SonicConfiguration.SPECIAL_STAGE_SPRITE_DEBUG_KEY, GLFW_KEY_F12);
		putDefaultKey(SonicConfiguration.SPECIAL_STAGE_PLANE_DEBUG_KEY, GLFW_KEY_F3);
		putDefaultKey(SonicConfiguration.PAUSE_KEY, GLFW_KEY_ENTER);
		putDefaultKey(SonicConfiguration.FRAME_STEP_KEY, GLFW_KEY_Q);
		putDefault(SonicConfiguration.PLAYBACK_MOVIE_PATH, "");
		putDefault(SonicConfiguration.PLAYBACK_TOGGLE_KEY, "");
		putDefault(SonicConfiguration.PLAYBACK_LOAD_KEY, "");
		putDefault(SonicConfiguration.PLAYBACK_PLAY_PAUSE_KEY, "");
		putDefault(SonicConfiguration.PLAYBACK_STEP_BACK_KEY, "");
		putDefault(SonicConfiguration.PLAYBACK_STEP_FORWARD_KEY, "");
		putDefault(SonicConfiguration.PLAYBACK_JUMP_BACK_KEY, "");
		putDefault(SonicConfiguration.PLAYBACK_JUMP_FORWARD_KEY, "");
		putDefault(SonicConfiguration.PLAYBACK_FAST_RATE_KEY, "");
		putDefault(SonicConfiguration.PLAYBACK_RESET_TO_START_KEY, "");
		putDefault(SonicConfiguration.PLAYBACK_START_OFFSET_FRAME, 0);
		putDefaultKey(SonicConfiguration.RECORDING_RECORD_KEY, GLFW_KEY_F9);
		putDefaultKey(SonicConfiguration.TRACE_REWIND_KEY, GLFW_KEY_R);
		putDefault(SonicConfiguration.TRACE_SHOW_DESYNC_GHOSTS, true);
		putDefault(SonicConfiguration.TRACE_SHOW_GAME_HUD, true);
		putDefault(SonicConfiguration.TRACE_SHOW_DEBUG_HUD, false);
		putDefault(SonicConfiguration.CAPTURE_OUTPUT_DIR, "target/trace-videos");
		putDefault(SonicConfiguration.CAPTURE_SCALE, 4);
		putDefault(SonicConfiguration.CAPTURE_FPS, 60);
		putDefault(SonicConfiguration.CAPTURE_CODEC, "ffv1");
		putDefault(SonicConfiguration.CAPTURE_AUDIO_CODEC, "flac");
		putDefault(SonicConfiguration.CAPTURE_CONTAINER, "mkv");
		putDefault(SonicConfiguration.CAPTURE_QUEUE_BUDGET_MB, 192);
		putDefault(SonicConfiguration.CAPTURE_ENCODER_THREADS, 0);
		putDefault(SonicConfiguration.CAPTURE_ENCODER_PRESET, "fast");
		putDefault(SonicConfiguration.CAPTURE_FFMPEG_PASS1_ARGS, "default");
		putDefault(SonicConfiguration.CAPTURE_FFMPEG_PASS2_ARGS, "default");
		// putDefault, not putDefaultKey: the default carries its own modifier.
		putDefault(SonicConfiguration.CAPTURE_TOGGLE_KEY, "SHIFT+O");
		putDefault(SonicConfiguration.LIVE_REWIND_ENABLED, true);
        putDefault(SonicConfiguration.REWIND_BUDGET_SCOPE, "act");
        putDefault(SonicConfiguration.REWIND_BUDGET_SECONDS, "10");
        putDefault(SonicConfiguration.REWIND_REFILL_ON_LIFE_LOSS, true);
        putDefault(SonicConfiguration.REWIND_BONUS_STAGES, true);
        putDefault(SonicConfiguration.REWIND_SPECIAL_STAGES, true);
		putDefault(SonicConfiguration.LIVE_REWIND_DETERMINISM_AUDIT, false);
		putDefaultKey(SonicConfiguration.LIVE_REWIND_KEY, GLFW_KEY_R);
		putDefaultKey(SonicConfiguration.LIVE_REWIND_HALF_SPEED_KEY, GLFW_KEY_LEFT_CONTROL);
		putDefaultKey(SonicConfiguration.LIVE_REWIND_DOUBLE_SPEED_KEY, GLFW_KEY_LEFT_SHIFT);
		putDefault(SonicConfiguration.LIVE_REWIND_TAPE_COAST_ENABLED, false);
		putDefault(SonicConfiguration.LIVE_REWIND_TAPE_COAST_ACCELERATION, 0.25);
		putDefault(SonicConfiguration.LIVE_REWIND_TAPE_COAST_DECELERATION, 0.5);
		putDefault(SonicConfiguration.LIVE_REWIND_TAPE_COAST_MAX_STEPS, 4.0);
		putDefault(SonicConfiguration.LIVE_REWIND_TAPE_COAST_MIN_STEPS, 0.25);
		putDefault(SonicConfiguration.LIVE_REWIND_VHS_EFFECT, true);
		putDefault(SonicConfiguration.LIVE_REWIND_VHS_TEAR_BANDS, true);
		putDefault(SonicConfiguration.REWIND_HISTORY_SECONDS, 60);
		putDefault(SonicConfiguration.REWIND_AUDIO_HISTORY_LIMIT_TYPE, "time");
		putDefault(SonicConfiguration.REWIND_AUDIO_HISTORY_SECONDS, 60);
		putDefault(SonicConfiguration.REWIND_AUDIO_HISTORY_SIZE_MB, 10);
		putDefaultKey(SonicConfiguration.DEBUG_LAST_CHECKPOINT_KEY, GLFW_KEY_C);
		putDefaultKey(SonicConfiguration.LEVEL_SELECT_KEY, GLFW_KEY_F9);
		putDefault(SonicConfiguration.TITLE_SCREEN_ON_STARTUP, true);
		putDefault(SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
		putDefault(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
		putDefault(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
		putDefault(SonicConfiguration.HEROES_MODE, false);
		putDefaultKey(SonicConfiguration.HEROES_SWITCH_BACK_KEY, GLFW_KEY_A);
		putDefaultKey(SonicConfiguration.HEROES_SWITCH_FORWARD_KEY, GLFW_KEY_S);
		putDefault(SonicConfiguration.DATA_SELECT_EXTRA_PLAYER_COMBOS, "");
		putDefault(SonicConfiguration.SONIC_1_ROM, "s1.gen");
		putDefault(SonicConfiguration.SONIC_2_ROM, "s2.gen");
		putDefault(SonicConfiguration.SONIC_3K_ROM, "s3k.gen");
		putDefault(SonicConfiguration.SONIC_CD_DISC, "");
        putDefault(SonicConfiguration.SONIC_3_ROM, "");
        putDefault(SonicConfiguration.SONIC_KNUCKLES_ROM, "");
        putDefault(SonicConfiguration.KNUCKLES_IN_SONIC_2_ROM, "");
		putDefault(SonicConfiguration.ROMS_DIRECTORY, ".");
		putDefault(SonicConfiguration.ROMS_PREFER_COMPOSITE, false);
		// Migrate renamed config key: S3K_SKIP_AIZ1_INTRO → S3K_SKIP_INTROS
		if (config.containsKey("S3K_SKIP_AIZ1_INTRO")) {
			if (!config.containsKey(SonicConfiguration.S3K_SKIP_INTROS.name())) {
				config.put(SonicConfiguration.S3K_SKIP_INTROS.name(), config.get("S3K_SKIP_AIZ1_INTRO"));
			}
			config.remove("S3K_SKIP_AIZ1_INTRO");
			defaultInsertedSinceLastApply = true;
		}
		putDefault(SonicConfiguration.S3K_SKIP_INTROS, false);
		putDefault(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
		putDefault(SonicConfiguration.DEFAULT_ROM, "s2");
		putDefaultKey(SonicConfiguration.SUPER_SONIC_DEBUG_KEY, GLFW_KEY_U);
		putDefaultKey(SonicConfiguration.GIVE_EMERALDS_KEY, GLFW_KEY_E);
		putDefault(SonicConfiguration.HYPER_FORM_DEBUG_KEY, "SHIFT+U");
		putDefault(SonicConfiguration.GIVE_SUPER_EMERALDS_KEY, "SHIFT+E");
		putDefault(SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP, true);
		putDefault(SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, true);
		putDefault(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
		putDefault(SonicConfiguration.CROSS_GAME_S1_DATA_SELECT_IMAGE_GEN_OVERRIDE, false);
		putDefault(SonicConfiguration.CROSS_GAME_S2_DATA_SELECT_IMAGE_GEN_OVERRIDE, false);
		putDefaultKey(SonicConfiguration.CROSS_GAME_S1_DATA_SELECT_IMAGE_COORD_LOG_KEY, GLFW_KEY_APOSTROPHE);
		putDefault(SonicConfiguration.CROSS_GAME_SOURCE, "s2");
		putDefault(SonicConfiguration.CROSS_GAME_DONATIONS, "");
		putDefault(SonicConfiguration.LAUNCH_CD_DONATIONS, "");
		putDefault(SonicConfiguration.LAUNCH_S1_DONATIONS, "");
		putDefault(SonicConfiguration.LAUNCH_S2_DONATIONS, "");
		putDefault(SonicConfiguration.LAUNCH_S3K_DONATIONS, "");
		putDefault(SonicConfiguration.LAUNCH_CD_REWIND, "global");
		putDefault(SonicConfiguration.LAUNCH_CD_CROSS_GAME_SOURCE, "off");
		putDefault(SonicConfiguration.LAUNCH_CD_DEBUG_TOOLS, "global");
		putDefault(SonicConfiguration.LAUNCH_CD_ASPECT, "global");
		putDefault(SonicConfiguration.LAUNCH_CD_MAIN_CHARACTER, "sonic");
		putDefault(SonicConfiguration.LAUNCH_CD_SIDEKICK, "none");
		putDefault(SonicConfiguration.LAUNCH_S1_REWIND, "global");
		putDefault(SonicConfiguration.LAUNCH_S1_CROSS_GAME_SOURCE, "off");
		putDefault(SonicConfiguration.LAUNCH_S1_DEBUG_TOOLS, "global");
		putDefault(SonicConfiguration.LAUNCH_S1_ASPECT, "global");
		putDefault(SonicConfiguration.LAUNCH_S1_MAIN_CHARACTER, "sonic");
		putDefault(SonicConfiguration.LAUNCH_S1_SIDEKICK, "none");
		putDefault(SonicConfiguration.LAUNCH_S2_REWIND, "global");
		putDefault(SonicConfiguration.LAUNCH_S2_CROSS_GAME_SOURCE, "off");
		putDefault(SonicConfiguration.LAUNCH_S2_DEBUG_TOOLS, "global");
		putDefault(SonicConfiguration.LAUNCH_S2_ASPECT, "global");
		putDefault(SonicConfiguration.LAUNCH_S2_MAIN_CHARACTER, "sonic");
		putDefault(SonicConfiguration.LAUNCH_S2_SIDEKICK, "tails");
		putDefault(SonicConfiguration.LAUNCH_S3K_REWIND, "global");
		putDefault(SonicConfiguration.LAUNCH_S3K_CROSS_GAME_SOURCE, "off");
		putDefault(SonicConfiguration.LAUNCH_S3K_DEBUG_TOOLS, "global");
		putDefault(SonicConfiguration.LAUNCH_S3K_ASPECT, "global");
		putDefault(SonicConfiguration.LAUNCH_S3K_MAIN_CHARACTER, "sonic");
		putDefault(SonicConfiguration.LAUNCH_S3K_SIDEKICK, "tails");
		putDefault(SonicConfiguration.LAUNCH_S3K_SOUNDTRACK, "s3k");
		putDefault(SonicConfiguration.S3K_USE_SONIC_3_MUSIC, false);
		putDefault(SonicConfiguration.LAUNCH_S3K_KNUCKLES_INTRO, false);
		putDefault(SonicConfiguration.S3K_KNUCKLES_INTRO, false);
		putDefault(SonicConfiguration.TEST_MODE_ENABLED, false);
		putDefault(SonicConfiguration.TRACE_CATALOG_DIR, "src/test/resources/traces");
		putDefault(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED, true);
		putDefault(SonicConfiguration.DISCORD_RICH_PRESENCE_SHOW_TIMER, true);
		putDefault(SonicConfiguration.DISCORD_RICH_PRESENCE_SHOW_ZONE, true);
		invalidateResolvedCaches();
		return defaultInsertedSinceLastApply;
	}

	/**
	 * Maven may provide the worktree-local diagnostics directory. Keep an
	 * explicitly configured capture path unchanged, but place the bundled
	 * default beneath that target-derived directory when it is available.
	 */
	private void applyMavenOutputOverrides() {
		String diagnostics = System.getProperty("openggf.test.diagnostics");
		if (diagnostics == null || diagnostics.isBlank()) {
			return;
		}
		Object configured = config == null
				? null
				: config.get(SonicConfiguration.CAPTURE_OUTPUT_DIR.name());
		if (configured == null || "target/trace-videos".equals(configured.toString())) {
			sessionOverrides.put(SonicConfiguration.CAPTURE_OUTPUT_DIR.name(),
					Path.of(diagnostics, "trace-videos").toString());
			invalidateResolvedCaches();
		}
	}

	/**
	 * Registers a default. Defaults are never copied into the user map: the
	 * file only ever holds settings the player set, so a default that changes
	 * in a later build applies to every install that never touched the key.
	 */
	private void putDefault(SonicConfiguration key, Object value) {
		defaults.put(key.name(), value);
	}

	private void putDefaultKey(SonicConfiguration key, int glfwKeyCode) {
		putDefault(key, GlfwKeyNameResolver.nameOf(glfwKeyCode));
	}

	private Map<String, Object> readYamlFlat(File file) throws IOException {
		Map<String, Object> nested = EngineMappers.yaml().readValue(file, MAP_TYPE);
		if (nested == null) {
			throw com.fasterxml.jackson.databind.JsonMappingException.from(
					(com.fasterxml.jackson.core.JsonParser) null, "Configuration must be a YAML mapping");
		}
		Object format = nested.remove(ConfigYamlWriter.FORMAT_KEY);
		sparseFormatDeclared = format != null
				&& String.valueOf(format).trim().equals(String.valueOf(ConfigYamlWriter.SPARSE_FORMAT));
		return flattenAndWarn(nested, file.toPath().toAbsolutePath().normalize());
	}

	private Map<String, Object> flattenAndWarn(Map<String, Object> nested, Path source) {
		ConfigFlattener.Result result = ConfigFlattener.flatten(nested);
		if (!result.unknownKeys().isEmpty()) configSourceNeedingPreservation = source;
		for (String unknown : result.unknownKeys()) {
			LOGGER.warning("Unknown config key ignored: " + unknown);
		}
		return result.flat();
	}

	/**
	 * Finds config.yaml next to the native image executable binary.
	 * Uses ProcessHandle to determine the executable path.
	 */
	private static File findConfigNextToExecutable() {
		try {
			String cmd = com.openggf.platform.PlatformRuntime.hostOrDesktop().executableCommand();
			if (!cmd.isEmpty()) {
				return resolveNativeConfigForExecutable(new File(cmd));
			}
		} catch (Exception ignored) {
		}
		return null;
	}

	static File resolveNativeConfigForExecutable(File executable) {
		if (executable == null) {
			return null;
		}
		File execDir = executable.isDirectory() ? executable : executable.getParentFile();
		if (execDir == null) {
			return null;
		}
		File bundleSiblingConfig = macosAppBundleSiblingConfig(execDir);
		if (bundleSiblingConfig != null) {
			return bundleSiblingConfig;
		}
		return new File(execDir, "config.yaml");
	}

	private static File macosAppBundleSiblingConfig(File execDir) {
		File contentsDir = execDir.getParentFile();
		File appBundle = contentsDir == null ? null : contentsDir.getParentFile();
		if (!"MacOS".equals(execDir.getName())
				|| contentsDir == null
				|| !"Contents".equals(contentsDir.getName())
				|| appBundle == null
				|| !appBundle.getName().endsWith(".app")) {
			return null;
		}
		File appParent = appBundle.getParentFile();
		return appParent == null ? null : new File(appParent, "config.yaml");
	}

	/**
	 * Resolves a relative filename against user.dir. In GraalVM native images
	 * launched from macOS Finder, getcwd() is broken so File("relative") may
	 * resolve against the wrong directory. This ensures consistent behavior.
	 */
	/**
	 * Writes the bundled {@code config.yaml} to {@code config.yaml.example}
	 * beside wherever the player's own {@code config.yaml} is looked for,
	 * overwriting it on every run.
	 *
	 * <p>A player's {@code config.yaml} is the values they have changed, and
	 * once written it never regains the comments, new keys, or worked examples
	 * that the bundled template gains later. Refreshing a sibling example file
	 * means the current documented template is always readable next to their
	 * own, to consult or to copy over.
	 *
	 * <p>Deliberately never touches {@code config.yaml} itself: overwriting a
	 * player's settings to give them comments would be a poor trade. Failure is
	 * logged and ignored — a read-only install directory must not stop the game
	 * starting.
	 */
	private void publishBundledConfigExample() {
		File target = new File(resolveConfigFile().getAbsoluteFile().getParent(),
				"config.yaml.example");
		try (InputStream is = getClass().getResourceAsStream("/config.yaml")) {
			if (is == null) {
				return;
			}
			java.nio.file.Files.copy(is, target.toPath(),
					java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException | RuntimeException e) {
			LOGGER.log(Level.FINE, "Could not refresh config.yaml.example", e);
		}
	}

	private File resolveRelativeFile(String name) {
		File f = new File(name);
		if (!f.isAbsolute()) {
			if (configDirectoryOverride != null) {
				return configDirectoryOverride.resolve(name).toFile();
			}
			var storage = com.openggf.platform.PlatformRuntime.storage();
			return name.equals("config.yaml") ? storage.configuration().toFile() : storage.userPath(f.toPath()).toFile();
		}
		return f;
	}

	private File resolveConfigFile() {
		return nativeConfigFile != null ? nativeConfigFile : resolveRelativeFile("config.yaml");
	}

	/**
	 * A legacy {@code config.json} is only ever the predecessor of the selected
	 * {@code config.yaml}, so it is read and backed up beside that file — never in
	 * an unrelated process working directory, where it may belong to something else.
	 */
	private File resolveLegacyConfigFile() {
		return new File(resolveConfigFile().getAbsoluteFile().getParentFile(), "config.json");
	}

	@FunctionalInterface
	interface ConfigFileReader {
		Map<String, Object> read(File file) throws IOException;
	}

	/**
	 * Bare key code of a registered default, which may itself carry modifiers
	 * (e.g. {@code "SHIFT+O"}). KeyChord handles the Number, name and raw-code
	 * forms, so a chorded default resolves to its key rather than to unbound.
	 */
	private static int resolveKeyCode(Object value) {
		return KeyChord.parse(value).keyCode();
	}
}
