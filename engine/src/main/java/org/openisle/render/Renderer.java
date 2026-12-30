package org.openisle.render;

import org.openisle.world.Scene;

/** Swap point for other back ends, such as a jMonkeyEngine one. */
public interface Renderer {
    enum View { GROUND, LAND_TYPES, ALTITUDE }

    /** Draws one frame into packed 0xRRGGBB pixels. marker is a ground point or null. */
    void draw(Scene scene, boolean objects, Camera cam, int[] pixels, int w, int h, View view, boolean lighting, float[] marker, float time);

    /** Draws the inside of a building: just these things on black, in this order, so put see-through ones last. */
    void drawRoom(java.util.List<Scene.Instance> things, Camera cam, int[] pixels, int w, int h);
}
