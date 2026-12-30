package org.openisle.render;

import com.jme3.material.RenderState;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Renderer.*;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.shader.Shader;
import com.jme3.shader.VarType;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.system.JmeSystem;
import com.jme3.system.SystemListener;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.TimeUnit;
import org.openisle.format.LndFile;
import org.openisle.format.LndFile.Block;
import org.openisle.format.MapScript.Placement;
import org.openisle.format.ModelArchive.Model;
import org.openisle.format.ModelArchive.Part;
import org.openisle.format.ModelArchive.Texture;
import org.openisle.world.Scene;
import org.openisle.world.Scene.Instance;
import org.openisle.world.Terrain;

/**
 * Draws on the graphics card, through jMonkeyEngine. Its pictures are meant to match SoftwareRenderer's, which still
 * draws the views for looking at the land's data, and everything on computers where this can't start.
 */
public final class JmeRenderer implements Renderer, SystemListener {
    private static final float NEAR = 0.25f;
    private static final int ROW = 1024;           // of the table of who stands where

    private final SoftwareRenderer plain = new SoftwareRenderer();
    private final SparkPass sparks = new SparkPass();
    private JmeContext context;
    private com.jme3.renderer.Renderer gl;
    private final SynchronousQueue<Runnable> work = new SynchronousQueue<>();
    private final CountDownLatch ready = new CountDownLatch(1);
    private volatile Throwable trouble;
    private Throwable wrong;
    /** Which graphics card it is. */
    public String card = "";

    /** Starts it, or says why it can't. */
    public static JmeRenderer start() throws IOException {
        java.util.logging.Logger.getLogger("com.jme3").setLevel(java.util.logging.Level.SEVERE);
        JmeRenderer r = new JmeRenderer();
        try {
            org.lwjgl.system.Configuration.MEMORY_ALLOCATOR.set("system"); // one library fewer to carry
            AppSettings s = new AppSettings(true);
            s.setRenderer(AppSettings.LWJGL_OPENGL32);
            s.setWidth(16);
            s.setHeight(16);
            s.setVSync(false);
            s.setFrameRate(-1);
            s.setGammaCorrection(false);
            s.setAudioRenderer(null);
            r.context = JmeSystem.newContext(s, JmeContext.Type.OffscreenSurface);
            r.context.setSystemListener(r);
            r.context.create(false);
            if (!r.ready.await(20, TimeUnit.SECONDS)) throw new IOException("the graphics card did not answer");
        } catch (InterruptedException | RuntimeException | LinkageError e) {
            throw new IOException(e.toString(), e);
        }
        if (r.trouble != null) throw new IOException(r.trouble.toString(), r.trouble);
        return r;
    }

    /** The same, but on a jMonkeyEngine window's own thread, for the window itself: nothing is fetched back unless it is asked for. */
    public static JmeRenderer on(com.jme3.renderer.Renderer gl) throws IOException {
        JmeRenderer r = new JmeRenderer();
        r.gl = gl;
        r.direct = true;
        try { r.setUp(); r.brush.build(); } catch (RuntimeException | LinkageError e) { throw new IOException(e.toString(), e); }
        return r;
    }

    private boolean direct;
    private final Pass brush = new Pass("brush.vert", "brush.frag");
    public JmeBrush brush() { return new JmeBrush(this); }

    /** Corners that are different every time. The same buffers are filled again, as making and dropping them confuses jMonkeyEngine. */
    private static final class Heap {
        final Mesh mesh = new Mesh();
        final VertexBuffer.Type[] kinds;
        final int[] wide;
        final FloatBuffer[] data;
        Heap(VertexBuffer.Type[] kinds, int... wide) { this.kinds = kinds; this.wide = wide; data = new FloatBuffer[kinds.length]; }

        Mesh fill(float[]... v) {
            for (int k = 0; k < kinds.length; k++) {
                boolean more = data[k] == null || data[k].capacity() < v[k].length;
                if (more) data[k] = BufferUtils.createFloatBuffer(Math.max(1536, v[k].length * 3 / 2) / 12 * 12);
                data[k].clear();
                data[k].put(v[k]).flip();
                VertexBuffer b = mesh.getBuffer(kinds[k]);
                if (b == null) mesh.setBuffer(kinds[k], wide[k], data[k]); else b.updateData(data[k]);
            }
            mesh.updateCounts();
            return mesh;
        }
    }
    private final List<Heap> heaps = new ArrayList<>();
    private int turn;                              // how many have been used for this picture

