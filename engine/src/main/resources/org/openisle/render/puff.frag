// One picture of an effect.
in vec3 at;
in vec4 colour;
noperspective in float near;
uniform sampler2D u_Depth;
uniform sampler2D u_Sheet;
uniform vec4 u_Size;             // width, height, and whether it adds light
out vec4 outColor;

void main() {
    float behind = texelFetch(u_Depth, ivec2(gl_FragCoord.x, u_Size.y - gl_FragCoord.y), 0).r / 0.2;
    if (near <= behind) discard;
    float room = behind > 0.0 ? clamp((1.0 / behind - 1.0 / near) / at.z, 0.0, 1.0) : 1.0;
    vec4 c = texture(u_Sheet, at.xy) * colour;
    c.a *= room;
    if (c.a < 0.004) discard;
    outColor = u_Size.z > 0.5 ? vec4(c.rgb * c.a, 1.0) : c;
}
