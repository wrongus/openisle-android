package oiandroid.app;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Copies the player's own Black &amp; White files into the app. Where they come from, nothing is changed. */
final class GameFiles {

    interface Progress {
        /** percent: -1 if nobody knows */
        void update(String message, int percent);
    }

    /** Programs for Windows, which are no use here. */
    private static final String[] SKIP = {".exe", ".dll", ".sys", ".ico", ".lnk", ".msi", ".cab", ".pdf", ".vxd", ".256", ".016"};
    /** Old saved games, which OpenIsle can't read, and what belongs to the installer. */
    private static final String[] SKIP_FOLDERS = {"profiles", "ereg", "support", "ddraw", "plug ins", "online maps", "bwaudiodll"};
    /** Folders the engine asks for by exactly these names. Windows didn't care, Android does. */
    private static final String[] EXACT = {"Data", "Data/Landscape", "Scripts", "Scripts/Playgrounds", "Scripts/CreatureIsles", "Scripts/Landscape"};
    private static final String[] EDITIONS = {"Ultimate", "CreatureIsle"};
    private static final int MOST_FILES = 60000;

    private GameFiles() { }

    static boolean isGame(File f) { return new File(f, "Data/Landscape").isDirectory(); }

    /** path: with / between its parts */
    static boolean wanted(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        for (String end : SKIP) if (p.endsWith(end)) return false;
        String[] parts = p.split("/");
        for (int i = 0; i < parts.length - 1; i++) for (String f : SKIP_FOLDERS) if (parts[i].equals(f)) return false;
        return true;
    }

    private static final class Source {
        final Uri uri;
        final String path;
        final long size;
        Source(Uri uri, String path, long size) { this.uri = uri; this.path = path; this.size = size; }
    }

