package com.nexpcb.pro.ui.gl3d

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import androidx.compose.ui.geometry.Offset
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Hardware-Accelerated OpenGL ES 3.0 Cook-Torrance Metallic-Roughness PBR Renderer for PcbDocument.
 * Uses GLSL #version 300 es microfacet GGX + Fresnel-Schlick + 3-point studio lighting + hemisphere sky reflection.
 */
class PcbGl3dRenderer : GLSurfaceView.Renderer {

    @Volatile var yawDeg: Float = -28f
    @Volatile var pitchDeg: Float = 54f
    @Volatile var zoomFactor: Float = 1.08f

    @Volatile private var pendingMesh: PbrMesh3d? = null
    @Volatile private var centerXMm: Float = 25f
    @Volatile private var centerYMm: Float = 20f
    @Volatile private var spanMm: Float = 60f

    private var programId: Int = 0
    private var vboId: Int = 0
    private var vertexCount: Int = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    // Published snapshot of MVP + viewport for synchronized 2D RefDes / EIA text overlay
    @Volatile var publishedMvp: FloatArray = FloatArray(16)
        private set
    @Volatile var viewportW: Int = 1
        private set
    @Volatile var viewportH: Int = 1
        private set

    fun updateScene(scene: BuiltPcbScene3d) {
        centerXMm = scene.centerXMm
        centerYMm = scene.centerYMm
        spanMm = max(18f, max(scene.boardWMm, scene.boardHMm))
        pendingMesh = scene.mesh
    }

