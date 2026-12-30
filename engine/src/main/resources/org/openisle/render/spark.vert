in vec3 inPosition;              // dots across, dots down, 1 / distance
in vec3 inNormal;                // where in it this is; for a line, dots along and beside it, and how long it is
in vec4 inTangent;               // cell, or for a line how wide and how near each end is
in vec4 inColor;
in vec2 inTexCoord;              // what it is: 0 dot, 1 a picture, 2 flame, 3 line, 4 a single dot of the screen; and whether it is bright
uniform vec4 u_Size;
out vec3 at;
out vec4 colour;
flat out vec4 more;
flat out vec2 kind;
flat out float near;

void main() {
    at = inNormal;
    more = inTangent;
    colour = inColor;
    kind = inTexCoord;
    near = inPosition.z;
    gl_Position = vec4(inPosition.x / u_Size.x * 2.0 - 1.0, inPosition.y / u_Size.y * 2.0 - 1.0, 0.0, 1.0);
}
