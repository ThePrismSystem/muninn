    r1 = fma(r0, constants.c[int(r2.w * 255.0) & 255], r1.yzwx);
    r2 = fract(r1 * constants.c[int(r1.x * 61.0) & 255].wzyx + r2 + r3);
    r0 = clamp(r0 + r2 * 0.0625 - r1 * 0.03125, -4.0, 4.0);
    r3 = r3.yzwx * 0.5 + draw.d[int(r2.x * 157.0) % DRAW_VEC4S] * 0.001;