    /**
     * Projects a world (xMm, yMm, zMm) coordinate using the exact live OpenGL MVP matrix!
     */
    fun projectWorldToScreen(xMm: Float, yMm: Float, zMm: Float): Offset? {
        val m = publishedMvp
        val vw = viewportW
        val vh = viewportH
        if (vw <= 1 || vh <= 1) return null
        val inVec = floatArrayOf(xMm, -yMm, zMm, 1f) // Note: PCB Y-down mapped to GL Y-up (-yMm)
        val clip = FloatArray(4)
        Matrix.multiplyMV(clip, 0, m, 0, inVec, 0)
        if (clip[3] <= 0.05f) return null
        val ndcX = clip[0] / clip[3]
        val ndcY = clip[1] / clip[3]
        if (ndcX < -1.2f || ndcX > 1.2f || ndcY < -1.2f || ndcY > 1.2f) return null
        val sx = (ndcX * 0.5f + 0.5f) * vw
        val sy = (1.0f - (ndcY * 0.5f + 0.5f)) * vh
        return Offset(sx, sy)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.024f, 0.035f, 0.059f, 1.0f) // #06090F deep studio backdrop
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE) // Two-sided rendering for imported .stl/.obj/.glb safety

        programId = buildProgram(VERTEX_SHADER_300_ES, FRAGMENT_SHADER_PBR_300_ES)
        val bufs = IntArray(1)
        GLES30.glGenBuffers(1, bufs, 0)
        vboId = bufs[0]
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = max(1, width)
        viewportH = max(1, height)
        GLES30.glViewport(0, 0, viewportW, viewportH)
        val aspect = viewportW.toFloat() / viewportH.toFloat()
        Matrix.perspectiveM(projMatrix, 0, 36f, aspect, 2.0f, 1200.0f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val next = pendingMesh
        if (next != null) {
            pendingMesh = null
            uploadMeshToVbo(next)
        }

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        if (programId == 0 || vertexCount == 0) return

        val dist = (spanMm * 1.62f) / zoomFactor.coerceIn(0.35f, 4.0f)
        val elevRad = Math.toRadians(pitchDeg.toDouble()).toFloat()
        val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()

        // Orbit camera around PCB center (mapped into right-handed Z-up / Y-north space: worldX = xMm, worldY = -yMm, worldZ = zMm)
        val eyeX = centerXMm + dist * cos(elevRad) * sin(yawRad)
        val eyeY = -centerYMm - dist * cos(elevRad) * cos(yawRad)
        val eyeZ = dist * sin(elevRad)

        Matrix.setLookAtM(
            viewMatrix, 0,
            eyeX, eyeY, eyeZ,
            centerXMm, -centerYMm, 0.5f,
            0f, 0f, 1f
        )

        // Model matrix flips CAD Y-down (yMm) to right-handed 3D Y-up (-yMm) while keeping Z-up intact
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.scaleM(modelMatrix, 0, 1f, -1f, 1f)

        // Compute MVP cleanly: viewProj * rawPoint where we already negate Y in shader or modelMatrix!
        // Note: projectWorldToScreen passes -yMm directly, so publish (proj * view) and apply scale(1,-1,1) in shader!
        val vpMatrix = FloatArray(16)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        publishedMvp = vpMatrix.copyOf()

        Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, mvMatrix, 0)

        GLES30.glUseProgram(programId)
        val uMvp = GLES30.glGetUniformLocation(programId, "uMvp")
        val uEyePos = GLES30.glGetUniformLocation(programId, "uEyePos")
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniform3f(uEyePos, eyeX, eyeY, eyeZ)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        val stride = PbrMesh3d.FLOATS_PER_VERTEX * 4

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)

        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)

        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, stride, 6 * 4)

        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 2, GLES30.GL_FLOAT, false, stride, 10 * 4)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glDisableVertexAttribArray(3)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun uploadMeshToVbo(mesh: PbrMesh3d) {
        val fb: FloatBuffer = ByteBuffer
            .allocateDirect(mesh.vertexData.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(mesh.vertexData)
                position(0)
            }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.vertexData.size * 4, fb, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        vertexCount = mesh.vertexData.size / PbrMesh3d.FLOATS_PER_VERTEX
    }

    private fun buildProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsSrc)
        if (vs == 0 || fs == 0) return 0
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            GLES30.glDeleteShader(s)
            return 0
        }
        return s
    }

    companion object {
        private const val VERTEX_SHADER_300_ES = """#version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNormal;
            layout(location = 2) in vec4 aColor;
            layout(location = 3) in vec2 aMat; // x = metallic, y = roughness

            uniform mat4 uMvp;

            out vec3 vWorldPos;
            out vec3 vWorldNormal;
            out vec4 vColor;
            out vec2 vMat;

            void main() {
                vWorldPos = vec3(aPos.x, -aPos.y, aPos.z);
                vWorldNormal = normalize(vec3(aNormal.x, -aNormal.y, aNormal.z));
                vColor = aColor;
                vMat = aMat;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val FRAGMENT_SHADER_PBR_300_ES = """#version 300 es
            precision highp float;

            in vec3 vWorldPos;
            in vec3 vWorldNormal;
            in vec4 vColor;
            in vec2 vMat;

            uniform vec3 uEyePos;
            out vec4 fragColor;

            const float PI = 3.14159265359;

            float distributionGGX(vec3 N, vec3 H, float roughness) {
                float a = roughness * roughness;
                float a2 = a * a;
                float NdotH = max(dot(N, H), 0.0);
                float NdotH2 = NdotH * NdotH;
                float denom = (NdotH2 * (a2 - 1.0) + 1.0);
                return a2 / max(PI * denom * denom, 0.0001);
            }

            float geometrySchlickGGX(float NdotV, float roughness) {
                float r = roughness + 1.0;
                float k = (r * r) / 8.0;
                return NdotV / max(NdotV * (1.0 - k) + k, 0.0001);
            }

            vec3 fresnelSchlick(float cosTheta, vec3 F0) {
                return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
            }

            vec3 evalLight(vec3 L, vec3 radiance, vec3 N, vec3 V, vec3 albedo, float metallic, float roughness, vec3 F0) {
                vec3 H = normalize(V + L);
                float NdotL = max(dot(N, L), 0.0);
                float NdotV = max(dot(N, V), 0.02);
                if (NdotL <= 0.0) return vec3(0.0);

                float NDF = distributionGGX(N, H, roughness);
                float G = geometrySchlickGGX(NdotV, roughness) * geometrySchlickGGX(NdotL, roughness);
                vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);

                vec3 spec = (NDF * G * F) / max(4.0 * NdotV * NdotL, 0.001);
                vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
                return (kD * albedo / PI + spec) * radiance * NdotL;
            }

            void main() {
                vec3 V = normalize(uEyePos - vWorldPos);
                vec3 N = normalize(vWorldNormal);
                if (dot(N, V) < 0.0) N = -N;

                vec3 albedo = pow(clamp(vColor.rgb, 0.0, 1.0), vec3(2.2));
                float metallic = clamp(vMat.x, 0.0, 1.0);
                float roughness = clamp(vMat.y, 0.08, 1.0);
                vec3 F0 = mix(vec3(0.04), albedo, metallic);

                // 3-Point Studio Lighting (Warm Key + Cool Sky Fill + Rim Specular)
                vec3 Lo = vec3(0.0);
                Lo += evalLight(normalize(vec3(0.45, -0.55, 0.72)), vec3(3.1, 2.95, 2.8), N, V, albedo, metallic, roughness, F0);
                Lo += evalLight(normalize(vec3(-0.62, 0.35, 0.68)), vec3(1.45, 1.65, 1.95), N, V, albedo, metallic, roughness, F0);
                Lo += evalLight(normalize(vec3(0.10, 0.78, 0.42)), vec3(1.10, 1.15, 1.25), N, V, albedo, metallic, roughness, F0);

                // Studio Hemisphere Environment IBL approximation for realistic metallic copper/gold sheen
                vec3 R = reflect(-V, N);
                vec3 skyEnv = mix(vec3(0.08, 0.10, 0.14), vec3(0.55, 0.64, 0.78), clamp(R.z * 0.5 + 0.5, 0.0, 1.0));
                vec3 Fenv = fresnelSchlick(max(dot(N, V), 0.0), F0);
                vec3 envSpec = skyEnv * Fenv * (1.0 - roughness * 0.65) * (0.45 + 0.85 * metallic);
                vec3 ambient = albedo * (1.0 - metallic * 0.75) * mix(0.14, 0.28, N.z * 0.5 + 0.5) + envSpec;

                vec3 color = ambient + Lo;
                // ACES filmic tone mapping + gamma 1/2.2
                color = (color * (2.51 * color + 0.03)) / (color * (2.43 * color + 0.59) + 0.14);
                color = pow(clamp(color, 0.0, 1.0), vec3(1.0 / 2.2));

                fragColor = vec4(color, vColor.a);
            }
        """
    }
}