    static void importFolder(ContentResolver resolver, Uri tree, File to, Progress progress) throws IOException {
        progress.update("Looking through the folder", -1);
        List<Source> files = new ArrayList<>();
        long total = 0;
        ArrayDeque<String[]> folders = new ArrayDeque<>();
        folders.add(new String[] {DocumentsContract.getTreeDocumentId(tree), ""});
        String[] columns = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE};
        boolean land = false;
        while (!folders.isEmpty()) {
            String[] folder = folders.poll();
            try (Cursor c = resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder[0]), columns, null, null, null)) {
                while (c != null && c.moveToNext()) {
                    String path = folder[1] + c.getString(1);
                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))) {
                        if (wanted(path + "/x")) folders.add(new String[] {c.getString(0), path + "/"});
                    } else if (wanted(path)) {
                        files.add(new Source(DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)), path, c.getLong(3)));
                        total += c.getLong(3);
                        land |= isLand(path);
                    }
                }
            }
            if (files.size() > MOST_FILES) throw new IOException("That folder has too many files. Pick the Black & White folder itself.");
        }
        if (!land) throw new IOException("Black & White isn't in that folder. Pick the folder that has \"Data\" in it.");
        File staging = start(to, total);
        long copied = 0;
        for (Source f : files) {
            try (InputStream in = resolver.openInputStream(f.uri)) {
                if (in == null) throw new IOException("Could not read " + f.path);
                save(staging, f.path, in);
            }
            copied += f.size;
            progress.update("Copying the game", total == 0 ? -1 : (int) (copied * 100 / total));
        }
        finish(staging, to);
    }

    private static boolean isLand(String path) {
        String p = "/" + path.toLowerCase(Locale.ROOT);
        return p.contains("/data/landscape/") && p.endsWith(".lnd");
    }

    static void importZip(ContentResolver resolver, Uri zip, File to, Progress progress) throws IOException {
        long size = 0;
        try (Cursor c = resolver.query(zip, new String[] {android.provider.OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToNext()) size = c.getLong(0);
        }
        try (InputStream raw = resolver.openInputStream(zip)) {
            if (raw == null) throw new IOException("Could not read that file");
            unpack(raw, size, to, progress);
        }
    }

    static void unpack(InputStream raw, long size, File to, Progress progress) throws IOException {
        File staging = start(to, size);
        Counting counted = new Counting(raw);
        int files = 0;
        // Windows writes names in its own letters unless it says otherwise
        try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(counted, 1 << 16), StandardCharsets.ISO_8859_1)) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                String path = e.getName().replace('\\', '/');
                if (e.isDirectory() || path.endsWith("/") || !wanted(path)) continue;
                if (++files > MOST_FILES) throw new IOException("That zip has too many files");
                save(staging, path, in);
                progress.update("Unpacking the game", size > 0 ? (int) Math.min(99, counted.read * 100 / size) : -1);
            }
        } catch (IOException | RuntimeException e) {
            delete(staging);
            throw e;
        }
        finish(staging, to);
    }

    private static final class Counting extends java.io.FilterInputStream {
        long read;
        Counting(InputStream in) { super(in); }
        @Override public int read() throws IOException { int b = super.read(); if (b >= 0) read++; return b; }
        @Override public int read(byte[] b, int o, int n) throws IOException { int k = super.read(b, o, n); if (k > 0) read += k; return k; }
    }

    private static File start(File to, long needed) throws IOException {
        File staging = new File(to.getParentFile(), to.getName() + "-new");
        delete(staging);
        long room = needed + 100_000_000L;
        if (to.getParentFile().getUsableSpace() < room) throw new IOException("Not enough free space. About " + room / 1_000_000 + " MB is needed.");
        if (!staging.mkdirs()) throw new IOException("Could not make a folder for the game");
        return staging;
    }

    private static void save(File root, String path, InputStream in) throws IOException {
        File target = new File(root, path);
        if (!target.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator)) throw new IOException("Unsafe file name " + path);
        File folder = target.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not make a folder for " + path);
        try (OutputStream out = new FileOutputStream(target)) {
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
    }

    /** Only once all of it is there does it take the place of what was there before. */
    private static void finish(File staging, File to) throws IOException {
        File found = find(staging);
        if (found == null) {
            delete(staging);
            throw new IOException("Black & White isn't in there. It needs the \"Data\" folder with everything in it.");
        }
        tidy(found);
        delete(to);
        if (!found.renameTo(to)) throw new IOException("Could not store the game's files");
        delete(staging);
    }

    /** The folder that holds Data, whatever the letters of its name look like. */
    static File find(File root) {
        ArrayDeque<File> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            File f = queue.poll();
            // Ultimate and Creature Isle have a Data of their own inside the game's, but that is further down
            File data = child(f, "Data");
            if (data != null && child(data, "Landscape") != null) return f;
            File[] all = f.listFiles(File::isDirectory);
            if (all != null) for (File c : all) queue.add(c);
        }
        return null;
    }

    private static File child(File folder, String name) {
        File[] all = folder.listFiles(f -> f.isDirectory() && f.getName().equalsIgnoreCase(name));
        return all == null || all.length == 0 ? null : all[0];
    }

    static void tidy(File game) throws IOException {
        for (String e : EDITIONS) name(game, e);
        for (String root : new String[] {"", EDITIONS[0] + "/", EDITIONS[1] + "/"}) for (String p : EXACT) name(game, root + p);
    }

    private static void name(File game, String path) throws IOException {
        File exact = new File(game, path), folder = exact.getParentFile();
        File[] all = folder.listFiles(f -> f.isDirectory() && f.getName().equalsIgnoreCase(exact.getName()) && !f.getName().equals(exact.getName()));
        if (all != null) for (File f : all) merge(f, exact);
    }

    private static void merge(File from, File to) throws IOException {
        if (!to.exists()) {
            if (!from.renameTo(to)) throw new IOException("Could not rename " + from.getName());
            return;
        }
        File[] all = from.listFiles();
        if (all != null) for (File f : all) {
            File there = new File(to, f.getName());
            if (f.isDirectory() && there.isDirectory()) merge(f, there);
            else if (!f.renameTo(there)) throw new IOException("Could not move " + f.getName());
        }
        delete(from);
    }

    static void delete(File f) {
        File[] all = f.listFiles();
        if (all != null) for (File c : all) delete(c);
        f.delete();
    }
}
