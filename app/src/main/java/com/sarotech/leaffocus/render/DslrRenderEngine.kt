package com.sarotech.leaffocus.render

import android.content.Context
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Offscreen OpenGL ES 3.0+ Two-Pass DSLR Renderer:
 * Pass 1: Optical Bokeh + Zero-Halo Foreground Guard (bokeh_fragment.glsl)
 * Pass 2: DSLR Color Grading + 6 Vintage Filters + Grain (color_vintage_fragment.glsl)
 */
class DslrRenderEngine(private val context: Context) {

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var bokehProgram = 0
    private var colorProgram = 0
    private lateinit var quadBuffer: FloatBuffer

    private val quadVertices = floatArrayOf(
        -1f, -1f, 0f, 0f,
         1f, -1f, 1f, 0f,
        -1f,  1f, 0f, 1f,
         1f,  1f, 1f, 1f
    )

    fun render(
        source: Bitmap,
        depthMap: Bitmap,
        hairAlpha: Bitmap,
        params: EditParams
    ): Bitmap {
        val w = source.width
        val h = source.height
        initEgl(w, h)
        initShaders()

        val colorTex = uploadTexture(source)
        val depthTex = uploadTexture(depthMap)
        val alphaTex = uploadTexture(hairAlpha)

        // Intermediate FBO for Pass 1 -> Pass 2
        val fboIds = IntArray(1)
        val interTexIds = IntArray(1)
        GLES30.glGenFramebuffers(1, fboIds, 0)
        GLES30.glGenTextures(1, interTexIds, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, interTexIds[0])
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboIds[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, interTexIds[0], 0)

        // PASS 1: Optical Bokeh
        GLES30.glViewport(0, 0, w, h)
        GLES30.glUseProgram(bokehProgram)
        bindQuad()
        bindTexture(colorTex, 0, bokehProgram, "uColorTex")
        bindTexture(depthTex, 1, bokehProgram, "uDepthTex")
        bindTexture(alphaTex, 2, bokehProgram, "uHairAlphaTex")
        GLES30.glUniform2f(GLES30.glGetUniformLocation(bokehProgram, "uTexelSize"), 1f / w, 1f / h)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bokehProgram, "uFocusDepth"), params.focusDepth)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bokehProgram, "uAperture"), params.aperture)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(bokehProgram, "uBokehStyle"), params.bokehStyle.id)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bokehProgram, "uHighlightBoost"), params.highlightBoost)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bokehProgram, "uForegroundBlur"), if (params.foregroundBlur) 1f else 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(bokehProgram, "uEdgeFeather"), params.edgeFeather)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        // PASS 2: Color Grading & 6 Vintage Filters -> Default PBuffer Surface
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, w, h)
        GLES30.glUseProgram(colorProgram)
        bindQuad()
        bindTexture(interTexIds[0], 0, colorProgram, "uInputTex")
        GLES30.glUniform2f(GLES30.glGetUniformLocation(colorProgram, "uTexelSize"), 1f / w, 1f / h)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(colorProgram, "uBrightness"), params.brightness)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(colorProgram, "uContrast"), params.contrast)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(colorProgram, "uSaturation"), params.saturation)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(colorProgram, "uWarmth"), params.warmth)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(colorProgram, "uSharpness"), params.sharpness)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(colorProgram, "uGrain"), params.grain)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(colorProgram, "uVignette"), params.vignette)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(colorProgram, "uVintageFilter"), params.vintageFilter.id)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        val pixelBuf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixelBuf)
        pixelBuf.rewind()

        val outBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBitmap.copyPixelsFromBuffer(pixelBuf)

        GLES30.glDeleteTextures(3, intArrayOf(colorTex, depthTex, alphaTex), 0)
        GLES30.glDeleteTextures(1, interTexIds, 0)
        GLES30.glDeleteFramebuffers(1, fboIds, 0)
        releaseEgl()
        return outBitmap
    }

    private fun initEgl(w: Int, h: Int) {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        EGL14.eglInitialize(eglDisplay, version, 0, version, 1)
        val attribList = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, 1, numConfigs, 0)
        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        val surfAttribs = intArrayOf(EGL14.EGL_WIDTH, w, EGL14.EGL_HEIGHT, h, EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreatePbufferSurface(eglDisplay, configs[0], surfAttribs, 0)
        EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
    }

    private fun initShaders() {
        quadBuffer = ByteBuffer.allocateDirect(quadVertices.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(quadVertices)
                position(0)
            }
        val vertSrc = context.assets.open("shaders/vertex_quad.glsl").bufferedReader().use { it.readText() }
        val bokehSrc = context.assets.open("shaders/bokeh_fragment.glsl").bufferedReader().use { it.readText() }
        val colorSrc = context.assets.open("shaders/color_vintage_fragment.glsl").bufferedReader().use { it.readText() }
        bokehProgram = linkProgram(vertSrc, bokehSrc)
        colorProgram = linkProgram(vertSrc, colorSrc)
    }

    private fun linkProgram(vertSrc: String, fragSrc: String): Int {
        val v = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val f = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, v)
        GLES30.glAttachShader(prog, f)
        GLES30.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        return shader
    }

    private fun uploadTexture(bitmap: Bitmap): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        return ids[0]
    }

    private fun bindQuad() {
        quadBuffer.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, quadBuffer)
        quadBuffer.position(2)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, quadBuffer)
    }

    private fun bindTexture(texId: Int, unit: Int, program: Int, uniformName: String) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(program, uniformName), unit)
    }

    private fun releaseEgl() {
        EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(eglDisplay, eglSurface)
        EGL14.eglDestroyContext(eglDisplay, eglContext)
        EGL14.eglTerminate(eglDisplay)
    }
}
