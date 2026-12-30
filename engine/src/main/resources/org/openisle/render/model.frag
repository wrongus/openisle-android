in vec2 uv, uv2;
in float light;
in float deep;
flat in float fade;
flat in float planned;
uniform sampler2D u_Skin;
uniform sampler2D u_Baked;
uniform vec4 u_Look;             // has a skin, least alpha, see-through, made of light
uniform vec4 u_Colour;           // and whether its light is baked
uniform vec4 u_Swirl;            // a turning funnel: how far its skin has slid round and out, how much more at the middle, how far it is twisted at the rim
uniform vec4 u_Rings;            // whether it is one, whether it darkens inwards and thins outwards, how strongly it shines
uniform vec4 u_Turn;             // the skin's size; 0 all, 1 the solid parts, 2 the thin parts
out vec4 outColor;

vec2 slid() {
    vec2 at = uv;
    if (u_Rings.x > 0.5) at += vec2(u_Swirl.x + (1.0 - uv.y) * (1.0 - uv.y) * u_Swirl.z - uv.y * u_Swirl.w / 6.2831853, u_Swirl.y);
    return at;
}

void main() {
    float out_ = uv.y;
    vec2 uv = slid();
    if (planned > 0.5 && (int(gl_FragCoord.x) + int(gl_FragCoord.y) & 1) == 0) discard;
    vec4 c = vec4(u_Colour.rgb, 1.0);
    if (u_Look.x > 0.5) {
        vec2 dx = dFdx(uv) * u_Turn.x, dy = dFdy(uv) * u_Turn.x;
        float level = max(0.0, 0.5 * log2(max(dot(dx, dx), dot(dy, dy)) + 1e-9));
        c = texture(u_Skin, uv);
        float least = min(u_Look.y, max(70.0, 170.0 - level * 30.0) / 255.0); // thin leaves fade in small copies
        if (c.a < (level < 0.5 ? u_Look.y : least)) discard;
    }
    vec3 lit = u_Colour.a > 0.5 ? min(vec3(1.0), c.rgb * (22.0 + texture(u_Baked, uv2).rgb * 255.0) / 128.0) : c.rgb * clamp(light, 0.0, 1.0);
    if (u_Rings.x > 0.5) {
        float t = clamp(out_, 0.0, 1.0);
        lit = c.rgb * u_Colour.rgb;
        if (u_Rings.y > 0.5) lit *= min(1.0, t / 0.4) * min(1.0, (1.0 - t) / 0.4);
        lit *= u_Rings.z;
    }
    float see = u_Look.z > 0.5 && u_Look.x > 0.5 ? min(1.0, u_Colour.a > 0.5 ? c.a : c.a * fade) : fade < 1.0 && u_Look.w < 0.5 ? fade : 1.0;
    float solid = u_Colour.a > 0.5 ? 0.977 : 0.392;
    if (u_Turn.y > 1.5 ? see > solid : u_Turn.y > 0.5 && see <= solid) discard;
    outColor = u_Look.w > 0.5 ? vec4(lit * see, 1.0) : vec4(lit, see);
    gl_FragDepth = 0.2 / deep;
}
