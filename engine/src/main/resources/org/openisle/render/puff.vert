in vec3 inPosition;              // where on the screen, -1 to 1, and 1 / distance
in vec3 inNormal;                // where on its sheet, and how far behind it things begin to show through
in vec4 inColor;
out vec3 at;
out vec4 colour;
noperspective out float near;

void main() {
    at = inNormal;
    colour = inColor;
    near = inPosition.z;
    gl_Position = vec4(inPosition.xy, 0.0, 1.0);
}
