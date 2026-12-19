// Column-major 4x4 matrices for the camera, in Vulkan's clip space (y down, depth 0 to 1).
#pragma once

#include <cmath>

struct Mat4 {
    float m[16] = {};

    static Mat4 identity() {
        Mat4 out;
        out.m[0] = out.m[5] = out.m[10] = out.m[15] = 1.0f;
        return out;
    }

    Mat4 operator*(const Mat4 &other) const {
        Mat4 out;
        for (int col = 0; col < 4; ++col)
            for (int row = 0; row < 4; ++row) {
                float sum = 0.0f;
                for (int k = 0; k < 4; ++k)
                    sum += m[k * 4 + row] * other.m[col * 4 + k];
                out.m[col * 4 + row] = sum;
            }
        return out;
    }
};

struct Vec3 {
    float x, y, z;
    Vec3 operator-(const Vec3 &o) const { return {x - o.x, y - o.y, z - o.z}; }
    float dot(const Vec3 &o) const { return x * o.x + y * o.y + z * o.z; }
    Vec3 cross(const Vec3 &o) const { return {y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x}; }
    Vec3 normalized() const {
        float length = std::sqrt(dot(*this));
        return length > 0.0f ? Vec3{x / length, y / length, z / length} : *this;
    }
};

inline Mat4 lookAt(const Vec3 &eye, const Vec3 &target, const Vec3 &up) {
    Vec3 f = (target - eye).normalized();
    Vec3 s = f.cross(up).normalized();
    Vec3 u = s.cross(f);
    Mat4 out = Mat4::identity();
    out.m[0] = s.x;
    out.m[4] = s.y;
    out.m[8] = s.z;
    out.m[1] = u.x;
    out.m[5] = u.y;
    out.m[9] = u.z;
    out.m[2] = -f.x;
    out.m[6] = -f.y;
    out.m[10] = -f.z;
    out.m[12] = -s.dot(eye);
    out.m[13] = -u.dot(eye);
    out.m[14] = f.dot(eye);
    return out;
}

/** A right-handed perspective projection into Vulkan's clip space. */
inline Mat4 perspective(float fovY, float aspect, float nearZ, float farZ) {
    float t = 1.0f / std::tan(fovY / 2.0f);
    Mat4 out;
    out.m[0] = t / aspect;
    out.m[5] = -t;
    out.m[10] = farZ / (nearZ - farZ);
    out.m[11] = -1.0f;
    out.m[14] = nearZ * farZ / (nearZ - farZ);
    return out;
}

/** A right-handed orthographic projection into Vulkan's clip space. */
inline Mat4 orthographic(float left, float right, float bottom, float top, float nearZ, float farZ) {
    Mat4 out = Mat4::identity();
    out.m[0] = 2.0f / (right - left);
    out.m[5] = -2.0f / (top - bottom);
    out.m[10] = 1.0f / (nearZ - farZ);
    out.m[12] = -(right + left) / (right - left);
    out.m[13] = (top + bottom) / (top - bottom);
    out.m[14] = nearZ / (nearZ - farZ);
    return out;
}
