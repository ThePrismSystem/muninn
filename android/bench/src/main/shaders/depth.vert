#version 450

layout(location = 0) in vec3 position;

// The light's view and projection times the mesh's transform.
layout(push_constant) uniform Constants {
    mat4 lightModel;
} constants;

void main() {
    gl_Position = constants.lightModel * vec4(position, 1.0);
}
