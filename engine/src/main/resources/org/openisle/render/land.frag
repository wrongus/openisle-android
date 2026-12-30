in vec2 uv;
in float light, deep;
uniform sampler2D u_Ground;
uniform sampler2D u_Relief;
uniform sampler2D u_Hole;        // where a vortex has torn the land open, by how clear it is
uniform sampler2D u_Ring;
uniform vec4 u_Vortex;           // its middle, one over how wide its pictures are, how far it has opened (0 to 255; below 0 for none)
in vec2 place;
uniform vec4 u_LampA[6];         // light thrown on the ground: where, how wide; and its colour
uniform vec4 u_LampB[6];
uniform int u_Lamps;
out vec4 outColor;

void main() {
    vec4 ring = vec4(0.0);
    if (u_Vortex.w >= 0.0) {
        vec2 v = (place - u_Vortex.xy) * u_Vortex.z;
        if (max(abs(v.x), abs(v.y)) < 0.5) {
            if (floor(textureLod(u_Hole, v.yx + 0.5, 0.0).a * 255.0 + 0.5) < u_Vortex.w) discard;
            ring = texture(u_Ring, v.yx + 0.5);
        }
    }
    vec2 at = uv.yx;
    float broad = texture(u_Relief, at * 8.0).r * 255.0 / 127.0, fine = texture(u_Relief, at * 40.0).r * 255.0 / 127.0;
    float k = broad * mix(1.0, fine, 0.75 * clamp(1.0 - deep / 260.0, 0.0, 1.0));
    k = mix(k, 1.0, smoothstep(300.0, 460.0, deep));
    outColor = vec4(min(vec3(1.0), texture(u_Ground, at).rgb * light * k), 1.0);
    outColor.rgb = mix(outColor.rgb, ring.rgb * light, ring.a);
    for (int i = 0; i < u_Lamps; i++) {
        float d = length(place - u_LampA[i].xy) / u_LampA[i].z;
        if (d < 1.0) outColor.rgb += texture(u_Ground, at).rgb * u_LampB[i].rgb * (1.0 - d * d) * (1.0 - d * d);
    }
    gl_FragDepth = 0.2 / deep;
}
