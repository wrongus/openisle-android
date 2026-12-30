in vec3 inPosition;
in vec2 inTexCoord;
in vec2 inColor;
uniform vec4 u_Lens, u_Right, u_Up, u_Ahead, u_From;
out vec2 uv, place;
out float light, deep;

void main() {
    vec3 w = inPosition - u_From.xyz;
    uv = inTexCoord;
    place = inPosition.xz;
    light = u_Lens.w > 0.5 ? inColor.x : 1.0;
    deep = dot(w, u_Ahead.xyz);
    gl_Position = vec4(dot(w, u_Right.xyz) * u_Lens.x, dot(w, u_Up.xyz) * u_Lens.y, deep - 2.0 * u_Lens.z, deep);
}
