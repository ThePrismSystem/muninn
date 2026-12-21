#version 450

layout(location = 0) out vec4 tint;

const vec2 CORNERS[6] = vec2[](vec2(0.0, 0.0), vec2(1.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 0.0), vec2(1.0, 1.0),
                               vec2(0.0, 1.0));

// A HUD's worth of rectangles: two rows of eight at the top left and two at the bottom left.
void main() {
    int column = gl_InstanceIndex % 8;
    int row = gl_InstanceIndex / 8;
    float top = row < 2 ? 0.04 + 0.05 * float(row) : 0.86 + 0.05 * float(row - 2);
    vec2 at = vec2(0.03 + 0.06 * float(column), top) + CORNERS[gl_VertexIndex] * vec2(0.05, 0.035);
    gl_Position = vec4(at * 2.0 - 1.0, 0.0, 1.0);
    tint = vec4(mix(vec3(0.2, 0.6, 1.0), vec3(1.0, 0.8, 0.3), float(column) / 7.0), 0.55);
}
