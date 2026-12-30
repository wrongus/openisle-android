// One body of many: where each stands, and how its bones are bent, comes from a table kept in a texture.
in vec3 inPosition;
in vec3 inNormal;
in vec2 inTexCoord;
in vec2 inTexCoord2;
in vec2 inColor;                 // brightness, bone
uniform sampler2D u_Data;
uniform int u_Base;
uniform vec4 u_Lens;             // across, up, nearest, lighting
uniform vec4 u_Right, u_Up, u_Ahead;
uniform vec4 u_Shine;            // light by map, foliage
out vec2 uv, uv2;
out float light;
out float deep;
flat out float fade;
flat out float planned;

vec4 cell(int i) { return texelFetch(u_Data, ivec2(i & 1023, i >> 10), 0); }

void main() {
    int i = u_Base + gl_InstanceID * 4;
    vec4 a = cell(i), b = cell(i + 1), c = cell(i + 2), d = cell(i + 3);
    vec3 p = inPosition, n = inNormal;
    if (d.y >= 0.0) {
        int k = int(d.y + 0.5) + int(inColor.y + 0.5) * 3;
        vec4 x = cell(k), y = cell(k + 1), z = cell(k + 2);
        p = vec3(dot(x, vec4(inPosition, 1.0)), dot(y, vec4(inPosition, 1.0)), dot(z, vec4(inPosition, 1.0)));
        n = vec3(dot(x.xyz, inNormal), dot(y.xyz, inNormal), dot(z.xyz, inNormal));
    }
    p *= d.w;
    vec3 w = a.xyz * p.x + b.xyz * p.y + c.xyz * p.z + vec3(a.w, b.w, c.w);
    vec3 q = a.xyz * n.x + b.xyz * n.y + c.xyz * n.z;
    float ambient = abs(d.x);
    float sun = max(0.0, dot(q, vec3(-0.45, 0.78, 0.43)));
    light = u_Shine.x > 0.5 ? 1.0 : u_Shine.y > 0.5 ? ambient * 0.95 : ambient * (0.62 + 0.38 * sun);
    if (u_Lens.w > 0.5) light *= inColor.x;
    fade = abs(d.z);
    planned = d.z < 0.0 ? 1.0 : 0.0;
    uv = inTexCoord;
    uv2 = inTexCoord2;
    deep = dot(w, u_Ahead.xyz);
    gl_Position = vec4(dot(w, u_Right.xyz) * u_Lens.x, dot(w, u_Up.xyz) * u_Lens.y, deep - 2.0 * u_Lens.z, deep);
}
