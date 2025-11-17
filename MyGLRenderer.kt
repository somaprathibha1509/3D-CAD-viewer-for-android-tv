package com.example.minor_industry_project

import android.content.Context
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

import android.net.Uri
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import java.io.InputStream

/**
 * Provides drawing instructions for a GLSurfaceView object.
 * This class now takes a Context to load assets.
 */
class MyGLRenderer(private val context: Context) : GLSurfaceView.Renderer {

    // This will hold our loaded STL model
    @Volatile
    private var mModel: StlModel? = null

    // mMVPMatrix is an abbreviation for "Model View Projection Matrix"
    private val vPMatrix = FloatArray(16)
    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val rotationMatrix = FloatArray(16)

    // Public volatile variables for rotation angles
    @Volatile
    var mAngleX: Float = 0f

    @Volatile
    var mAngleY: Float = 0f

    // Public volatile variable for zoom
    @Volatile
    var mZoom: Float = -5f // Initial camera distance

    /**
     * Called once to set up the view's OpenGL ES environment.
     */
    override fun onSurfaceCreated(unused: GL10, config: EGLConfig) {
        // Set the background frame color to a dark grey
        GLES20.glClearColor(0.2f, 0.2f, 0.2f, 1.0f)

        // Enable depth testing for 3D
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)

        // We no longer initialize the triangle here
    }

    /**
     * Called for each redraw of the view.
     */
    override fun onDrawFrame(unused: GL10) {
        val scratch = FloatArray(16)

        // Redraw background color and clear depth buffer
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // Set the camera position (View matrix)
        // We now use mZoom instead of a hard-coded -5f
        Matrix.setLookAtM(viewMatrix, 0, 0f, 0f, mZoom, 0f, 0f, 0f, 0f, 1.0f, 0.0f)

        // Calculate the projection and view transformation
        Matrix.multiplyMM(vPMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

        // Create a rotation transformation for the model
        Matrix.setIdentityM(rotationMatrix, 0)
        Matrix.rotateM(rotationMatrix, 0, mAngleX, 1.0f, 0f, 0f)
        Matrix.rotateM(rotationMatrix, 0, mAngleY, 0f, 1.0f, 0f)

        // Combine the rotation matrix with the projection and camera view
        Matrix.multiplyMM(scratch, 0, vPMatrix, 0, rotationMatrix, 0)

        // Check if mModel has been loaded.
        // We use a local variable for thread safety.
        val modelToDraw = mModel
        if (modelToDraw != null) {
            // If the model exists but hasn't had its OpenGL objects
            // created, create them now (on the GL thread).
            if (modelToDraw.isInitialized && modelToDraw.mProgram == 0) {
                modelToDraw.setupGL()
            }
            // Draw the model
            modelToDraw.draw(scratch)
        } else {
            // No model loaded yet, we can skip drawing
        }
    }

    /**
     * Called if the geometry of the view changes.
     */
    override fun onSurfaceChanged(unused: GL10, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)

        val ratio: Float = width.toFloat() / height.toFloat()

        // this projection matrix is applied to object coordinates.
        // *** THIS IS THE FINAL FIX: ***
        // Change the "near" plane from 1f to 0.1f.
        // This lets the camera get much closer before the model gets "clipped".
        // The "far" plane is also extended to 10f.
        Matrix.frustumM(projectionMatrix, 0, -ratio, ratio, -1f, 1f, 0.1f, 10f)
    }

    /**
     * Loads a model from the app's internal "assets" folder.
     * This is called by MainActivity from the GL thread.
     */
    fun loadModelFromAsset(fileName: String) {
        Log.i("MyGLRenderer", "Loading model from asset: $fileName")
        try {
            // Open an InputStream to the asset
            val inputStream: InputStream = context.assets.open(fileName)

            // This now ONLY parses the file and stores the vertex data.
            // It does not touch OpenGL.
            val newModel = StlModel(inputStream)

            // Only assign the model if it was successfully initialized
            if (newModel.isInitialized) {
                mModel = newModel
                // Reset rotation angles
                mAngleX = 0f
                mAngleY = 0f
            } else {
                Log.e("MyGLRenderer", "Model parsing failed, not loading model.")
            }

        } catch (e: Exception) {
            Log.e("MyGLRenderer", "Error loading model from asset", e)
            mModel = null // Ensure we don't try to draw a broken model
        }
    }

    /**
     * This function is no longer used in our "asset" workaround,
     * but we keep it for future file-picker implementation.
     */
    fun loadModel(uri: Uri) {
        Log.i("MyGLRenderer", "Received model URI: $uri")
        // In the future, you could use this to load from a file picker:
        // val inputStream = context.contentResolver.openInputStream(uri)
        // if (inputStream != null) {
        //    val newModel = StlModel(inputStream)
        //    if (newModel.isInitialized) {
        //        mModel = newModel
        //        mAngleX = 0f
        //        mAngleY = 0f
        //    }
        // }
    }

    /**
     * This companion object holds static helper functions,
     * including the loadShader function needed by other classes.
     */
    companion object {
        /**
         * Utility method for compiling a shader.
         *
         * @param type - GLES20.GL_VERTEX_SHADER or GLES20.GL_FRAGMENT_SHADER
         * @param shaderCode - The GLSL code for the shader.
         * @return - An ID for the compiled shader.
         */
        fun loadShader(type: Int, shaderCode: String): Int {

            // create a vertex shader type (GLES20.GL_VERTEX_SHADER)
            // or a fragment shader type (GLES20.GL_FRAGMENT_SHADER)
            return GLES20.glCreateShader(type).also { shader ->

                // add the source code to the shader and compile it
                GLES20.glShaderSource(shader, shaderCode)
                GLES20.glCompileShader(shader)

                // Check for compile errors
                val compiled = IntArray(1)
                GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
                if (compiled[0] == 0) {
                    Log.e("MyGLRenderer", "Could not compile shader $type:")
                    Log.e("MyGLRenderer", GLES20.glGetShaderInfoLog(shader))
                    GLES20.glDeleteShader(shader)
                }
            }
        }
    }
}