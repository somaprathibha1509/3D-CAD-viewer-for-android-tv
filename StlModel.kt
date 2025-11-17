package com.example.minor_industry_project

import android.opengl.GLES20
import android.util.Log
import java.io.BufferedInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * A 3D model loaded from an STL file (Binary or ASCII).
 *
 * This class now auto-detects the format and parses accordingly.
 */
class StlModel(inputStream: InputStream) {

    // --- OpenGL Shader Code ---
    private val vertexShaderCode =
        "uniform mat4 uMVPMatrix;" +
                "attribute vec4 vPosition;" +
                "void main() {" +
                "  gl_Position = uMVPMatrix * vPosition;" +
                "}"

    private val fragmentShaderCode =
        "precision mediump float;" +
                "uniform vec4 uColor;" +
                "void main() {" +
                "  gl_FragColor = uColor;" +
                "}"

    // --- Class Properties ---
    internal var mProgram: Int = 0 // Changed from private to internal
    private var positionHandle: Int = 0
    private var colorHandle: Int = 0
    private lateinit var vertexBuffer: FloatBuffer
    private var vertexCount: Int = 0
    var isInitialized = false
        private set

    // *** THIS IS THE COLOR CHANGE: ***
    // Changed color from Green to a clean Light Grey
    private val color = floatArrayOf(0.9f, 0.9f, 0.9f, 1.0f) // Light Grey

    private val vertexStride = COORDS_PER_VERTEX * 4

    companion object {
        const val COORDS_PER_VERTEX = 3
    }

    /**
     * The init block now auto-detects the STL format.
     */
    init {
        try {
            Log.i("StlModel", "Starting to parse STL data...")
            // Use a BufferedInputStream so we can read the header and then reset
            val bis = BufferedInputStream(inputStream)
            bis.use { stream ->
                // Read the first 80 bytes to check for "solid"
                stream.mark(80) // Mark the start
                val header = ByteArray(80)
                stream.read(header)
                val headerString = String(header).trim()
                Log.i("StlModel", "STL Header: $headerString")

                // Reset the stream and call the correct parser
                stream.reset()
                if (headerString.startsWith("solid")) {
                    Log.i("StlModel", "Detected ASCII STL format.")
                    parseAscii(stream)
                } else {
                    Log.i("StlModel", "Detected BINARY STL format.")
                    parseBinary(stream)
                }
            }
        } catch (e: Exception) {
            Log.e("StlModel", "Error parsing STL file", e)
            isInitialized = false
        }
    }

