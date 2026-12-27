package com.openggf.android;

import dalvik.system.DexClassLoader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Set;

/**
 * Loads the bytecode of a mod whose signatures were checked at this start. The file is written anew
 * each time from the checked bytes and is read-only before the first byte, as Android 14 requires.
 */
final class DownloadedCode {
    private final File directory;
    private boolean cleared;

    DownloadedCode(File codeCache) { directory = new File(codeCache, "mods"); }

    synchronized ClassLoader load(String sha256, byte[] code, Set<String> packages) throws IOException {
        if (!cleared) {
            // Left by an earlier start, perhaps for mods which are gone.
            File[] old = directory.listFiles();
            if (old != null) for (File file : old) file.delete();
            cleared = true;
        }
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("No folder for downloaded code");
        File file = new File(directory, sha256 + ".dex");
        // A reload within one run may find its own copy. Replace it, never open it for writing.
        if (file.exists() && !file.delete()) throw new IOException("Cannot replace " + file.getName());
        try (var out = new FileOutputStream(file)) {
            if (!file.setReadOnly()) throw new IOException("Cannot protect " + file.getName());
            out.write(code);
        }
        return new ModLoader(file.getPath(), Set.copyOf(packages));
    }

    /** The app may contain an older copy of the same mod. The download's own packages must not come from it. */
    private static final class ModLoader extends DexClassLoader {
        private final Set<String> packages;

        ModLoader(String path, Set<String> packages) {
            super(path, null, null, DownloadedCode.class.getClassLoader());
            this.packages = packages;
        }

        @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (packages.contains(name.substring(0, Math.max(0, name.lastIndexOf('.'))))) {
                synchronized (getClassLoadingLock(name)) {
                    Class<?> known = findLoadedClass(name);
                    return known != null ? known : findClass(name);
                }
            }
            return super.loadClass(name, resolve);
        }
    }
}
