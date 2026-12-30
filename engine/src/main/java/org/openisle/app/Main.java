package org.openisle.app;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.ImageIO;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import org.openisle.format.MapScript;
import org.openisle.render.Camera;
import org.openisle.render.Renderer;
import org.openisle.render.SoftwareRenderer;
import org.openisle.world.Scene;
import org.openisle.world.Terrain;

/**
 * openisle [game folder]                      open the viewer
 * openisle --check [game folder]              load every map and report
 * openisle --shot game-folder map out.png [x y z yaw pitch]   draw one picture without a window
 */
public final class Main {
    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--check")) {
            check(args.length > 1 ? Paths.get(args[1]) : GameFolder.find());
        } else if (args.length > 3 && args[0].equals("--shot")) {
            shot(args);
        } else {
            Path given = args.length > 0 ? Paths.get(args[0]) : null;
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> note(e)); // there is no console to show it in
            start(given);
        }
    }

    private static int noted;

    /** Writes down what went wrong, for whoever is asked to mend it. */
    static synchronized void note(Throwable e) {
        e.printStackTrace();
        if (noted++ > 20) return;
        try {
            java.nio.file.Files.createDirectories(Library.root());
            java.io.StringWriter w = new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(w));
            java.nio.file.Files.write(Library.root().resolve("errors.txt"), (new java.util.Date() + "  " + Viewer.VERSION + "\n" + w + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (java.io.IOException x) { /* then it can't be helped */ }
    }

    private static void start(Path given) {
        Path game = GameFolder.valid(given) ? given : GameFolder.find();
        while (game == null) {
            JFileChooser c = new JFileChooser();
            c.setDialogTitle("Choose your Black & White folder (the one that contains Data)");
            c.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (c.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return;
            Path p = c.getSelectedFile().toPath();
            if (GameFolder.valid(p)) game = p;
            else JOptionPane.showMessageDialog(null, "That folder has no Data\\Landscape inside it. Please pick another.");
        }
        GameFolder.remember(game);
        try {
            List<GameFolder.GameMap> maps = GameFolder.maps(game);
            if (maps.isEmpty()) throw new java.io.IOException("No maps in " + game);
            Library library = new Library(game);
            String why;
            if (System.getProperty("openisle.software") != null) why = "as asked";
            else try {
                Viewer.note("Drawing with " + Window.open(library, maps).card() + ", through jMonkeyEngine, in its own window.");
                return;
            } catch (java.io.IOException | LinkageError e) { why = "because the graphics card could not be used: " + e; }
            Viewer.note("Drawing with the processor, " + why);
            SwingUtilities.invokeLater(() -> new Viewer(library, maps).open());
        } catch (Exception e) {
            JOptionPane.showMessageDialog(null, "Could not start: " + e.getMessage());
        }
    }

    private static void check(Path game) throws Exception {
        if (!GameFolder.valid(game)) { System.err.println("Game folder not found"); System.exit(2); }
        int bad = 0;
        Library lib = new Library(game);
        for (GameFolder.GameMap m : GameFolder.maps(game)) {
            try {
                Scene s = lib.load(m);
                Map<String, Integer> n = new TreeMap<>();
                for (MapScript.Placement p : s.unknown) n.merge(p.label(), 1, Integer::sum);
                System.out.printf("OK    %-28s %-22s %3d blocks %5d models %4d moving %d creatures, simple shapes: %s%s%n", m.edition, m.name,
                        s.terrain.land.blocks.length, s.instances.size(), s.life == null ? 0 : s.life.size(), s.creatures.size(), n,
                        s.life == null || s.life.unmatched.isEmpty() ? "" : ", not moving: " + new java.util.TreeSet<>(s.life.unmatched));
            } catch (Exception e) {
                bad++;
                System.out.println("FAIL  " + m.edition + "  " + m.name + "  " + e.getMessage());
            }
        }
        for (String r : org.openisle.temple.Temple.rooms()) {
            try {
                org.openisle.format.TempleFiles.Room t = lib.room(r);
                System.out.printf("OK    Temple                       %-22s %3d pieces %3d lights%n", r, t.solid.parts.size() + t.glass.parts.size(), t.lights.size());
            } catch (Exception e) {
                bad++;
                System.out.println("FAIL  Temple  " + r + "  " + e.getMessage());
            }
        }
        for (org.openisle.creature.Species k : org.openisle.creature.Species.values()) {
            try {
                org.openisle.format.CreatureFiles f = org.openisle.format.CreatureFiles.read(k.file, n -> GameFolder.asset(game, n));
                System.out.printf("OK    Creature                     %-22s %3d movements%n", k.title, f.clipCount());
            } catch (Exception e) {
                bad++;
                System.out.println("FAIL  Creature  " + k.title + "  " + e.getMessage());
            }
        }
        if (lib.creatureProblem != null) System.out.println("Problem: " + lib.creatureProblem);
        if (lib.problem != null) System.out.println("Problem: " + lib.problem);
        System.exit(bad == 0 ? 0 : 1);
    }

    private static void shot(String[] a) throws Exception {
        Path game = Paths.get(a[1]);
        GameFolder.GameMap map = GameFolder.maps(game).stream().filter(m -> m.name.equalsIgnoreCase(a[2])).findFirst()
                .orElseThrow(() -> new java.io.IOException("No map called " + a[2]));
        Scene scene = new Library(game).load(map);
        Terrain t = scene.terrain;
        Camera c = new Camera();
        home(t, c);
        if (a.length >= 9) {
            c.x = Float.parseFloat(a[4]); c.y = Float.parseFloat(a[5]); c.z = Float.parseFloat(a[6]);
            c.yaw = Float.parseFloat(a[7]); c.pitch = Float.parseFloat(a[8]);
        }
        c.y = Math.max(c.y, t.heightAt(c.x, c.z) + 1.5f);
        c.update();
        BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB);
        int[] px = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
        Renderer r = new SoftwareRenderer();
        for (int i = 0; i < Integer.getInteger("seconds", 0) * 30; i++) scene.step(1 / 30f);
        long t0 = 0;
        for (int i = 0; i < 60; i++) {
            if (i == 30) t0 = System.nanoTime();
            r.draw(scene, true, c, px, 1280, 720, Renderer.View.GROUND, true, null, 0);
        }
        System.out.printf("%.1f ms per frame%n", (System.nanoTime() - t0) / 30e6);
        ImageIO.write(img, "png", new File(a[3]));
    }

    /** Starting view: south of the island, looking north over it. */
    static void home(Terrain t, Camera c) {
        // Ignore the outermost few blocks so a small far-off isle doesn't push the camera away.
        int n = t.land.blocks.length, cut = n / 25;
        int[] xs = java.util.Arrays.stream(t.land.blocks).mapToInt(b -> b.gridX).sorted().toArray();
        int[] zs = java.util.Arrays.stream(t.land.blocks).mapToInt(b -> b.gridZ).sorted().toArray();
        float x0 = xs[cut] * Terrain.BLOCK, x1 = (xs[n - 1 - cut] + 1) * Terrain.BLOCK;
        float z0 = zs[cut] * Terrain.BLOCK, z1 = (zs[n - 1 - cut] + 1) * Terrain.BLOCK;
        float size = Math.max(x1 - x0, z1 - z0) + 2 * Terrain.BLOCK;
        c.x = (x0 + x1) / 2;
        c.z = z0 - size * 0.25f;
        c.y = size * 0.42f;
        c.yaw = 0;
        c.pitch = -0.52f;
        c.update();
    }
}
