#version 150
in vec3 Position;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float Margin;
out vec2 place;
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    place = Position.xy * Margin;
}
