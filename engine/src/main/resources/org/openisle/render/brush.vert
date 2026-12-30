in vec3 inPosition;              // dots across and down the window
in vec2 inTexCoord;
in vec4 inColor;
uniform vec4 u_Size;
out vec2 uv;
out vec4 colour;
void main() {
    uv = inTexCoord;
    colour = inColor;
    gl_Position = vec4(inPosition.x / u_Size.x * 2.0 - 1.0, 1.0 - inPosition.y / u_Size.y * 2.0, 0.0, 1.0);
}
