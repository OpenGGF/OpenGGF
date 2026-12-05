package com.openggf.graphics.text;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.Configuration;
import org.lwjgl.system.JNI;
import com.openggf.platform.memory.MemoryStack;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.memory.NativePointers;
import com.openggf.platform.memory.MemoryUtil;
import org.lwjgl.util.freetype.FT_Bitmap;
import org.lwjgl.util.freetype.FT_Face;
import org.lwjgl.util.freetype.FT_GlyphSlot;
import org.lwjgl.util.harfbuzz.hb_glyph_info_t;
import org.lwjgl.util.harfbuzz.hb_glyph_position_t;

import java.io.IOException;
import java.io.InputStream;
import java.lang.Character.UnicodeScript;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.lwjgl.util.freetype.FreeType.*;
import static org.lwjgl.util.harfbuzz.HarfBuzz.*;

/**
 * A bundled OpenType font shaped by HarfBuzz and rasterized by FreeType at one pixel size.
 * Both libraries come from the LWJGL FreeType natives, whose build also exports the HarfBuzz
 * API (including the FreeType integration that the standalone LWJGL HarfBuzz library lacks).
 * All native calls share one lock: FreeType objects are not thread-safe.
 */
final class OpenTypeFace extends ShapingFace {
    private static final Logger LOG = Logger.getLogger(OpenTypeFace.class.getName());
    static final Object NATIVE_LOCK = new Object();
    private static final int[] NO_CARETS = new int[0];
    private static final int MAX_CARETS = 16;
    private static long library;
    private static Throwable libraryFailure;
    /** {@code hb_ot_layout_get_ligature_carets}; zero until looked up, -1 when unavailable. */
    private static long ligatureCaretsFunction;

    private final String resource;
    private final int pixels;
    private final Set<UnicodeScript> scripts;
    private final Map<Integer, GlyphBitmap> bitmaps = new HashMap<>();
    private final Map<Integer, Boolean> nominal = new HashMap<>();
    private final Map<Integer, int[]> ligatureCarets = new HashMap<>();
    private boolean opened;
    private static final class NativeAccess {
        private static final NativePointers POINTERS = PlatformRuntime.desktopHost().nativePointers();
    }

    private Throwable failure;
    private ByteBuffer data;
    private FT_Face face;
    private long font;
    private int ascent;
    private int descent;

    OpenTypeFace(String name, String resource, int pixels, Set<UnicodeScript> scripts) {
        super(name);
        this.resource = resource;
        this.pixels = pixels;
        this.scripts = Set.copyOf(scripts);
    }

