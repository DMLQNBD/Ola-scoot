package com.example.engine

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.input.CanInputManager
import com.example.model.CameraMode
import com.example.model.DashboardTheme
import com.example.model.GameMode
import com.example.model.GamePhase
import com.example.model.GameSettings
import com.example.model.HudTelemetry
import kotlin.math.cos
import kotlin.math.sin
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Ultra-lightweight OpenGL ES 2.0 renderer with flat-shaded directional lighting,
 * distance fog, AMOLED Night / Day High-Contrast atmosphere switching, dual cameras
 * (First-Person Cockpit + Third-Person Chase with dynamic speed FOV), and zero per-frame allocations.
 */
class RacingGlRenderer(
    private val inputManager: CanInputManager,
    val world: GameWorldState,
    private val settingsProvider: () -> GameSettings,
    private val onCameraToggledFromHardware: () -> Unit,
    private val onHardwareConfirm: () -> Unit,
    private val onTelemetryUpdate: (HudTelemetry) -> Unit
) : GLSurfaceView.Renderer {

    companion object {
        private const val VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            uniform vec3 uLightDir;
            uniform vec3 uColorTint;
            uniform float uAmbient;
            uniform float uDiffuseStrength;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec3 aColor;
            varying vec3 vLitColor;
            varying float vFogDepth;
            void main() {
                vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
                vec3 worldNormal = normalize(mat3(uModelMatrix) * aNormal);
                float ndotl = max(dot(worldNormal, normalize(uLightDir)), 0.0);
                vec3 baseColor = aColor * uColorTint;
                vLitColor = baseColor * (uAmbient + ndotl * uDiffuseStrength);
                vec4 clipPos = uMvpMatrix * vec4(aPosition, 1.0);
                vFogDepth = clipPos.w;
                gl_Position = clipPos;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec3 uFogColor;
            uniform float uFogStart;
            uniform float uFogEnd;
            varying vec3 vLitColor;
            varying float vFogDepth;
            void main() {
                float fogFactor = clamp((uFogEnd - vFogDepth) / (uFogEnd - uFogStart), 0.0, 1.0);
                vec3 finalRgb = mix(uFogColor, vLitColor, fogFactor);
                gl_FragColor = vec4(finalRgb, 1.0);
            }
        """
    }

    private var programId = 0
    private var uMvpMatrixHandle = 0
    private var uModelMatrixHandle = 0
    private var uLightDirHandle = 0
    private var uColorTintHandle = 0
    private var uAmbientHandle = 0
    private var uDiffuseStrengthHandle = 0
    private var uFogColorHandle = 0
    private var uFogStartHandle = 0
    private var uFogEndHandle = 0
    private var aPositionHandle = 0
    private var aNormalHandle = 0
    private var aColorHandle = 0

    private var meshes: ProceduralMeshes.MeshLibrary? = null

    // Pre-allocated scratch matrices & input struct (zero per-frame heap allocations)
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val cockpitViewMatrix = FloatArray(16)
    private val cockpitProjMatrix = FloatArray(16)
    private val cockpitVpMatrix = FloatArray(16)
    private val frameInput = CanInputManager.FrameInput()

    // Spring-damped chase camera state
    private var chaseCamX = 0f
    private var chaseCamY = 3.2f
    private var chaseCamZ = 6.5f
    private var currentFov = 64f
    private var aspectRatio = 16f / 9f

    private var lastFrameNanos = 0L
    private var lastHudEmitNanos = 0L

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)

        programId = createShaderProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        uMvpMatrixHandle = GLES20.glGetUniformLocation(programId, "uMvpMatrix")
        uModelMatrixHandle = GLES20.glGetUniformLocation(programId, "uModelMatrix")
        uLightDirHandle = GLES20.glGetUniformLocation(programId, "uLightDir")
        uColorTintHandle = GLES20.glGetUniformLocation(programId, "uColorTint")
        uAmbientHandle = GLES20.glGetUniformLocation(programId, "uAmbient")
        uDiffuseStrengthHandle = GLES20.glGetUniformLocation(programId, "uDiffuseStrength")
        uFogColorHandle = GLES20.glGetUniformLocation(programId, "uFogColor")
        uFogStartHandle = GLES20.glGetUniformLocation(programId, "uFogStart")
        uFogEndHandle = GLES20.glGetUniformLocation(programId, "uFogEnd")

        aPositionHandle = GLES20.glGetAttribLocation(programId, "aPosition")
        aNormalHandle = GLES20.glGetAttribLocation(programId, "aNormal")
        aColorHandle = GLES20.glGetAttribLocation(programId, "aColor")

        meshes = ProceduralMeshes.createAll(world.trackSpline)
        lastFrameNanos = System.nanoTime()
        lastHudEmitNanos = lastFrameNanos
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        aspectRatio = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(cockpitProjMatrix, 0, 58f, aspectRatio, 0.08f, 12f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val lib = meshes ?: return
        val nowNanos = System.nanoTime()
        val dt = ((nowNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNanos = nowNanos

        val settings = settingsProvider()

        // Handle hardware CAN Cruise/R button or keyboard C/Enter pulses
        if (world.phase == GamePhase.PLAYING) {
            if (inputManager.consumeCameraToggle()) {
                onCameraToggledFromHardware()
            }
            inputManager.consumeConfirm() // consume paired confirm during play
        } else {
            inputManager.consumeCameraToggle()
            if (inputManager.consumeConfirm()) {
                onHardwareConfirm()
            }
        }

        // Advance simulation
        inputManager.sampleFrameInput(settings.autoAccelerate, frameInput)
        world.update(dt, frameInput, settings)

        // Emit HUD telemetry at ~30 Hz to keep Compose overhead minimal
        if (nowNanos - lastHudEmitNanos >= 33_000_000L) {
            lastHudEmitNanos = nowNanos
            onTelemetryUpdate(world.buildHudSnapshot(inputManager, settings))
        }

        // Configure Sky, Fog, and Lighting for AMOLED Night vs Day High-Contrast
        val isNight = settings.theme == DashboardTheme.AMOLED_NIGHT
        val crashTint = world.crashFlashTimer * 0.55f
        val skyR = (if (isNight) 0.015f else 0.78f) + crashTint
        val skyG = (if (isNight) 0.028f else 0.87f) * (1f - crashTint * 0.5f)
        val skyB = (if (isNight) 0.058f else 0.96f) * (1f - crashTint * 0.5f)

        GLES20.glClearColor(skyR.coerceAtMost(1f), skyG.coerceAtLeast(0f), skyB.coerceAtLeast(0f), 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        GLES20.glUseProgram(programId)
        GLES20.glUniform3f(uFogColorHandle, skyR.coerceAtMost(1f), skyG.coerceAtLeast(0f), skyB.coerceAtLeast(0f))
        GLES20.glUniform1f(uFogStartHandle, if (isNight) 52f else 75f)
        GLES20.glUniform1f(uFogEndHandle, if (isNight) 210f else 280f)
        GLES20.glUniform3f(uLightDirHandle, 0.35f, 0.88f, 0.32f)
        GLES20.glUniform1f(uAmbientHandle, if (isNight) 0.52f else 0.68f)
        GLES20.glUniform1f(uDiffuseStrengthHandle, if (isNight) 0.65f else 0.55f)

        // Setup Camera & Projection
        updateCamera(dt, settings)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Render active world geometry
        val isHighway = world.phase == GamePhase.MENU || world.mode == GameMode.ENDLESS_TRAFFIC
        if (isHighway) {
            renderHighwayWorld(lib)
        } else {
            renderCircuitWorld(lib)
        }

        // Render Player Scooter (Third-Person Chase OR Menu Attract) vs First-Person Cockpit
        if (world.phase == GamePhase.MENU || settings.cameraMode == CameraMode.THIRD_PERSON) {
            renderThirdPersonScooter(lib)
        } else {
            renderFirstPersonCockpit(lib)
        }
    }

    private fun updateCamera(dt: Float, settings: GameSettings) {
        val p = world.physics
        if (world.phase == GamePhase.MENU) {
            // Smooth dynamic orbit showcase camera for Main Menu attract backdrop
            val angle = world.attractTimeSec * 0.38f
            val camX = p.x + sin(angle) * 4.8f
            val camZ = p.z + cos(angle) * 5.2f + 1.4f
            Matrix.perspectiveM(projMatrix, 0, 62f, aspectRatio, 0.2f, 320f)
            Matrix.setLookAtM(viewMatrix, 0, camX, 2.25f, camZ, p.x, 0.95f, p.z - 2.5f, 0f, 1f, 0f)
            chaseCamX = camX; chaseCamY = 2.25f; chaseCamZ = camZ
            return
        }

        val speedNorm = (p.speedMps / EvPhysicsEngine.MAX_SPEED_BOOST_MPS).coerceIn(0f, 1f)
        val fwdX = -sin(p.headingRad)
        val fwdZ = -cos(p.headingRad)
        val rightX = cos(p.headingRad)
        val rightZ = -sin(p.headingRad)

        if (settings.cameraMode == CameraMode.THIRD_PERSON) {
            // Dynamic FOV scaling with speed (62 deg -> 78 deg)
            val targetFov = 62f + speedNorm * 16f
            currentFov += (targetFov - currentFov) * (dt * 6f).coerceAtMost(1f)
            Matrix.perspectiveM(projMatrix, 0, currentFov, aspectRatio, 0.2f, 320f)

            val followDist = 4.6f + speedNorm * 0.9f
            val targetCamX = p.x - fwdX * followDist
            val targetCamY = 2.35f + speedNorm * 0.25f
            val targetCamZ = p.z - fwdZ * followDist

            // Smooth spring-follow damping
            val blend = (dt * 9.5f).coerceAtMost(1f)
            chaseCamX += (targetCamX - chaseCamX) * blend
            chaseCamY += (targetCamY - chaseCamY) * blend
            chaseCamZ += (targetCamZ - chaseCamZ) * blend

            val lookX = p.x + fwdX * 14f
            val lookY = 1.05f
            val lookZ = p.z + fwdZ * 14f
            val rollRad = Math.toRadians((p.leanAngleDeg * 0.14).toDouble()).toFloat()
            val upX = sin(rollRad) * rightX
            val upZ = sin(rollRad) * rightZ
            Matrix.setLookAtM(viewMatrix, 0, chaseCamX, chaseCamY, chaseCamZ, lookX, lookY, lookZ, upX, cos(rollRad), upZ)
        } else {
            // First-Person Helmet / Handlebar View with lean roll & accel/brake pitch feedback
            val targetFov = 68f + speedNorm * 12f
            currentFov += (targetFov - currentFov) * (dt * 6f).coerceAtMost(1f)
            Matrix.perspectiveM(projMatrix, 0, currentFov, aspectRatio, 0.15f, 320f)

            val leanRad = Math.toRadians((p.leanAngleDeg * 0.55).toDouble()).toFloat()
            val eyeOffsetLat = sin(leanRad) * 0.24f
            val eyeX = p.x + rightX * eyeOffsetLat
            val eyeY = 1.48f - absSin(leanRad) * 0.08f
            val eyeZ = p.z + rightZ * eyeOffsetLat

            val pitchOffset = p.pitchAngleDeg * 0.12f
            val lookX = eyeX + fwdX * 26f
            val lookY = eyeY - 0.85f + pitchOffset
            val lookZ = eyeZ + fwdZ * 26f

            val upX = sin(leanRad) * rightX
            val upZ = sin(leanRad) * rightZ
            Matrix.setLookAtM(viewMatrix, 0, eyeX, eyeY, eyeZ, lookX, lookY, lookZ, upX, cos(leanRad), upZ)
            chaseCamX = eyeX; chaseCamY = eyeY; chaseCamZ = eyeZ
        }
    }

    private fun renderHighwayWorld(lib: ProceduralMeshes.MeshLibrary) {
        // Road chunks
        for (i in 0 until GameWorldState.HIGHWAY_POOL_SIZE) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, 0f, 0f, world.highwayChunkZ[i])
            drawMesh(lib.highwayChunk, 1f, 1f, 1f, vpMatrix)
        }
        // Roadside props
        for (i in 0 until GameWorldState.PROP_POOL_SIZE) {
            val prop = world.highwayProps[i]
            drawSceneryProp(lib, prop)
        }
        // Traffic pool (active during gameplay)
        if (world.phase != GamePhase.MENU) {
            for (i in 0 until GameWorldState.TRAFFIC_POOL_SIZE) {
                val car = world.trafficPool[i]
                if (!car.active) continue
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, car.x, 0f, car.z)
                if (car.oncoming) {
                    Matrix.rotateM(modelMatrix, 0, 180f, 0f, 1f, 0f)
                }
                val mesh = when (car.variant) {
                    0 -> lib.sedanCar
                    1 -> lib.hatchCar
                    else -> lib.boxTruck
                }
                val tint = GameWorldState.CAR_COLORS[car.colorIndex]
                drawMesh(mesh, tint[0], tint[1], tint[2], vpMatrix)
            }
        }
    }

    private fun renderCircuitWorld(lib: ProceduralMeshes.MeshLibrary) {
        // Unified closed urban spline track ribbon
        Matrix.setIdentityM(modelMatrix, 0)
        drawMesh(lib.circuitTrack, 1f, 1f, 1f, vpMatrix)

        // Urban props framing the track
        for (i in 0 until GameWorldState.PROP_POOL_SIZE) {
            drawSceneryProp(lib, world.circuitProps[i])
        }

        // 12 Glowing Checkpoint Arches (next active gate highlighted in neon emerald)
        val spline = world.trackSpline
        for (c in 0 until TrackSpline.CHECKPOINT_COUNT) {
            val sIdx = spline.checkpointSampleIndices[c]
            val yawDeg = Math.toDegrees(spline.yawRad[sIdx].toDouble()).toFloat()
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, spline.posX[sIdx], 0f, spline.posZ[sIdx])
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            val archMesh = if (c == world.nextCheckpointIdx) lib.checkpointArchActive else lib.checkpointArch
            drawMesh(archMesh, 1f, 1f, 1f, vpMatrix)
        }
    }

    private fun drawSceneryProp(lib: ProceduralMeshes.MeshLibrary, prop: GameWorldState.SceneryProp) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, prop.x, 0f, prop.z)
        if (prop.yawDeg != 0f) {
            Matrix.rotateM(modelMatrix, 0, prop.yawDeg, 0f, 1f, 0f)
        }
        if (prop.scale != 1f) {
            Matrix.scaleM(modelMatrix, 0, prop.scale, prop.scale, prop.scale)
        }
        val mesh = when (prop.kind) {
            0 -> lib.treeProp
            1 -> lib.streetLampProp
            else -> lib.skylineTowerProp
        }
        drawMesh(mesh, 1f, 1f, 1f, vpMatrix)
    }

    private fun renderThirdPersonScooter(lib: ProceduralMeshes.MeshLibrary) {
        val p = world.physics
        val headingDeg = Math.toDegrees(p.headingRad.toDouble()).toFloat()
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, p.x, 0f, p.z)
        Matrix.rotateM(modelMatrix, 0, headingDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, -p.leanAngleDeg, 0f, 0f, 1f)
        Matrix.rotateM(modelMatrix, 0, p.pitchAngleDeg, 1f, 0f, 0f)
        drawMesh(lib.scooterThirdPerson, 1f, 1f, 1f, vpMatrix)
    }

    /** Renders procedural front cowl & rotating handlebars in camera-local depth space. */
    private fun renderFirstPersonCockpit(lib: ProceduralMeshes.MeshLibrary) {
        val p = world.physics
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
        Matrix.setLookAtM(cockpitViewMatrix, 0, 0f, 0f, 0f, 0f, -0.06f, -1f, 0f, 1f, 0f)
        Matrix.multiplyMM(cockpitVpMatrix, 0, cockpitProjMatrix, 0, cockpitViewMatrix, 0)

        // Subtle cockpit vibration & pitch dive
        val pitchTilt = p.pitchAngleDeg * 1.15f
        val leanSway = -p.leanAngleDeg * 0.28f

        // Front cowl fairing
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.rotateM(modelMatrix, 0, leanSway, 0f, 0f, 1f)
        Matrix.rotateM(modelMatrix, 0, pitchTilt, 1f, 0f, 0f)
        drawMesh(lib.cockpitCowl, 1f, 1f, 1f, cockpitVpMatrix)

        // Steering handlebar + MoveOS binnacle + mirrors
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.rotateM(modelMatrix, 0, leanSway, 0f, 0f, 1f)
        Matrix.rotateM(modelMatrix, 0, pitchTilt, 1f, 0f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, 0f, -0.74f)
        Matrix.rotateM(modelMatrix, 0, -p.handlebarSteerDeg * 0.85f, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, 0f, 0.74f)
        drawMesh(lib.cockpitHandlebar, 1f, 1f, 1f, cockpitVpMatrix)
    }

    private fun drawMesh(mesh: FlatMesh, rTint: Float, gTint: Float, bTint: Float, activeVp: FloatArray) {
        Matrix.multiplyMM(mvpMatrix, 0, activeVp, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvpMatrixHandle, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelMatrixHandle, 1, false, modelMatrix, 0)
        GLES20.glUniform3f(uColorTintHandle, rTint, gTint, bTint)

        val buf = mesh.buffer
        buf.position(0)
        GLES20.glEnableVertexAttribArray(aPositionHandle)
        GLES20.glVertexAttribPointer(aPositionHandle, 3, GLES20.GL_FLOAT, false, FlatMesh.STRIDE_BYTES, buf)

        buf.position(3)
        GLES20.glEnableVertexAttribArray(aNormalHandle)
        GLES20.glVertexAttribPointer(aNormalHandle, 3, GLES20.GL_FLOAT, false, FlatMesh.STRIDE_BYTES, buf)

        buf.position(6)
        GLES20.glEnableVertexAttribArray(aColorHandle)
        GLES20.glVertexAttribPointer(aColorHandle, 3, GLES20.GL_FLOAT, false, FlatMesh.STRIDE_BYTES, buf)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.vertexCount)
    }

    private fun createShaderProgram(vSrc: String, fSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }

    private fun absSin(rad: Float): Float {
        val s = sin(rad)
        return if (s < 0f) -s else s
    }
}
