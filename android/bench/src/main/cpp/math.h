// Column-major 4x4 matrices for the camera, in Vulkan's clip space (y down, depth 0 to 1).
#pragma once

#include <cmath>
#include <cstring>

struct Vec3 {
    float x, y, z;
    Vec3 operator-(const Vec3 &o) const { return {x - o.x, y - o.y, z - o.z}; }
    Vec3 operator+(const Vec3 &o) const { return {x + o.x, y + o.y, z + o.z}; }
    Vec3 operator*(float s) const { return {x * s, y * s, z * s}; }
    float dot(const Vec3 &o) const { return x * o.x + y * o.y + z * o.z; }
    Vec3 cross(const Vec3 &o) const { return {y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x}; }
    float length() const { return std::sqrt(dot(*this)); }
    Vec3 normalized() const {
        float l = length();
        return l > 0.0f ? Vec3{x / l, y / l, z / l} : *this;
    }
};

struct Mat4 {
    float m[16] = {};

    static Mat4 from(const float *values) {
        Mat4 out;
        std::memcpy(out.m, values, sizeof out.m);
        return out;
    }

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

    /** Where this matrix takes point [p], before any divide by w. */
    Vec3 point(const Vec3 &p) const {
        return {m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12], m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13],
                m[2] * p.x + m[6] * p.y + m[10] * p.z + m[14]};
    }

    /** The inverse, by cofactors; the identity when the matrix has none. */
    Mat4 inverse() const {
        const float *a = m;
        Mat4 out;
        float *r = out.m;
        r[0] = a[5] * a[10] * a[15] - a[5] * a[11] * a[14] - a[9] * a[6] * a[15] + a[9] * a[7] * a[14] +
               a[13] * a[6] * a[11] - a[13] * a[7] * a[10];
        r[4] = -a[4] * a[10] * a[15] + a[4] * a[11] * a[14] + a[8] * a[6] * a[15] - a[8] * a[7] * a[14] -
               a[12] * a[6] * a[11] + a[12] * a[7] * a[10];
        r[8] = a[4] * a[9] * a[15] - a[4] * a[11] * a[13] - a[8] * a[5] * a[15] + a[8] * a[7] * a[13] +
               a[12] * a[5] * a[11] - a[12] * a[7] * a[9];
        r[12] = -a[4] * a[9] * a[14] + a[4] * a[10] * a[13] + a[8] * a[5] * a[14] - a[8] * a[6] * a[13] -
                a[12] * a[5] * a[10] + a[12] * a[6] * a[9];
        r[1] = -a[1] * a[10] * a[15] + a[1] * a[11] * a[14] + a[9] * a[2] * a[15] - a[9] * a[3] * a[14] -
               a[13] * a[2] * a[11] + a[13] * a[3] * a[10];
        r[5] = a[0] * a[10] * a[15] - a[0] * a[11] * a[14] - a[8] * a[2] * a[15] + a[8] * a[3] * a[14] +
               a[12] * a[2] * a[11] - a[12] * a[3] * a[10];
        r[9] = -a[0] * a[9] * a[15] + a[0] * a[11] * a[13] + a[8] * a[1] * a[15] - a[8] * a[3] * a[13] -
               a[12] * a[1] * a[11] + a[12] * a[3] * a[9];
        r[13] = a[0] * a[9] * a[14] - a[0] * a[10] * a[13] - a[8] * a[1] * a[14] + a[8] * a[2] * a[13] +
                a[12] * a[1] * a[10] - a[12] * a[2] * a[9];
        r[2] = a[1] * a[6] * a[15] - a[1] * a[7] * a[14] - a[5] * a[2] * a[15] + a[5] * a[3] * a[14] +
               a[13] * a[2] * a[7] - a[13] * a[3] * a[6];
        r[6] = -a[0] * a[6] * a[15] + a[0] * a[7] * a[14] + a[4] * a[2] * a[15] - a[4] * a[3] * a[14] -
               a[12] * a[2] * a[7] + a[12] * a[3] * a[6];
        r[10] = a[0] * a[5] * a[15] - a[0] * a[7] * a[13] - a[4] * a[1] * a[15] + a[4] * a[3] * a[13] +
                a[12] * a[1] * a[7] - a[12] * a[3] * a[5];
        r[14] = -a[0] * a[5] * a[14] + a[0] * a[6] * a[13] + a[4] * a[1] * a[14] - a[4] * a[2] * a[13] -
                a[12] * a[1] * a[6] + a[12] * a[2] * a[5];
        r[3] = -a[1] * a[6] * a[11] + a[1] * a[7] * a[10] + a[5] * a[2] * a[11] - a[5] * a[3] * a[10] -
               a[9] * a[2] * a[7] + a[9] * a[3] * a[6];
        r[7] = a[0] * a[6] * a[11] - a[0] * a[7] * a[10] - a[4] * a[2] * a[11] + a[4] * a[3] * a[10] +
               a[8] * a[2] * a[7] - a[8] * a[3] * a[6];
        r[11] = -a[0] * a[5] * a[11] + a[0] * a[7] * a[9] + a[4] * a[1] * a[11] - a[4] * a[3] * a[9] -
                a[8] * a[1] * a[7] + a[8] * a[3] * a[5];
        r[15] = a[0] * a[5] * a[10] - a[0] * a[6] * a[9] - a[4] * a[1] * a[10] + a[4] * a[2] * a[9] +
                a[8] * a[1] * a[6] - a[8] * a[2] * a[5];
        float det = a[0] * r[0] + a[1] * r[4] + a[2] * r[8] + a[3] * r[12];
        if (det == 0.0f)
            return identity();
        for (float &value : out.m)
            value /= det;
        return out;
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