    /** Opens FreeType once per process; HarfBuzz must bind to the same library first. */
    private static long library() {
        if (library != 0 || libraryFailure != null) return library;
        try {
            Configuration.HARFBUZZ_LIBRARY_NAME.set("freetype");
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer pointer = PointerBuffer.create(stack.malloc(NativeAccess.POINTERS.pointerSize()));
                check(FT_Init_FreeType(pointer), "FT_Init_FreeType");
                long openedLibrary = pointer.get(0);
                try {
                    // Resolve HarfBuzz before allocating any font data or FT_Face.
                    hb_version_string();
                    library = openedLibrary;
                } finally {
                    if (library == 0) FT_Done_FreeType(openedLibrary);
                }
            }
        } catch (Throwable failure) {
            libraryFailure = failure;
            LOG.log(Level.WARNING, "FreeType/HarfBuzz unavailable; complex-script host text will show "
                    + "missing-glyph boxes", failure);
        }
        return library;
    }

    private boolean open() {
        if (opened) return failure == null;
        opened = true;
        try {
            long lib = library();
            if (lib == 0) throw new IllegalStateException("FreeType unavailable", libraryFailure);
            byte[] bytes;
            try (InputStream in = OpenTypeFace.class.getClassLoader().getResourceAsStream(resource)) {
                if (in == null) throw new IOException("missing resource " + resource);
                bytes = in.readAllBytes();
            }
            // FreeType reads the font in place for the life of the face, which is the process.
            data = MemoryUtil.memAlloc(bytes.length).put(bytes).flip();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer pointer = PointerBuffer.create(stack.malloc(NativeAccess.POINTERS.pointerSize()));
                check(FT_New_Memory_Face(lib, data, 0, pointer), "FT_New_Memory_Face " + resource);
                face = FT_Face.create(pointer.get(0));
            }
            check(FT_Set_Pixel_Sizes(face, 0, pixels), "FT_Set_Pixel_Sizes");
            font = hb_ft_font_create_referenced(face.address());
            hb_ft_font_set_load_flags(font, loadFlags());
            ascent = (int) Math.ceil(face.size().metrics().ascender() / 64.0);
            descent = (int) Math.ceil(-face.size().metrics().descender() / 64.0);
            return true;
        } catch (Throwable thrown) {
            failure = thrown;
            LOG.log(Level.WARNING, "Host font " + resource + " is unavailable", thrown);
            return false;
        }
    }

    private static int loadFlags() {
        return FT_LOAD_DEFAULT | FT_FT_LOAD_TARGET_LIGHT;
    }

    private static void check(int error, String call) {
        if (error != 0) throw new IllegalStateException(call + " failed with FreeType error " + error);
    }

    @Override
    boolean available() {
        synchronized (NATIVE_LOCK) {
            return open();
        }
    }

    @Override
    int ascent() {
        synchronized (NATIVE_LOCK) {
            return open() ? ascent : 0;
        }
    }

    @Override
    int descent() {
        synchronized (NATIVE_LOCK) {
            return open() ? descent : 0;
        }
    }

    @Override
    boolean supportsScript(UnicodeScript script) {
        return scripts.contains(script) || script == UnicodeScript.COMMON || script == UnicodeScript.INHERITED;
    }

    /** Whether the font maps every non-ignorable codepoint of {@code cluster}. */
    boolean covers(String cluster) {
        synchronized (NATIVE_LOCK) {
            if (!open()) return false;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer glyph = stack.mallocInt(1);
                for (int i = 0; i < cluster.length(); ) {
                    int codePoint = cluster.codePointAt(i);
                    i += Character.charCount(codePoint);
                    if (BitmapFaceBase.ignorable(codePoint)) continue;
                    Boolean known = nominal.get(codePoint);
                    if (known == null) {
                        known = hb_font_get_nominal_glyph(font, codePoint, glyph) && glyph.get(0) != 0;
                        nominal.put(codePoint, known);
                    }
                    if (!known) return false;
                }
                return true;
            }
        }
    }

    /** HarfBuzz output for one run; positions are 26.6 fixed point, clusters are UTF-16 indices. */

    Run shape(String text, int start, int end, boolean rtl, UnicodeScript script, Locale language) {
        synchronized (NATIVE_LOCK) {
            if (!open()) return null;
            long buffer = hb_buffer_create();
            try {
                hb_buffer_set_cluster_level(buffer, HB_BUFFER_CLUSTER_LEVEL_MONOTONE_CHARACTERS);
                hb_buffer_add_utf16(buffer, text.subSequence(0, text.length()), start, end - start);
                hb_buffer_set_direction(buffer, rtl ? HB_DIRECTION_RTL : HB_DIRECTION_LTR);
                hb_buffer_set_script(buffer, hb_script_from_string(scriptTag(script)));
                String tag = language.toLanguageTag();
                if (!"und".equals(tag)) hb_buffer_set_language(buffer, hb_language_from_string(tag));
                hb_buffer_guess_segment_properties(buffer);
                hb_shape(font, buffer, null);
                int count = hb_buffer_get_length(buffer);
                hb_glyph_info_t.Buffer infos = hb_buffer_get_glyph_infos(buffer);
                hb_glyph_position_t.Buffer positions = hb_buffer_get_glyph_positions(buffer);
                Run run = new Run(new int[count], new int[count], new int[count], new int[count], new int[count]);
                for (int i = 0; i < count; i++) {
                    run.glyphs()[i] = infos.get(i).codepoint();
                    run.clusters()[i] = infos.get(i).cluster();
                    run.advances()[i] = positions.get(i).x_advance();
                    run.xOffsets()[i] = positions.get(i).x_offset();
                    run.yOffsets()[i] = positions.get(i).y_offset();
                }
                return run;
            } finally {
                hb_buffer_destroy(buffer);
            }
        }
    }

    /**
     * GDEF ligature caret offsets of {@code glyph} from its origin, ascending, in 26.6 pixels;
     * empty when the font lists none. Called directly: LWJGL's {@code OpenType} binding class
     * also binds symbols this native build does not export, so it cannot initialize here.
     */
    int[] ligatureCarets(int glyph) {
        synchronized (NATIVE_LOCK) {
            int[] cached = ligatureCarets.get(glyph);
            if (cached != null) return cached;
            int[] carets = NO_CARETS;
            // open() first: it selects the native library that HarfBuzz binds to.
            long function = open() ? ligatureCaretsFunction() : 0;
            if (function != 0) {
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    IntBuffer count = stack.ints(MAX_CARETS);
                    IntBuffer values = stack.mallocInt(MAX_CARETS);
                    int total = JNI.invokePPPI(font, HB_DIRECTION_LTR, glyph, 0,
                            NativeAccess.POINTERS.address(count), NativeAccess.POINTERS.address(values), function);
                    int written = Math.min(count.get(0), MAX_CARETS);
                    if (total > 0 && total == written) {
                        carets = new int[written];
                        for (int i = 0; i < written; i++) carets[i] = values.get(i);
                        Arrays.sort(carets);
                    }
                }
            }
            ligatureCarets.put(glyph, carets);
            return carets;
        }
    }

    private static long ligatureCaretsFunction() {
        if (ligatureCaretsFunction == 0) {
            // A native build without the symbol divides ligatures evenly instead.
            long address = org.lwjgl.util.harfbuzz.HarfBuzz.getLibrary()
                    .getFunctionAddress("hb_ot_layout_get_ligature_carets");
            ligatureCaretsFunction = address == 0 ? -1 : address;
        }
        return ligatureCaretsFunction == -1 ? 0 : ligatureCaretsFunction;
    }

    private static String scriptTag(UnicodeScript script) {
        // Unicode names are aliases, not ISO prefixes: Malayalam is Mlym,
        // Gurmukhi is Guru. ICU keeps the mapping data-driven for added fonts.
        return com.ibm.icu.lang.UScript.getShortName(
                com.ibm.icu.lang.UScript.getCodeFromName(script.name()));
    }

    @Override
    GlyphBitmap bitmap(int glyph) {
        synchronized (NATIVE_LOCK) {
            GlyphBitmap cached = bitmaps.get(glyph);
            if (cached != null) return cached;
            GlyphBitmap rendered = GlyphBitmap.EMPTY;
            if (open() && FT_Load_Glyph(face, glyph, loadFlags()) == 0) {
                FT_GlyphSlot slot = face.glyph();
                if (slot != null && FT_Render_Glyph(slot, FT_RENDER_MODE_NORMAL) == 0) {
                    FT_Bitmap bitmap = slot.bitmap();
                    int width = bitmap.width();
                    int height = bitmap.rows();
                    if (width > 0 && height > 0) {
                        ByteBuffer pixels = bitmap.buffer(Math.abs(bitmap.pitch()) * height);
                        byte[] alpha = new byte[width * height];
                        for (int y = 0; y < height; y++) {
                            int row = bitmap.pitch() >= 0 ? y : height - 1 - y;
                            for (int x = 0; x < width; x++) {
                                alpha[y * width + x] = pixels.get(row * Math.abs(bitmap.pitch()) + x);
                            }
                        }
                        rendered = new GlyphBitmap(width, height, slot.bitmap_left(), -slot.bitmap_top(), alpha);
                    }
                }
            }
            bitmaps.put(glyph, rendered);
            return rendered;
        }
    }
}
