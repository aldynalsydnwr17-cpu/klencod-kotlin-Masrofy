package app.fnfmodmanager.data

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20

/** Asks the phone's GPU (through a throw-away 1x1 EGL surface) whether it can use ASTC textures. null = could not find out. */
object GpuInfo {
    @Volatile private var cached: Boolean? = null

    fun supportsAstc(): Boolean? {
        cached?.let { return it }
        val result = runCatching {
            val d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val ver = IntArray(2)
            if (!EGL14.eglInitialize(d, ver, 0, ver, 1)) return@runCatching null
            val cfgs = arrayOfNulls<EGLConfig>(1)
            val n = IntArray(1)
            EGL14.eglChooseConfig(
                d,
                intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE),
                0, cfgs, 0, 1, n, 0,
            )
            val cfg = cfgs[0] ?: return@runCatching null
            val ctx = EGL14.eglCreateContext(d, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            val surf = EGL14.eglCreatePbufferSurface(d, cfg, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            try {
                if (!EGL14.eglMakeCurrent(d, surf, surf, ctx)) return@runCatching null
                val ext = GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty()
                ext.contains("GL_KHR_texture_compression_astc_ldr")
            } finally {
                EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(d, surf)
                EGL14.eglDestroyContext(d, ctx)
                EGL14.eglTerminate(d)
            }
        }.getOrNull()
        cached = result
        return result
    }
}
