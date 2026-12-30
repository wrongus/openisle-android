in vec3 at;
in vec4 colour;
flat in vec4 more;
flat in vec2 kind;
flat in float near;
uniform sampler2D u_Depth;
uniform sampler2D u_Shapes;
uniform sampler2D u_Flames;
uniform vec4 u_Size;
out vec4 outColor;

float shape(sampler2D sheet) {
    vec2 t = clamp((at.xy + 1.0) * 16.0 - 0.5, 0.0, 30.99);
    ivec2 i = ivec2(t), o = ivec2(more.xy) * 32 + i;
    vec2 f = t - vec2(i);
    return mix(mix(texelFetch(sheet, o, 0).r, texelFetch(sheet, o + ivec2(1, 0), 0).r, f.x), mix(texelFetch(sheet, o + ivec2(0, 1), 0).r, texelFetch(sheet, o + ivec2(1, 1), 0).r, f.x), f.y);
}

void main() {
    float behind = texelFetch(u_Depth, ivec2(gl_FragCoord.x, u_Size.y - gl_FragCoord.y), 0).r / 0.2, iw = near, v = 1.0;
    bool bright = kind.y > 0.5;
    vec3 c = colour.rgb;
    if (kind.x > 2.5 && kind.x < 3.5) {
        float t = clamp(at.x / at.z, 0.0, 1.0), q = mix(more.x, more.y, t), over = at.x - t * at.z;
        iw = mix(more.z, more.w, t);
        float d = 1.0 - (over * over + at.y * at.y) / (q * q);
        if (d <= 0.0) discard;
        v = bright ? d * d : d;
        if (bright && d > 0.6 && colour.b > 0.56) c = mix(c, vec3(1.0), (d - 0.6) * 1.95);
    } else if (kind.x < 0.5) {
        float d = 1.0 - dot(at.xy, at.xy);
        if (d <= 0.0) discard;
        v = bright ? d * d : min(1.0, d * 2.5);
    } else if (kind.x < 1.5) v = shape(u_Shapes);
    if (iw <= behind || v < 0.01) discard;
    if (kind.x > 1.5 && kind.x < 2.5) {
        v = shape(u_Flames);
        if (v < 0.01) discard;
        c = v < 0.4 ? mix(vec3(0.69, 0.165, 0.031), c, v * 2.5) : mix(c, vec3(1.0, 0.902, 0.541), min(1.0, (v - 0.4) * 1.7));
        outColor = vec4(c, min(1.0, v * 1.3) * colour.a);
        return;
    }
    outColor = bright ? vec4(c * v * colour.a, 1.0) : vec4(c, v * colour.a);
}