    /**
     * Parses a BINARY STL file stream.
     */
    private fun parseBinary(stream: InputStream) {
        // Skip the 80-byte header
        stream.read(ByteArray(80))

        // Read the 4-byte triangle count
        val countBytes = ByteArray(4)
        stream.read(countBytes)
        val triangleCount = ByteBuffer.wrap(countBytes)
            .order(ByteOrder.LITTLE_ENDIAN)
            .int
        Log.i("StlModel", "Triangle count: $triangleCount")

        // Check for a bad triangle count, which can happen if an ASCII
        // file is misidentified as binary. 10 million triangles is a safe upper limit.
        if (triangleCount <= 0 || triangleCount > 10_000_000) {
            Log.e("StlModel", "Invalid binary triangle count: $triangleCount. Is this an ASCII STL file?")
            isInitialized = false
            return // Stop parsing
        }

        vertexCount = triangleCount * 3
        val totalFloats = triangleCount * 3 * 3 // 3 vertices/triangle, 3 coords/vertex
        val bufferSize = totalFloats * 4 // 4 bytes per float
        Log.i("StlModel", "Allocating $bufferSize bytes for $totalFloats floats.")

        // Allocate a direct buffer (native memory) for performance
        val vertexData = ByteBuffer.allocateDirect(bufferSize).run {
            order(ByteOrder.nativeOrder())
            asFloatBuffer()
        }

        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var minZ = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE
        var maxY = Float.MIN_VALUE
        var maxZ = Float.MIN_VALUE

        // Re-use a 50-byte buffer to read each triangle
        val triangleBuffer = ByteArray(50)
        // Re-use a ByteBuffer wrapper for performance
        val bb = ByteBuffer.wrap(triangleBuffer).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until triangleCount) {
            stream.read(triangleBuffer)
            bb.rewind() // Reset position to 0

            // We skip the normal vector (bytes 0-11)

            // Read Vertex 1 (bytes 12-23)
            val v1x = bb.getFloat(12)
            val v1y = bb.getFloat(16)
            val v1z = bb.getFloat(20)
            vertexData.put(v1x)
            vertexData.put(v1y)
            vertexData.put(v1z)

            // Read Vertex 2 (bytes 24-35)
            val v2x = bb.getFloat(24)
            val v2y = bb.getFloat(28)
            val v2z = bb.getFloat(32)
            vertexData.put(v2x)
            vertexData.put(v2y)
            vertexData.put(v2z)

            // Read Vertex 3 (bytes 36-47)
            val v3x = bb.getFloat(36)
            val v3y = bb.getFloat(40)
            val v3z = bb.getFloat(44)
            vertexData.put(v3x)
            vertexData.put(v3y)
            vertexData.put(v3z)

            // We skip the 2-byte attribute (bytes 48-49)

            // Update bounding box in one go
            minX = minOf(minX, v1x, v2x, v3x)
            minY = minOf(minY, v1y, v2y, v3y)
            minZ = minOf(minZ, v1z, v2z, v3z)
            maxX = maxOf(maxX, v1x, v2x, v3x)
            maxY = maxOf(maxY, v1y, v2y, v3y)
            maxZ = maxOf(maxZ, v1z, v2z, v3z)
        }

