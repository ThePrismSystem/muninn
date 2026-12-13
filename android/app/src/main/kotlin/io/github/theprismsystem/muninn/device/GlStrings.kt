package io.github.theprismsystem.muninn.device

import android.opengl.EGL14
import android.opengl.GLES20
import io.github.theprismsystem.muninn.DeviceOnly

/** GL strings such as GL_VERSION, each read from a 1 x 1 offscreen context made and torn down for it. */
@DeviceOnly
object GlStrings {
    fun read(name: Int): String {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)
        val attributes =
            intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE,
                EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE,
                EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE,
            )
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
        EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, IntArray(1), 0)
        val config = configs[0]
        val size = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
        val surface = EGL14.eglCreatePbufferSurface(display, config, size, 0)
        val version = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        val gl = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, version, 0)
        return try {
            EGL14.eglMakeCurrent(display, surface, surface, gl)
            GLES20.glGetString(name).orEmpty()
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroyContext(display, gl)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglTerminate(display)
        }
    }
}
