package org.openisle.render;

/** Left-handed camera: x right, y up, z forward when yaw is 0. */
public final class Camera {
    public float x, y, z, yaw, pitch;
    public float fov = 1.0f;                       // vertical, radians
    public float rx, rz, ux, uy, uz, fx, fy, fz;   // right (its y is always 0), up, forward

    public void update() {
        pitch = Math.max(-1.5f, Math.min(1.2f, pitch));
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
        float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        rx = cy; rz = -sy;
        fx = sy * cp; fy = sp; fz = cy * cp;
        ux = -sy * sp; uy = cp; uz = -cy * sp;
    }

    /** Unit ray direction through a pixel. */
    public float[] ray(float px, float py, int w, int h) {
        float s = (float) Math.tan(fov / 2) / (h / 2f);
        float a = (px - w / 2f) * s, b = (h / 2f - py) * s;
        float dx = fx + rx * a + ux * b, dy = fy + uy * b, dz = fz + rz * a + uz * b;
        float l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        return new float[] {dx / l, dy / l, dz / l};
    }
}
