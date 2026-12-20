package com.yulemokuai.game;

import android.content.Context;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.SystemClock;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public final class GateRenderer implements GLSurfaceView.Renderer {
    private static final int STRIDE_BYTES = 9 * 4;
    private static final float CLEAR_R = 0x9e / 255.0f;
    private static final float CLEAR_G = 0xdf / 255.0f;
    private static final float CLEAR_B = 0xff / 255.0f;

    private String shader(String name) {
        try (InputStream stream = ctx.getAssets().open(name)) {
            byte[] bytes = new byte[stream.available()];
            readFully(stream, bytes, 0, bytes.length);
            return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new IllegalStateException(name, error);
        }
    }

    public int width = 1;
    public int height = 1;

    private final Context ctx;
    private final GateWorld world;

    private int program;
    private int vboId;
    private int uMVPLoc;
    private int uModelLoc;
    private int uNormalMatLoc;
    private int uTintLoc;
    private int aPosLoc;
    private int aNormalLoc;
    private int aColorLoc;

    private int[] modelFirstVertex;
    private int[] modelVertexCount;
    private int modelCount;
    private ByteBuffer fleetVertexBuffer;
    private int totalVertices;

    private final float[] viewMatrix = new float[16];
    private final float[] projMatrix = new float[16];
    private final float[] vpMatrix = new float[16];
    private final float[] modelMatrix = new float[16];
    private final float[] mvpMatrix = new float[16];
    private final float[] normalMatrix = new float[9];
    private final float[] projVecIn = new float[4];
    private final float[] projVecOut = new float[4];

    private float projScaleY = 1.0f;
    private long lastFrameNanos;

    public GateRenderer(Context ctx, GateWorld world) {
        this.ctx = ctx;
        this.world = world;
        Matrix.setLookAtM(viewMatrix, 0,
                0.0f, 9.0f, 7.7f,
                0.0f, 0.0f, -7.88846f,
                0.0f, 1.0f, 0.0f);

    }

    private void loadFleetAsset() {
        try (InputStream raw = ctx.getAssets().open("fleet.bin");
             BufferedInputStream in = new BufferedInputStream(raw, 65536)) {
            byte[] header = new byte[4];
            readFully(in, header, 0, 4);
            int count = readIntLE(header, 0);
            if (count < 0) {
                count = 0;
            }
            modelCount = count;
            modelFirstVertex = new int[count];
            modelVertexCount = new int[count];

            byte[][] chunks = new byte[count][];
            int sumVertices = 0;
            for (int i = 0; i < count; i++) {
                readFully(in, header, 0, 4);
                int vCount = readIntLE(header, 0);
                if (vCount < 0) {
                    vCount = 0;
                }
                modelFirstVertex[i] = sumVertices;
                modelVertexCount[i] = vCount;
                sumVertices += vCount;
                int byteLen = vCount * STRIDE_BYTES;
                byte[] data = new byte[byteLen];
                if (byteLen > 0) {
                    readFully(in, data, 0, byteLen);
                }
                chunks[i] = data;
            }

            totalVertices = sumVertices;
            ByteBuffer buf = ByteBuffer.allocateDirect(Math.max(sumVertices * STRIDE_BYTES, 4));
            buf.order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < count; i++) {
                if (chunks[i].length > 0) {
                    buf.put(chunks[i]);
                }
            }
            buf.position(0);
            if (ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN) {
                int floatCount = sumVertices * 9;
                ByteBuffer nativeBuf = ByteBuffer.allocateDirect(Math.max(sumVertices * STRIDE_BYTES, 4));
                nativeBuf.order(ByteOrder.nativeOrder());
                for (int i = 0; i < floatCount; i++) {
                    nativeBuf.putFloat(buf.getFloat());
                }
                nativeBuf.position(0);
                fleetVertexBuffer = nativeBuf;
            } else {
                fleetVertexBuffer = buf;
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to load fleet.bin", e);
        }
    }

    private static void readFully(InputStream in, byte[] dst, int off, int len) throws IOException {
        int total = 0;
        while (total < len) {
            int r = in.read(dst, off + total, len - total);
            if (r < 0) {
                throw new IOException("Unexpected EOF in fleet.bin");
            }
            total += r;
        }
    }

    private static int readIntLE(byte[] b, int off) {
        return (b[off] & 0xFF)
                | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16)
                | ((b[off + 3] & 0xFF) << 24);
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glClearColor(CLEAR_R, CLEAR_G, CLEAR_B, 1.0f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthFunc(GLES20.GL_LEQUAL);
        GLES20.glDisable(GLES20.GL_CULL_FACE);

        int vs = compileShader(GLES20.GL_VERTEX_SHADER, shader("vertex.glsl"));
        int fs = compileShader(GLES20.GL_FRAGMENT_SHADER, shader("fragment.glsl"));
        program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, vs);
        GLES20.glAttachShader(program, fs);
        GLES20.glLinkProgram(program);
        int[] linkStatus = new int[1];
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0);
        if (linkStatus[0] == 0) {
            String log = GLES20.glGetProgramInfoLog(program);
            GLES20.glDeleteProgram(program);
            throw new RuntimeException("Shader link failed: " + log);
        }
        GLES20.glDeleteShader(vs);
        GLES20.glDeleteShader(fs);

        uMVPLoc = GLES20.glGetUniformLocation(program, "uMVP");
        uModelLoc = GLES20.glGetUniformLocation(program, "uModel");
        uNormalMatLoc = GLES20.glGetUniformLocation(program, "uNormalMat");
        uTintLoc = GLES20.glGetUniformLocation(program, "uTint");
        aPosLoc = GLES20.glGetAttribLocation(program, "aPos");
        aNormalLoc = GLES20.glGetAttribLocation(program, "aNormal");
        aColorLoc = GLES20.glGetAttribLocation(program, "aColor");

        loadFleetAsset();
        int[] bufs = new int[1];
        GLES20.glGenBuffers(1, bufs, 0);
        vboId = bufs[0];
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId);
        fleetVertexBuffer.position(0);
        GLES20.glBufferData(
                GLES20.GL_ARRAY_BUFFER,
                Math.max(totalVertices * STRIDE_BYTES, 4),
                fleetVertexBuffer,
                GLES20.GL_STATIC_DRAW);
        fleetVertexBuffer = null;

        GLES20.glUseProgram(program);
        GLES20.glEnableVertexAttribArray(aPosLoc);
        GLES20.glEnableVertexAttribArray(aNormalLoc);
        GLES20.glEnableVertexAttribArray(aColorLoc);
        bindVertexPointers();

        lastFrameNanos = SystemClock.elapsedRealtimeNanos();
    }

    private void bindVertexPointers() {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId);
        GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0);
        GLES20.glVertexAttribPointer(aNormalLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 12);
        GLES20.glVertexAttribPointer(aColorLoc, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 24);
    }

    private static int compileShader(int type, String src) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, src);
        GLES20.glCompileShader(shader);
        int[] status = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) {
            String log = GLES20.glGetShaderInfoLog(shader);
            GLES20.glDeleteShader(shader);
            throw new RuntimeException("Shader compile failed: " + log);
        }
        return shader;
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int w, int h) {
        width = Math.max(1, w);
        height = Math.max(1, h);
        GLES20.glViewport(0, 0, width, height);

        float aspect = (float) width / (float) height;
        float scale = aspect < 0.56f ? (0.56f / aspect) : 1.0f;
        float tanHalfFov = 0.57735f * Math.max(1.0f, scale);
        float near = 0.2f;
        float far = 95.0f;
        float top = near * tanHalfFov;
        float right = top * aspect;

        projScaleY = 1.0f / tanHalfFov;
        Matrix.frustumM(projMatrix, 0, -right, right, -top, top, near, far);
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0);
        lastFrameNanos = SystemClock.elapsedRealtimeNanos();
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = SystemClock.elapsedRealtimeNanos();
        float dtSeconds = (now - lastFrameNanos) * 1.0e-9f;
        lastFrameNanos = now;
        if (dtSeconds < 0.0f) {
            dtSeconds = 0.0f;
        } else if (dtSeconds > 0.05f) {
            dtSeconds = 0.05f;
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        GLES20.glUseProgram(program);
        bindVertexPointers();

        world.frame(this, dtSeconds);
    }

    public void draw(
            int model,
            float x, float y, float z,
            float sx, float sy, float sz,
            float rotationXrad, float rotationYrad,
            int tintRGB) {
        if (model < 0 || model >= modelCount) {
            return;
        }
        int count = modelVertexCount[model];
        if (count <= 0) {
            return;
        }

        float cy = (float) Math.cos(rotationYrad);
        float sySin = (float) Math.sin(rotationYrad);
        float cx = (float) Math.cos(rotationXrad);
        float sxSin = (float) Math.sin(rotationXrad);

        float r00 = cy;
        float r10 = 0.0f;
        float r20 = -sySin;

        float r01 = sySin * sxSin;
        float r11 = cx;
        float r21 = cy * sxSin;

        float r02 = sySin * cx;
        float r12 = -sxSin;
        float r22 = cy * cx;

        modelMatrix[0] = r00 * sx;
        modelMatrix[1] = r10 * sx;
        modelMatrix[2] = r20 * sx;
        modelMatrix[3] = 0.0f;

        modelMatrix[4] = r01 * sy;
        modelMatrix[5] = r11 * sy;
        modelMatrix[6] = r21 * sy;
        modelMatrix[7] = 0.0f;

        modelMatrix[8] = r02 * sz;
        modelMatrix[9] = r12 * sz;
        modelMatrix[10] = r22 * sz;
        modelMatrix[11] = 0.0f;

        modelMatrix[12] = x;
        modelMatrix[13] = y;
        modelMatrix[14] = z;
        modelMatrix[15] = 1.0f;

        float invSx = sx != 0.0f ? (1.0f / sx) : 0.0f;
        float invSy = sy != 0.0f ? (1.0f / sy) : 0.0f;
        float invSz = sz != 0.0f ? (1.0f / sz) : 0.0f;

        normalMatrix[0] = r00 * invSx;
        normalMatrix[1] = r10 * invSx;
        normalMatrix[2] = r20 * invSx;

        normalMatrix[3] = r01 * invSy;
        normalMatrix[4] = r11 * invSy;
        normalMatrix[5] = r21 * invSy;

        normalMatrix[6] = r02 * invSz;
        normalMatrix[7] = r12 * invSz;
        normalMatrix[8] = r22 * invSz;

        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0);

        GLES20.glUniformMatrix4fv(uMVPLoc, 1, false, mvpMatrix, 0);
        GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0);
        GLES20.glUniformMatrix3fv(uNormalMatLoc, 1, false, normalMatrix, 0);

        if (tintRGB == -1) {
            GLES20.glUniform4f(uTintLoc, 1.0f, 1.0f, 1.0f, 0.0f);
        } else {
            float tr = ((tintRGB >> 16) & 0xFF) / 255.0f;
            float tg = ((tintRGB >> 8) & 0xFF) / 255.0f;
            float tb = (tintRGB & 0xFF) / 255.0f;
            GLES20.glUniform4f(uTintLoc, tr, tg, tb, 1.0f);
        }

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, modelFirstVertex[model], count);
    }

    public void project(float x, float y, float z, float[] out) {
        projVecIn[0] = x;
        projVecIn[1] = y;
        projVecIn[2] = z;
        projVecIn[3] = 1.0f;
        Matrix.multiplyMV(projVecOut, 0, vpMatrix, 0, projVecIn, 0);
        float w = projVecOut[3];
        float safeW = Math.abs(w) < 1.0e-5f ? (w < 0.0f ? -1.0e-5f : 1.0e-5f) : w;
        float invW = 1.0f / safeW;
        float ndcX = projVecOut[0] * invW;
        float ndcY = projVecOut[1] * invW;

        out[0] = (ndcX * 0.5f + 0.5f) * width;
        out[1] = (0.5f - ndcY * 0.5f) * height;
        out[2] = w > 1.0e-5f ? (0.5f * height * projScaleY / w) : 0.0f;
    }
}
