#version 150
in vec3 Position;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float Margin;
out vec2 p;
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    p = Position.xy * Margin;
}
