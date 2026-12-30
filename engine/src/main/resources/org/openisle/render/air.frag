// Sky, sea, the light of the hour and haze, over the finished land. Its rows run from the top.
uniform sampler2D u_Picture;
uniform sampler2D u_Depth;
uniform sampler2D u_Sky;
uniform sampler2D u_Glow;        // things made of light, if there are any
uniform vec4 u_Size;             // width, height, how wide a dot is a metre away, indoors
uniform vec4 u_From;             // and the time
uniform vec4 u_Right, u_Up, u_Ahead;
uniform vec4 u_Tint;             // and whether there is haze
uniform vec4 u_Haze;             // and whether the sky is painted
uniform vec4 u_Sea;              // and its level
uniform vec4 u_Hole;             // a hole in the land the sea doesn't fill: its middle and how wide it is
uniform vec4 u_Marker;           // and whether there is anything in u_Glow, and whether there is a marker
out vec4 outColor;

vec3 dot2(int i, int j) {
    i = (i + 512) & 511;
    return texelFetch(u_Sky, ivec2(i & 255, j + (i >= 256 ? 128 : 0)), 0).rgb;
}

vec3 above(vec3 d) {
    float round = atan(d.x, d.z) / 3.14159265, up = atan(d.y, length(d.xz)) / 3.14159265 * 2.0;
    if (round < 0.0) round += 2.0;
    float u = round * 256.0 - 0.5, v = (1.0 - max(0.0, up)) * 127.0;
    int i = int(floor(u)), j = min(126, int(v));
    float a = u - float(i), b = v - float(j);
    return mix(mix(dot2(i, j), dot2(i + 1, j), a), mix(dot2(i, j + 1), dot2(i + 1, j + 1), a), b);
}

vec4 lit(vec3 c) {
    if (u_Marker.y > 0.5) c = 1.0 - (1.0 - c) * (1.0 - texelFetch(u_Glow, ivec2(gl_FragCoord.x, u_Size.y - gl_FragCoord.y), 0).rgb);
    return vec4(c, 1.0);
}

void main() {
    ivec2 at = ivec2(gl_FragCoord.x, u_Size.y - gl_FragCoord.y);
    vec3 col = texelFetch(u_Picture, at, 0).rgb;
    if (u_Size.w > 0.5) { outColor = vec4(col, 1.0); return; }
    float z = texelFetch(u_Depth, at, 0).r, far = 1e30, dist = z > 0.0 ? 0.2 / z : far;
    float a = (gl_FragCoord.x - u_Size.x / 2.0) * u_Size.z, b = (u_Size.y / 2.0 - gl_FragCoord.y) * u_Size.z;
    vec3 d = u_Ahead.xyz + u_Right.xyz * a + u_Up.xyz * b;
    float sea = (u_Sea.w - u_From.y) / d.y, len = length(d);
    bool dry = u_Hole.w > 0.0 && dist < far && length(u_From.xz + d.xz * dist - u_Hole.xz) < u_Hole.w && length(u_From.xz + d.xz * sea - u_Hole.xz) < u_Hole.w;
    if (sea > 0.0 && sea < 60000.0 && sea < dist && !dry) {
        vec2 w = u_From.xz + d.xz * sea;
        float steep = abs(d.y) / len, calm = 1.0 / (1.0 + sea * 0.0015), t = u_From.w;
        float wave = (sin(w.x * 0.11 + t * 1.1) + sin(w.y * 0.13 - w.x * 0.05 + t * 0.8) + sin((w.x + w.y) * 0.041 - t * 0.6)) * calm;
        float s = 1.0 - steep;
        vec3 water = mix(u_Sea.rgb, u_Haze.rgb, 0.78 * s * s * s) * clamp((236.0 + wave * 7.0) / 256.0, 0.0, 1.0);
        float alpha = dist < far ? min(1.0, (110.0 + (dist - sea) * len * 5.0) / 256.0) : 1.0;
        col = mix(col, water, alpha);
        dist = sea;
    } else if (dist == far) {
        float up = max(0.0, d.y / len);
        outColor = lit(u_Haze.w > 0.5 ? mix(u_Haze.rgb, above(d), min(1.0, up * 14.0)) : mix(vec3(0.749, 0.827, 0.886), vec3(0.247, 0.471, 0.710), min(1.0, up * 1.7)));
        return;
    }
    if (u_Marker.w > 0.5) {
        vec2 g = u_From.xz + d.xz * dist - u_Marker.xz;
        float ring = 1.0 - abs(length(g) - 12.0) / 1.8;
        if (ring > 0.0) col = mix(col, vec3(1.0, 0.953, 0.769), ring * 0.78);
    }
    col *= u_Tint.rgb;
    if (u_Tint.w > 0.5) col = mix(col, u_Haze.rgb, clamp((dist - 1500.0) / 5000.0, 0.0, 1.0));
    outColor = lit(col);
}
