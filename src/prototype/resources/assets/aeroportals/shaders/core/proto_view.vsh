#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 Eye;
uniform vec3 ClipPoint;
uniform vec3 ClipNormal;
uniform vec2 Lighting;
out vec4 tint;
out vec2 uv;
out float clip;
out float dist;
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    float block = clamp(float(UV2.x) / 240.0, 0.0, 1.0);
    float sky = clamp(float(UV2.y) / 240.0, 0.0, 1.0) * Lighting.x;
    vec3 light = max(vec3(sky / (4.0 - 3.0 * sky)), vec3(1.0, 0.86, 0.68) * (block / (4.0 - 3.0 * block)) * 1.15);
    light = mix(light, vec3(1.0), Lighting.y);
    tint = vec4(Color.rgb * clamp(light, 0.0, 1.0), Color.a);
    uv = UV0;
    clip = dot(Position - ClipPoint, ClipNormal);
    dist = length(Position - Eye);
}