    /**
     * Before each picture: jMonkeyEngine is told to forget how the card is set, and the card is set as it then supposes.
     * It throws things away between pictures, and may otherwise take a new buffer for an old one with the same number.
     */
    public void fresh() {
        gl.invalidateState();
        org.lwjgl.opengl.GL20.glUseProgram(0);
        org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_FRAMEBUFFER, 0);
        org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL15.GL_ARRAY_BUFFER, 0);
        org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
        for (int i = 0; i < 16; i++) org.lwjgl.opengl.GL20.glDisableVertexAttribArray(i);
        org.lwjgl.opengl.GL13.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
        org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
        org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_BLEND);
        org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_CULL_FACE);
        org.lwjgl.opengl.GL11.glDepthMask(true);
        org.lwjgl.opengl.GL11.glDepthFunc(org.lwjgl.opengl.GL11.GL_LESS);
        org.lwjgl.opengl.GL11.glColorMask(true, true, true, true);
        org.lwjgl.opengl.GL11.glBlendFunc(org.lwjgl.opengl.GL11.GL_ONE, org.lwjgl.opengl.GL11.GL_ONE);
        org.lwjgl.opengl.GL14.glBlendEquation(org.lwjgl.opengl.GL14.GL_FUNC_ADD);
    }

    /** Turns to the window itself. */
    void window(int w, int h) {
        turn = 0;
        gl.setFrameBuffer(null);
        gl.setViewPort(0, 0, w, h);
    }

    /** What was drawn last, its rows from the top. */
    Texture2D view() { return last; }

    void patch(Texture2D sheet, Image im, int x, int y) { gl.modifyTexture(sheet, im, x, y); }

    void quads(Texture2D t, float[] pos, float[] uv, float[] col, float w, float h) {
        try {
            brush.use("u_Picture", 0, t);
            brush.set("u_Size", w, h, t == last ? 1 : 0, 0); // the world itself is solid, whatever smoke did to it
            rules(false, false, RenderState.BlendMode.Alpha);
            if (turn == heaps.size()) heaps.add(new Heap(new VertexBuffer.Type[] {VertexBuffer.Type.Position, VertexBuffer.Type.TexCoord, VertexBuffer.Type.Color}, 3, 2, 4));
            Mesh m = heaps.get(turn++).fill(pos, uv, col);
            gl.setShader(brush.shader);
            gl.renderMesh(m, 0, 1, null);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    public void close() { context.destroy(false); }

    // ---- jMonkeyEngine's side: its thread waits for something to draw

    @Override public void initialize() {
        try {
            gl = context.getRenderer();
            Thread.currentThread().setName("graphics");
            Thread.currentThread().setPriority(Thread.MAX_PRIORITY);
            setUp();
        } catch (Throwable t) { trouble = t; }
        ready.countDown();
    }

    private void setUp() throws IOException {
        card = org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER);
        gl.setDefaultAnisotropicFilter(8);
        for (Pass p : new Pass[] {model, land, blank, air, spark, puff}) p.build();
        float[] all = {-1, -1, 0, 3, -1, 0, -1, 3, 0};
        whole.setBuffer(VertexBuffer.Type.Position, 3, all);
        whole.updateCounts();
        white = picture(1, 1, new int[] {-1}, false);
    }

    @Override public void update() {
        try {
            Runnable r = work.poll(100, TimeUnit.MILLISECONDS);
            if (r != null) r.run();
        } catch (InterruptedException e) { /* nothing to draw, then */ }
    }

    @Override public void reshape(int w, int h) { }
    @Override public void requestClose(boolean esc) { context.destroy(false); }
    @Override public void gainFocus() { }
    @Override public void loseFocus() { }
    @Override public void destroy() { }
    @Override public void handleError(String what, Throwable t) { trouble = t == null ? new IOException(what) : t; ready.countDown(); }

    /** Has it done on the graphics thread, and waits. */
    private void does(Runnable r) {
        if (direct) { r.run(); return; }
        CountDownLatch over = new CountDownLatch(1);
        wrong = null;
        try {
            if (!work.offer(() -> { try { r.run(); } catch (Throwable t) { wrong = t; } finally { over.countDown(); } }, 5, TimeUnit.SECONDS)) throw new IllegalStateException("the graphics card has stopped");
            over.await();
        } catch (InterruptedException e) { throw new IllegalStateException(e); }
        if (wrong != null) throw new IllegalStateException(wrong);
    }

    // ---- programs

    /** One program for the graphics card. */
    private final class Pass {
        final String vert, frag;
        final Shader shader = new Shader();
        Pass(String vert, String frag) { this.vert = vert; this.frag = frag; }

        void build() throws IOException {
            shader.addSource(Shader.ShaderType.Vertex, vert, text(vert), "", "GLSL150");
            shader.addSource(Shader.ShaderType.Fragment, frag, text(frag), "", "GLSL150");
        }
        void set(String name, float a, float b, float c, float d) { shader.getUniform(name).setValue(VarType.Vector4, new Vector4f(a, b, c, d)); }
        void colour(String name, int c, float d) { set(name, (c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, d); }
        void set(String name, int v) { shader.getUniform(name).setValue(VarType.Int, v); }
        void use(String name, int unit, com.jme3.texture.Texture t) throws Exception { gl.setTexture(unit, t); set(name, unit); }
        void lens(Camera c, int w, int h, float near, boolean lighting) {
            float tan = (float) Math.tan(c.fov / 2);
            set("u_Lens", (float) h / w / tan, 1 / tan, near, lighting ? 1 : 0);
            axes(c);
        }
        void axes(Camera c) {
            set("u_Right", c.rx, 0, c.rz, 0);
            set("u_Up", c.ux, c.uy, c.uz, 0);
            set("u_Ahead", c.fx, c.fy, c.fz, 0);
        }
    }

    private static String text(String name) throws IOException {
        try (InputStream in = JmeRenderer.class.getResourceAsStream(name)) {
            if (in == null) throw new IOException(name + " is missing");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private final Pass model = new Pass("model.vert", "model.frag"), land = new Pass("land.vert", "land.frag"), blank = new Pass("whole.vert", "blank.frag"),
            air = new Pass("whole.vert", "air.frag"), spark = new Pass("spark.vert", "spark.frag"), puff = new Pass("puff.vert", "puff.frag");
    private final Mesh whole = new Mesh();

    private final RenderState state = new RenderState();
    private void rules(boolean test, boolean write, RenderState.BlendMode blend) {
        state.setDepthTest(test);
        state.setDepthWrite(write);
        state.setDepthFunc(test && blend == null ? RenderState.TestFunction.Always : RenderState.TestFunction.Greater);
        state.setBlendMode(blend == null ? RenderState.BlendMode.Off : blend);
        state.setFaceCullMode(RenderState.FaceCullMode.Off);
        gl.applyRenderState(state);
    }

    // ---- pictures

    private Texture2D white, glow;
    private final Map<Texture, Texture2D> skins = new WeakHashMap<>();

    static Texture2D picture(int w, int h, int[] px, boolean soft) {
        ByteBuffer b = BufferUtils.createByteBuffer(px.length * 4);
        b.asIntBuffer().put(px);
        Texture2D t = new Texture2D(new Image(Image.Format.BGRA8, w, h, b, ColorSpace.Linear));
        dress(t, soft, false);
        return t;
    }

    static void dress(Texture2D t, boolean soft, boolean repeat) {
        boolean small = t.getImage().hasMipmaps();
        t.setMagFilter(soft ? com.jme3.texture.Texture.MagFilter.Bilinear : com.jme3.texture.Texture.MagFilter.Nearest);
        t.setMinFilter(!soft ? com.jme3.texture.Texture.MinFilter.NearestNoMipMaps : small ? com.jme3.texture.Texture.MinFilter.Trilinear : com.jme3.texture.Texture.MinFilter.BilinearNoMipMaps);
        t.setWrap(repeat ? com.jme3.texture.Texture.WrapMode.Repeat : com.jme3.texture.Texture.WrapMode.EdgeClamp);
    }

    private static Texture2D mips(int size, int[][] mips, boolean repeat) {
        int all = 0;
        int[] sizes = new int[mips.length];
        for (int i = 0; i < mips.length; i++) all += sizes[i] = mips[i].length * 4;
        ByteBuffer b = BufferUtils.createByteBuffer(all);
        IntBuffer q = b.asIntBuffer();
        for (int[] m : mips) q.put(m);
        Image im = new Image(Image.Format.BGRA8, size, size, b, ColorSpace.Linear);
        im.setMipMapSizes(sizes);
        Texture2D t = new Texture2D(im);
        dress(t, true, repeat);
        return t;
    }

    private Texture2D skin(Texture t) { return skins.computeIfAbsent(t, k -> mips(k.size, k.mips, true)); }

    // ---- the land

    private static final class Land { int[] version; Mesh[] mesh; Texture2D[] ground; Texture2D relief; }
    private final Map<Terrain, Land> lands = new WeakHashMap<>();

    private static Land land(Terrain t) {
        Land l = new Land();
        int n = t.land.blocks.length;
        l.mesh = new Mesh[n];
        l.version = t.changed.clone();
        l.ground = new Texture2D[n];
        for (int k = 0; k < n; k++) {
            Block b = t.land.blocks[k];
            l.mesh[k] = mesh(b);
            l.ground[k] = mips(Terrain.TEX, t.textures[k], false);
        }
        int levels = 0;
        while (levels < t.relief.length && t.relief[levels] != null) levels++;
        int[][] r = new int[levels][];
        for (int i = 0; i < levels; i++) {
            r[i] = new int[t.relief[i].length];
            for (int k = 0; k < r[i].length; k++) r[i][k] = Math.min(255, t.relief[i][k] * 127 / 256) * 0x010101;
        }
        l.relief = mips(Terrain.TEX, r, true);
        return l;
    }

    private static Mesh mesh(Block b) {
        int v = LndFile.VERTS;
        float[] pos = new float[v * v * 3], uv = new float[v * v * 2], lit = new float[v * v * 2];
        for (int x = 0, i = 0; x < v; x++) for (int z = 0; z < v; z++, i++) {
            pos[i * 3] = b.gridX * Terrain.BLOCK + x * Terrain.CELL;
            pos[i * 3 + 1] = b.altitude[i] * Terrain.HEIGHT;
            pos[i * 3 + 2] = b.gridZ * Terrain.BLOCK + z * Terrain.CELL;
            uv[i * 2] = x / 16f;
            uv[i * 2 + 1] = z / 16f;
            lit[i * 2] = b.light[i] / 255f;
        }
        int[] ix = new int[16 * 16 * 6];
        int m = 0;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int i = x * v + z, i10 = i + v, i01 = i + 1, i11 = i + v + 1;
            if (b.altitude[i] + b.altitude[i10] + b.altitude[i01] + b.altitude[i11] == 0) continue; // sea bed
            for (int q : b.split(i) ? new int[] {i, i01, i10, i10, i01, i11} : new int[] {i, i01, i11, i, i11, i10}) ix[m++] = q;
        }
        return m == 0 ? null : mesh(pos, null, uv, null, lit, java.util.Arrays.copyOf(ix, m));
    }

    private static Mesh mesh(float[] pos, float[] normal, float[] uv, float[] uv2, float[] more, int[] index) {
        Mesh m = new Mesh();
        m.setBuffer(VertexBuffer.Type.Position, 3, pos);
        if (normal != null) m.setBuffer(VertexBuffer.Type.Normal, 3, normal);
        if (uv != null) m.setBuffer(VertexBuffer.Type.TexCoord, 2, uv);
        if (uv2 != null) m.setBuffer(VertexBuffer.Type.TexCoord2, 2, uv2);
        if (more != null) m.setBuffer(VertexBuffer.Type.Color, 2, more);
        if (pos.length / 3 < 65536) {
            short[] s = new short[index.length];
            for (int i = 0; i < s.length; i++) s[i] = (short) index[i];
            m.setBuffer(VertexBuffer.Type.Index, 3, s);
        } else m.setBuffer(VertexBuffer.Type.Index, 3, index);
        m.updateCounts();
        return m;
    }

    // ---- bodies

    /** A part of a model as the graphics card has it. */
    private static final class Shape { Mesh mesh; float[] pos; float[] uv; int[] index; }
    private final Map<Part, Shape> shapes = new WeakHashMap<>();

    private static void renew(VertexBuffer b, float[] to) {
        FloatBuffer f = (FloatBuffer) b.getData();
        f.clear();
        f.put(to).flip();
        b.updateData(f);
    }

    private Mesh mesh(Part p) {
        Shape s = shapes.get(p);
        if (s != null && p.live && s.index == p.index) {
            if (s.pos != p.pos) { renew(s.mesh.getBuffer(VertexBuffer.Type.Position), p.pos); s.pos = p.pos; }
            if (s.uv != p.uv) { renew(s.mesh.getBuffer(VertexBuffer.Type.TexCoord), p.uv); s.uv = p.uv; }
            return s.mesh;
        }
        if (s != null && s.pos == p.pos && s.uv == p.uv && s.index == p.index) return s.mesh;
        s = new Shape();
        s.pos = p.pos; s.uv = p.uv; s.index = p.index;
        int n = p.pos.length / 3;
        boolean posed = p.parents != null && p.bone != null;
        float[] more = new float[n * 2];
        for (int i = 0; i < n; i++) { more[i * 2] = p.shade == null ? 1 : p.shade[i]; more[i * 2 + 1] = posed ? p.bone[i] : 0; }
        s.mesh = mesh(posed ? p.bonePos : p.pos, posed ? p.boneNormal : p.normal, p.uv, p.uv2 == null ? new float[n * 2] : p.uv2, more, p.index);
        shapes.put(p, s);
        return s.mesh;
    }

    /** All that is to be drawn of one part in one go. */
    private static final class Batch {
        Part part;
        boolean leaves, thin;                      // foliage of a tree; at all see-through
        float far;
        float[] at = new float[16 * 4];
        int n, base;
    }
    private final Map<Part, Batch> solid = new IdentityHashMap<>();
    private final List<Batch> used = new ArrayList<>(), spare = new ArrayList<>(), thin = new ArrayList<>();
    private float[] bones = new float[4096];
    private int boned;                             // numbers of bones so far

    private Batch batch(Part p, boolean leaves) {
        Batch b = spare.isEmpty() ? new Batch() : spare.remove(spare.size() - 1);
        b.part = p; b.leaves = leaves; b.n = 0; b.thin = false;
        return b;
    }

    /** Sorts out what can be seen, and how it stands. The same rules as ModelPass. */
    private void gather(List<Instance> list, Camera c, int w, int h, boolean lighting) {
        spare.addAll(used); spare.addAll(thin);
        used.clear(); thin.clear(); solid.clear();
        boned = 0;
        float tan = (float) Math.tan(c.fov / 2), focal = h / 2f / tan, kx = w / 2f / focal, ky = tan;
        Map<float[], Integer> still = new IdentityHashMap<>();
        for (Instance in : org.openisle.world.Scene.dressed(list, c.x, c.y, c.z)) {
            if (in.hidden) continue;
            float ox = in.x - c.x, oy = in.y - c.y, oz = in.z - c.z, rad = in.model.radius * in.scale;
            float vx = ox * c.rx + oz * c.rz, vy = ox * c.ux + oy * c.uy + oz * c.uz, vz = ox * c.fx + oy * c.fy + oz * c.fz;
            if (vz + rad < NEAR) continue;
            float d = Math.max(0, vz);
            if (Math.abs(vx) - rad * (1 + kx) > d * kx || Math.abs(vy) - rad * (1 + ky) > d * ky) continue;
            float px = rad * focal / Math.max(0.4f, vz);
            if (px < 0.8f) continue;
            int detail = px > 45 ? Part.NEAR : px > 14 ? Part.MIDDLE : Part.FAR;
            int[] skeleton = null;
            int bone = -1;
            for (Part p : in.model.parts) {
                if ((p.detail & detail) == 0 || p.index.length == 0) continue;
                if (p.parents == null || p.bone == null) bone = -1;
                else if (p.parents != skeleton || bone < 0) {
                    skeleton = p.parents;
                    float[] b = px > 2 ? in.pose.bones(skeleton) : null;
                    if (b != null) bone = bend(b);
                    else if (p.rest != null) bone = still.computeIfAbsent(p.rest, this::bend);
                    else { bone = -1; continue; }
                }
                boolean see = p.blend && p.texture != null || p.light || in.fade < 1;
                Batch b = see ? null : solid.get(p);
                if (b == null) {
                    if (see && !thin.isEmpty() && thin.get(thin.size() - 1).part == p && thin.get(thin.size() - 1).far == vz) b = thin.get(thin.size() - 1);
                    else {
                        b = batch(p, p.alphaCut > 0 && in.model.radius > 4);
                        b.thin = see;
                        b.far = vz;
                        if (see) thin.add(b); else { used.add(b); solid.put(p, b); }
                    }
                }
                if (b.at.length < (b.n + 1) * 16) b.at = java.util.Arrays.copyOf(b.at, b.at.length * 2);
                float[] m = in.m, t = b.at;
                int o = b.n++ * 16;
                t[o] = m[0]; t[o + 1] = m[1]; t[o + 2] = m[2]; t[o + 3] = ox;
                t[o + 4] = m[3]; t[o + 5] = m[4]; t[o + 6] = m[5]; t[o + 7] = oy;
                t[o + 8] = m[6]; t[o + 9] = m[7]; t[o + 10] = m[8]; t[o + 11] = oz;
                t[o + 12] = lighting ? 0.35f + 0.65f * in.light : 1;
                t[o + 13] = bone;
                t[o + 14] = Math.max(0.001f, in.fade) * (in.planned() ? -1 : 1);
                t[o + 15] = in.scale;
            }
        }
    }

    /** Puts a pose in the table, turned so that each three cells give one place. Returns its number. */
    private int bend(float[] b) {
        int n = b.length / 12, at = boned / 4;
        if (bones.length < boned + n * 12) bones = java.util.Arrays.copyOf(bones, Math.max(bones.length * 2, boned + n * 12));
        for (int i = 0; i < n; i++) for (int k = 0; k < 3; k++) {
            int o = i * 12 + k;
            bones[boned++] = b[o]; bones[boned++] = b[o + 3]; bones[boned++] = b[o + 6]; bones[boned++] = b[o + 9];
        }
        return at;
    }

    private Texture2D table;
    private ByteBuffer rows;

    private void upload() {
        int cells = boned / 4;
        for (List<Batch> l : java.util.Arrays.asList(used, thin)) for (Batch b : l) { b.base = cells; cells += b.n * 4; }
        int high = Math.max(1, (cells + ROW - 1) / ROW);
        if (table == null || table.getImage().getHeight() < high) {
            high = Math.max(64, high * 3 / 2);
            if (table != null) { table.getImage().dispose(); BufferUtils.destroyDirectBuffer(rows); }
            rows = BufferUtils.createByteBuffer(ROW * high * 16);
            table = new Texture2D(new Image(Image.Format.RGBA32F, ROW, high, rows, ColorSpace.Linear));
            dress(table, false, false);
        }
        rows.clear();
        FloatBuffer f = rows.asFloatBuffer();
        f.put(bones, 0, boned);
        for (List<Batch> l : java.util.Arrays.asList(used, thin)) for (Batch b : l) f.put(b.at, 0, b.n * 16);
        table.getImage().setUpdateNeeded();
    }

    private void draw(Batch b, float turn) throws Exception {
        Part p = b.part;
        Pass s = model;
        s.use("u_Skin", 1, p.texture == null ? white : skin(p.texture));
        s.use("u_Baked", 2, p.lightMap == null ? white : skin(p.lightMap));
        s.set("u_Look", p.texture == null ? 0 : 1, p.alphaCut / 255f, p.blend ? 1 : 0, p.light ? 1 : 0);
        s.colour("u_Colour", p.colour, p.lightMap == null ? 0 : 1);
        s.set("u_Turn", p.texture == null ? 1 : p.texture.size, turn, 0, 0);
        s.set("u_Shine", p.lightMap == null ? 0 : 1, b.leaves ? 1 : 0, 0, 0);
        float[] f = p.swirl;
        s.set("u_Swirl", f == null ? 0 : f[0], f == null ? 0 : f[1], f == null ? 0 : f[2], f == null ? 0 : f[3]);
        s.set("u_Rings", f == null ? 0 : 1, f == null ? 0 : f[4], f == null ? 0 : f[5], 0);
        s.set("u_Base", b.base);
        gl.setShader(s.shader);
        gl.renderMesh(mesh(p), 0, b.n, null);
    }

    private void bodies(Camera c, int w, int h, boolean lighting, boolean sort) throws Exception {
        long t = System.nanoTime();
        upload();
        times[1] += System.nanoTime() - t;
        model.use("u_Data", 0, table);
        model.lens(c, w, h, 0.4f, lighting);
        rules(true, true, RenderState.BlendMode.Off);
        for (Batch b : used) draw(b, 0);
        if (sort) thin.sort((a, b) -> Float.compare(b.far, a.far));
        for (Batch b : thin) {
            if (b.part.over && sort) continue;     // later
            if (b.part.light) { rules(true, false, RenderState.BlendMode.Screen); draw(b, 0); continue; }
            rules(true, true, RenderState.BlendMode.Alpha);
            draw(b, 1);
            rules(true, false, RenderState.BlendMode.Alpha);
            draw(b, 2);
        }
    }

    /** Things made of light that stand before the sea and the sky, which are painted over the land once it is done. */
    private boolean above(Camera c, int w, int h, boolean lighting) throws Exception {
        boolean any = false;
        for (Batch b : thin) any |= b.part.over;
        if (!any) return false;
        gl.setFrameBuffer(over);
        gl.setBackgroundColor(com.jme3.math.ColorRGBA.Black);
        gl.clearBuffers(true, false, false);
        model.use("u_Data", 0, table);
        model.lens(c, w, h, 0.4f, lighting);
        rules(true, false, RenderState.BlendMode.Screen);
        for (Batch b : thin) if (b.part.over) draw(b, 0);
        return true;
    }

    private static final boolean TIMED = System.getProperty("openisle.timed") != null;
    /** Nanoseconds so far: sorting out what is in view, writing the table, fetching the picture. */
    public final long[] times = new long[3];

    // ---- a frame

    private FrameBuffer inner, outer, over;
    private Texture2D colours, depths, last;
    private ByteBuffer back;

    private void sizes(int w, int h) {
        if (inner != null && inner.getWidth() == w && inner.getHeight() == h) return;
        if (inner != null) {
            gl.setFrameBuffer(null);
            inner.dispose(); outer.dispose(); colours.getImage().dispose(); depths.getImage().dispose(); last.getImage().dispose(); over.dispose(); glow.getImage().dispose();
            BufferUtils.destroyDirectBuffer(back);
        }
        colours = new Texture2D(w, h, Image.Format.RGBA8);
        depths = new Texture2D(w, h, Image.Format.Depth32F);
        last = new Texture2D(w, h, Image.Format.RGBA8);
        for (Texture2D t : new Texture2D[] {colours, depths, last}) dress(t, direct && t == last, false);
        inner = new FrameBuffer(w, h, 1);
        inner.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(colours));
        inner.setDepthTarget(FrameBuffer.FrameBufferTarget.newTarget(depths));
        outer = new FrameBuffer(w, h, 1);
        outer.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(last));
        over = new FrameBuffer(w, h, 1);
        glow = new Texture2D(w, h, Image.Format.RGBA8);
        dress(glow, false, false);
        over.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(glow));
        over.setDepthTarget(FrameBuffer.FrameBufferTarget.newTarget(depths));
        back = BufferUtils.createByteBuffer(w * h * 4);
    }

    private void begin(int w, int h) {
        if (!direct) fresh();
        sizes(w, h);
        gl.setFrameBuffer(inner);
        rules(true, true, null);
        gl.setShader(blank.shader);
        gl.renderMesh(whole, 0, 1, null);
    }

    private void end(int[] px) {
        if (px == null) return;
        if (TIMED) org.lwjgl.opengl.GL11.glFinish();
        long t = System.nanoTime();
        back.clear();
        gl.readFrameBufferWithFormat(outer, back, Image.Format.BGRA8);
        back.clear();
        back.asIntBuffer().get(px, 0, Math.min(px.length, back.capacity() / 4));
        times[2] += System.nanoTime() - t;
    }

    private Texture2D heavens, sheet, flames;
    private int[] painted;
    private byte[] sheeted;

    @Override
    public void draw(Scene scene, boolean objects, Camera c, int[] px, int w, int h, View view, boolean lighting, float[] marker, float time) {
        if (view != View.GROUND) { plain.draw(scene, objects, c, px, w, h, view, lighting, marker, time); return; }
        plain.paint(scene);
        List<Instance> all = new ArrayList<>();
        if (objects) {
            all.addAll(scene.instances);
            all.addAll(scene.guides);
            all.addAll(signs(scene));
            if (scene.hand != null) all.add(scene.hand);
        }
        long t0 = System.nanoTime();
        gather(all, c, w, h, lighting);
        long t1 = System.nanoTime();
        times[0] += t1 - t0;
        sparks.prepare(objects ? scene.sparks : null, c, w, h, plain.tint);
        does(() -> {
            try {
                begin(w, h);
                Land l = lands.computeIfAbsent(scene.terrain, JmeRenderer::land);
                land.lens(c, w, h, NEAR, lighting);
                land.set("u_From", c.x, c.y, c.z, 0);
                rules(true, true, RenderState.BlendMode.Off);
                land.use("u_Relief", 1, l.relief);
                org.openisle.world.Vortex v = scene.vortex;
                puffs.clear();
                List<org.openisle.world.Effects.Glow> lamps = new ArrayList<>();
                if (objects) scene.effects.show(puffs, lamps);
                int n = Math.min(6, lamps.size());
                Vector4f[] la = new Vector4f[6], lb = new Vector4f[6];
                for (int i = 0; i < 6; i++) { org.openisle.world.Effects.Glow g = i < n ? lamps.get(i) : null; la[i] = g == null ? new Vector4f(0, 0, 1, 0) : new Vector4f(g.x, g.z, g.r, 0); lb[i] = g == null ? new Vector4f() : new Vector4f(g.red, g.green, g.blue, 0); }
                land.shader.getUniform("u_LampA").setValue(VarType.Vector4Array, la);
                land.shader.getUniform("u_LampB").setValue(VarType.Vector4Array, lb);
                land.set("u_Lamps", n);
                boolean torn = v != null && v.hole != null && v.open() > 0;
                land.use("u_Hole", 2, torn ? skin(v.hole) : white);
                land.use("u_Ring", 3, torn ? skin(v.ring) : white);
                land.set("u_Vortex", torn ? v.x : 0, torn ? v.z : 0, torn ? 1 / org.openisle.world.Vortex.SPAN : 0, torn ? Math.min(235, (int) (v.open() * 255)) : -1);
                for (int i = 0; i < l.mesh.length; i++) if (scene.terrain.changed[i] != l.version[i]) { l.version[i] = scene.terrain.changed[i]; l.mesh[i] = mesh(scene.terrain.land.blocks[i]); }
                for (int i = 0; i < l.mesh.length; i++) if (l.mesh[i] != null && seen(scene.terrain, i, c, w, h)) {
                    land.use("u_Ground", 0, l.ground[i]);
                    gl.setShader(land.shader);
                    gl.renderMesh(l.mesh[i], 0, 1, null);
                }
                bodies(c, w, h, lighting, true);
                boolean glowing = above(c, w, h, lighting);
                gl.setFrameBuffer(outer);
                rules(false, false, RenderState.BlendMode.Off);
                if (plain.sky != null && painted != plain.sky) {
                    if (heavens != null) heavens.getImage().dispose();
                    heavens = picture(256, 256, painted = plain.sky, false);
                }
                air.use("u_Picture", 0, colours);
                air.use("u_Depth", 1, depths);
                air.use("u_Sky", 2, plain.sky == null ? white : heavens);
                air.set("u_Size", w, h, (float) Math.tan(c.fov / 2) / (h / 2f), 0);
                air.set("u_From", c.x, c.y, c.z, time);
                air.axes(c);
                air.set("u_Tint", plain.tint[0] / 256f, plain.tint[1] / 256f, plain.tint[2] / 256f, scene.clear ? 0 : 1);
                air.colour("u_Haze", plain.haze, plain.sky == null ? 0 : 1);
                air.colour("u_Sea", plain.sea, Terrain.SEA);
                air.set("u_Hole", torn ? v.x : 0, 0, torn ? v.z : 0, torn ? 45 : 0);
                air.use("u_Glow", 3, glowing ? glow : white);
                air.set("u_Marker", marker == null ? 0 : marker[0], glowing ? 1 : 0, marker == null ? 0 : marker[2], marker == null ? 0 : 1);
                gl.setShader(air.shader);
                gl.renderMesh(whole, 0, 1, null);
                puffs(scene, c, w, h);
                sparkle(w, h);
                end(px);
            } catch (Exception e) { throw new IllegalStateException(e); }
        });
    }

    @Override
    public void drawRoom(List<Instance> things, Camera c, int[] px, int w, int h) {
        gather(things, c, w, h, true);
        does(() -> {
            try {
                begin(w, h);
                bodies(c, w, h, true, false);
                gl.setFrameBuffer(outer);
                rules(false, false, RenderState.BlendMode.Off);
                air.use("u_Picture", 0, colours);
                air.use("u_Depth", 1, depths);
                air.use("u_Sky", 2, white);
                air.set("u_Size", w, h, 1, 1);
                gl.setShader(air.shader);
                gl.renderMesh(whole, 0, 1, null);
                end(px);
            } catch (Exception e) { throw new IllegalStateException(e); }
        });
    }

    /** Whether any of a block of land may be in view. */
    private static boolean seen(Terrain t, int id, Camera c, int w, int h) {
        Block b = t.land.blocks[id];
        float half = Terrain.BLOCK / 2, hy = (t.maxY[id] - t.minY[id]) / 2;
        float mx = b.gridX * Terrain.BLOCK - c.x + half, my = t.minY[id] + hy - c.y, mz = b.gridZ * Terrain.BLOCK - c.z + half;
        float rad = (float) Math.sqrt(half * half * 2 + hy * hy), ky = (float) Math.tan(c.fov / 2), kx = ky * w / h;
        float vx = mx * c.rx + mz * c.rz, vy = mx * c.ux + my * c.uy + mz * c.uz, vz = mx * c.fx + my * c.fy + mz * c.fz;
        if (vz + rad < NEAR) return false;
        return Math.abs(vx) - rad * (float) Math.sqrt(1 + kx * kx) <= Math.max(0, vz) * kx && Math.abs(vy) - rad * (float) Math.sqrt(1 + ky * ky) <= Math.max(0, vz) * ky;
    }

    // ---- the pictures of the game's effects

    private final List<org.openisle.world.Effects.Puff> puffs = new ArrayList<>();
    private static final VertexBuffer.Type[] FLAT = {VertexBuffer.Type.Position, VertexBuffer.Type.Normal, VertexBuffer.Type.Color};
    private static final int[] BROAD = {3, 3, 4};
    private final List<Heap> clouds = new ArrayList<>();

    private void puffs(Scene scene, Camera c, int w, int h) throws Exception {
        if (puffs.isEmpty()) return;
        java.util.IdentityHashMap<org.openisle.world.Effects.Puff, Float> deep = new java.util.IdentityHashMap<>();
        for (org.openisle.world.Effects.Puff p : puffs) deep.put(p, (p.x - c.x) * c.fx + (p.y - c.y) * c.fy + (p.z - c.z) * c.fz);
        puffs.removeIf(p -> deep.get(p) + p.half < 0.5f);
        puffs.sort((a, b) -> a.bright != b.bright ? a.bright ? 1 : -1 : a.bright ? a.sheet.compareTo(b.sheet) : Float.compare(deep.get(b), deep.get(a)));
        float tan = (float) Math.tan(c.fov / 2), wide = tan * w / h;
        puff.use("u_Depth", 0, depths);
        int heap = 0;
        for (int i = 0; i < puffs.size(); ) {
            org.openisle.world.Effects.Puff first = puffs.get(i);
            int j = i;
            while (j < puffs.size() && puffs.get(j).bright == first.bright && puffs.get(j).sheet.equals(first.sheet)) j++;
            Texture t = scene.pictures.apply(first.sheet);
            if (t != null) {
                float[][] v = {new float[(j - i) * 18], new float[(j - i) * 18], new float[(j - i) * 24]};
                int n = 0;
                for (int k = i; k < j; k++) n += quad(puffs.get(k), c, tan, wide, v, n);
                if (n > 0) {
                    for (int k = 0; k < 3; k++) v[k] = java.util.Arrays.copyOf(v[k], n * BROAD[k]);
                    if (heap == clouds.size()) clouds.add(new Heap(FLAT, BROAD));
                    Mesh m = clouds.get(heap++).fill(v);
                    puff.use("u_Sheet", 1, skin(t));
                    puff.set("u_Size", w, h, first.bright ? 1 : 0, 0);
                    rules(false, false, first.bright ? RenderState.BlendMode.Screen : RenderState.BlendMode.Alpha);
                    gl.setShader(puff.shader);
                    gl.renderMesh(m, 0, 1, null);
                }
            }
            i = j;
        }
    }

    private int quad(org.openisle.world.Effects.Puff p, Camera c, float tan, float wide, float[][] v, int at) {
        float cs = (float) Math.cos(p.angle), sn = (float) Math.sin(p.angle), fade = 1;
        float ax = c.rx, ay = 0, az = c.rz, bx = c.ux, by = c.uy, bz = c.uz;
        if (p.flat) { ax = 1; az = 0; bx = 0; by = 0; bz = 1; }
        float[] x = new float[4], y = new float[4], d = new float[4];
        for (int k = 0; k < 4; k++) {
            float u = (k & 1) * 2 - 1 + p.ox, t = ((k >> 1) * 2 - 1 + (p.base ? 1 : 0)) * p.tall - p.oy, e = (u * cs - t * sn) * p.half, f = (u * sn + t * cs) * p.half;
            float wx = p.x + ax * e + bx * f - c.x, wy = p.y + ay * e + by * f - c.y, wz = p.z + az * e + bz * f - c.z;
            d[k] = wx * c.fx + wy * c.fy + wz * c.fz;
            if (d[k] < 0.5f) return 0;
            x[k] = (wx * c.rx + wz * c.rz) / d[k] / wide;
            y[k] = -(wx * c.ux + wy * c.uy + wz * c.uz) / d[k] / tan;
            fade = Math.min(fade, (d[k] - 0.5f) / 3);
        }
        float s = 1f / p.row, inset = 0.002f, u0 = (p.cell & 63) % p.row * s, v0 = (p.cell & 63) / p.row * s;
        for (int k = 0; k < 6; k++) {
            int q = k < 3 ? k : 6 - k, o = at + k;
            if (k == 3) q = 1; if (k == 4) q = 3; if (k == 5) q = 2;
            v[0][o * 3] = x[q]; v[0][o * 3 + 1] = y[q]; v[0][o * 3 + 2] = 1 / d[q];
            v[1][o * 3] = u0 + ((q & 1) == 0 ? inset : s - inset); v[1][o * 3 + 1] = v0 + (q >> 1 == 0 ? s - inset : inset); v[1][o * 3 + 2] = Math.max(0.05f, p.half * 0.35f);
            int col = p.colour, t[] = p.bright ? null : plain.tint;
            for (int m = 0; m < 3; m++) v[2][o * 4 + m] = (col >> 16 - m * 8 & 255) / 255f * (t == null ? 1 : t[m] / 256f);
            v[2][o * 4 + 3] = p.alpha * Math.min(1, fade);
        }
        return 6;
    }

    // ---- sparks

    private final Heap[] glitter = new Heap[2];

    private static final VertexBuffer.Type[] KINDS = {VertexBuffer.Type.Position, VertexBuffer.Type.Normal, VertexBuffer.Type.Tangent, VertexBuffer.Type.Color, VertexBuffer.Type.TexCoord};
    private static final int[] WIDE = {3, 3, 4, 4, 2};

    private void sparkle(int w, int h) throws Exception {
        if (sparks.n == 0 || sparks.shapes == null) return;
        if (sheeted != sparks.shapes) {
            sheeted = sparks.shapes;
            sheet = grey(sparks.shapes);
            flames = sparks.flames == null ? sheet : grey(sparks.flames);
        }
        spark.use("u_Depth", 0, depths);
        spark.use("u_Shapes", 1, sheet);
        spark.use("u_Flames", 2, flames);
        spark.set("u_Size", w, h, 0, 0);
        for (int turn = 0; turn < 2; turn++) {     // soft things, then bright ones
            float[][] v = new float[KINDS.length][];
            int n = 0;
            for (int i = 0; i < sparks.n; i++) if (bright(i) == (turn == 1)) n++;
            if (n == 0) continue;
            for (int k = 0; k < v.length; k++) v[k] = new float[n * 6 * WIDE[k]];
            int o = 0;
            for (int i = 0; i < sparks.n; i++) if (bright(i) == (turn == 1)) { quad(i, v, o); o += 6; }
            if (glitter[turn] == null) glitter[turn] = new Heap(KINDS, WIDE);
            Mesh m = glitter[turn].fill(v);
            rules(false, false, turn == 0 ? RenderState.BlendMode.Alpha : RenderState.BlendMode.Screen);
            gl.setShader(spark.shader);
            gl.renderMesh(m, 0, 1, null);
        }
    }

    private boolean bright(int i) { int how = sparks.look[i * 3 + 1]; return (how & 1) == 1 && how >> 1 != 3; }

    private static Texture2D grey(byte[] px) {
        ByteBuffer b = BufferUtils.createByteBuffer(px.length);
        b.put(px).flip();
        Texture2D t = new Texture2D(new Image(Image.Format.Luminance8, 256, px.length / 256, b, ColorSpace.Linear));
        dress(t, false, false);
        return t;
    }

    private static final float[][] CORNERS = {{-1, -1}, {1, -1}, {1, 1}, {-1, -1}, {1, 1}, {-1, 1}};

    private void quad(int i, float[][] v, int o) {
        float[] a = sparks.at;
        int f = i * SparkPass.F, col = sparks.look[i * 3], how = sparks.look[i * 3 + 1], cell = sparks.look[i * 3 + 2], kind = how >> 1;
        boolean line = kind == 4;
        float x = a[f], y = a[f + 1], r = a[f + 2], dx = 1, dy = 0, l = 0;
        int what = line ? 3 : r <= 0.61f ? 4 : kind == 0 ? 0 : kind == 3 ? 2 : 1;
        if (what == 4) { x = (int) x + 0.5f; y = (int) y + 0.5f; r = 0.5f; }
        if (line) {
            r = Math.max(a[f + 2], a[f + 6]);
            dx = a[f + 4] - x; dy = a[f + 5] - y;
            l = Math.max(0.03f, (float) Math.hypot(dx, dy));
            dx /= l; dy /= l;
        }
        for (int k = 0; k < 6; k++) {
            float u = CORNERS[k][0], t = CORNERS[k][1], along = line ? u < 0 ? -r : l + r : u * r, beside = t * r;
            int p = (o + k) * 3, q = (o + k) * 4, s = (o + k) * 2;
            v[0][p] = x + dx * along - dy * beside;
            v[0][p + 1] = y + dy * along + dx * beside;
            v[0][p + 2] = a[f + 3] * 1.0005f;
            v[1][p] = line ? along : u;
            v[1][p + 1] = line ? beside : t;
            v[1][p + 2] = l;
            v[2][q] = line ? a[f + 2] : cell & 7;
            v[2][q + 1] = line ? a[f + 6] : cell >> 3;
            v[2][q + 2] = a[f + 3];
            v[2][q + 3] = a[f + 7];
            v[3][q] = (col >> 16 & 255) / 255f; v[3][q + 1] = (col >> 8 & 255) / 255f; v[3][q + 2] = (col & 255) / 255f; v[3][q + 3] = a[f + 8];
            v[4][s] = what;
            v[4][s + 1] = how & 1;
        }
    }

    // ---- things whose body isn't known

    private Scene signed;
    private List<Instance> signs = new ArrayList<>();

    private List<Instance> signs(Scene s) {
        if (signed == s && signs.size() == s.unknown.size()) return signed == null ? new ArrayList<>() : signs;
        signed = s;
        signs = new ArrayList<>();
        for (Placement p : s.unknown) {
            float tall = SoftwareRenderer.HEIGHTS[p.kind.ordinal()], w = tall * 0.35f;
            Part q = new Part();
            q.detail = Part.NEAR | Part.MIDDLE | Part.FAR;
            q.colour = SoftwareRenderer.COLOURS[p.kind.ordinal()];
            q.pos = new float[] {-w, 0, -w, w, 0, -w, w, 0, w, -w, 0, w, 0, tall, 0};
            q.normal = new float[] {-0.7f, 0, -0.7f, 0.7f, 0, -0.7f, 0.7f, 0, 0.7f, -0.7f, 0, 0.7f, 0, 1, 0};
            q.uv = new float[10];
            q.index = new int[] {0, 1, 4, 1, 2, 4, 2, 3, 4, 3, 0, 4};
            Model m = new Model();
            m.parts.add(q);
            m.radius = m.height = tall;
            signs.add(new Instance(m, p, s.terrain.heightAt(p.x, p.z), s.terrain.lightAt(p.x, p.z)));
        }
        return signs;
    }
}