        normalizeAndStore(vertexData, minX, minY, minZ, maxX, maxY, maxZ)
    }

    /**
     * Parses an ASCII STL file stream.
     */
    private fun parseAscii(stream: InputStream) {
        val vertices = mutableListOf<Float>()
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var minZ = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE
        var maxY = Float.MIN_VALUE
        var maxZ = Float.MIN_VALUE

        // Use a reader to process the text line by line
        stream.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("vertex")) {
                    try {
                        val parts = trimmed.split(" ").filter { it.isNotEmpty() }
                        // parts[0] is "vertex", parts[1] is x, parts[2] is y, parts[3] is z
                        val x = parts[1].toFloat()
                        val y = parts[2].toFloat()
                        val z = parts[3].toFloat()

                        vertices.add(x)
                        vertices.add(y)
                        vertices.add(z)

                        // Update bounding box
                        minX = minOf(minX, x)
                        minY = minOf(minY, y)
                        minZ = minOf(minZ, z)
                        maxX = maxOf(maxX, x)
                        maxY = maxOf(maxY, y)
                        maxZ = maxOf(maxZ, z)
                    } catch (e: Exception) {
                        Log.w("StlModel", "Skipping malformed vertex line: $trimmed")
                    }
                }
            }
        }

        vertexCount = vertices.size / 3
        Log.i("StlModel", "ASCII parsing found $vertexCount vertices.")

        // Now that we have all the vertices, convert to a FloatBuffer
        val vertexData = ByteBuffer.allocateDirect(vertices.size * 4).run {
            order(ByteOrder.nativeOrder())
            asFloatBuffer().apply {
                // Use Kotlin's efficient toFloatArray()
                put(vertices.toFloatArray())
                position(0)
            }
        }

        normalizeAndStore(vertexData, minX, minY, minZ, maxX, maxY, maxZ)
    }

    /**
     * Helper function to normalize the model (center it and scale it to fit
     * in a 2x2x2 cube) and store it in the class's vertexBuffer.
     */
    private fun normalizeAndStore(
        vertexData: FloatBuffer,
        minX: Float, minY: Float, minZ: Float,
        maxX: Float, maxY: Float, maxZ: Float
    ) {
        // Calculate the center of the model
        val centerX = (minX + maxX) / 2
        val centerY = (minY + maxY) / 2
        val centerZ = (minZ + maxZ) / 2

        // Calculate the model's dimensions
        val modelWidth = maxX - minX
        val modelHeight = maxY - minY
        val modelDepth = maxZ - minZ

        // Find the largest dimension
        val maxDim = maxOf(modelWidth, modelHeight, modelDepth)

        // Calculate scale factor to make the largest dim 2 units long
        // (to fit in our -1 to +1 viewing box)
        val scale = 2.0f / maxDim

        Log.i("StlModel", "Center: ($centerX, $centerY, $centerZ)")
        Log.i("StlModel", "Max dimension: $maxDim, Scale factor: $scale")

        // Reset buffer position to start
        vertexData.position(0)
        // Loop through all vertices and apply normalization
        for (i in 0 until vertexData.capacity() / 3) {
            val index = i * 3
            val x = vertexData[index + 0]
            val y = vertexData[index + 1]
            val z = vertexData[index + 2]

            // Center the vertex (subtract center) and scale it
            vertexData.put(index + 0, (x - centerX) * scale)
            vertexData.put(index + 1, (y - centerY) * scale)
            vertexData.put(index + 2, (z - centerZ) * scale)
        }

        // Rewind the buffer so it's ready to be read from the beginning
        vertexData.position(0)
        // Store the normalized data in our class property
        vertexBuffer = vertexData

        Log.i("StlModel", "Parsing and normalization complete.")
        isInitialized = true
    }

    /**
     * Initializes all OpenGL-specific objects.
     * This MUST be called from the GLThread.
     */
    fun setupGL() {
        if (mProgram != 0) return // Already setup

        try {
            val vertexShader = MyGLRenderer.loadShader(GLES20.GL_VERTEX_SHADER, vertexShaderCode)
            val fragmentShader = MyGLRenderer.loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentShaderCode)

            mProgram = GLES20.glCreateProgram().apply {
                GLES20.glAttachShader(this, vertexShader)
                GLES20.glAttachShader(this, fragmentShader)
                GLES20.glLinkProgram(this)
            }
            Log.i("StlModel", "OpenGL setup complete.")
        } catch (e: Exception) {
            Log.e("StlModel", "Error setting up OpenGL for model", e)
        }
    }

    /**
     * Encapsulates the OpenGL ES instructions for drawing this shape.
     */
    fun draw(mvpMatrix: FloatArray) {
        // Don't draw if parsing failed or OpenGL isn't set up
        if (!isInitialized || mProgram == 0) {
            if (!isInitialized) Log.e("StlModel", "Draw called but model not initialized!")
            if (mProgram == 0) Log.e("StlModel", "Draw called but mProgram is 0!")
            return
        }

        // Add program to OpenGL ES environment
        GLES20.glUseProgram(mProgram)

        // get handle to vertex shader's vPosition member
        positionHandle = GLES20.glGetAttribLocation(mProgram, "vPosition").also {
            // Enable a handle to the triangle vertices
            GLES20.glEnableVertexAttribArray(it)

            // Prepare the triangle coordinate data
            GLES20.glVertexAttribPointer(
                it,
                COORDS_PER_VERTEX,
                GLES20.GL_FLOAT,
                false,
                vertexStride,
                vertexBuffer
            )
        }

        // get handle to fragment shader's uColor member
        colorHandle = GLES20.glGetUniformLocation(mProgram, "uColor").also {
            // Set color for drawing the triangle
            GLES20.glUniform4fv(it, 1, color, 0)
        }

        // get handle to shape's transformation matrix
        val mvpMatrixHandle = GLES20.glGetUniformLocation(mProgram, "uMVPMatrix")

        // Pass the projection and view transformation to the shader
        GLES20.glUniformMatrix4fv(mvpMatrixHandle, 1, false, mvpMatrix, 0)

        // Draw the triangles
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)

        // Disable vertex array
        GLES20.glDisableVertexAttribArray(positionHandle)
    }
}