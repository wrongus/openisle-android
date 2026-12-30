in vec2 uv;
in vec4 colour;
uniform sampler2D u_Picture;
uniform vec4 u_Size;
out vec4 outColor;
void main() { outColor = texture(u_Picture, uv) * colour; if (u_Size.z > 0.5) outColor.a = 1.0; }
