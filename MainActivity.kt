package com.example.minor_industry_project

import android.app.Activity
import android.content.Context // Make sure this is imported
import android.content.Intent
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
// We no longer need java.io.File for this version
// import java.io.File

/**
 * This is the main "Empty Activity" for our Android TV app.
 * It sets up the GLSurfaceView and handles D-Pad input.
 */
class MainActivity : FragmentActivity() {

    private lateinit var gLView: GLSurfaceView
    private lateinit var mRenderer: MyGLRenderer

    // Launcher for the file picker (which we'll use in the future)
    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data: Intent? = result.data
            data?.data?.also { uri ->
                Log.i("MainActivity", "File selected: $uri")
                // This is not used in our current workaround
                // mRenderer.loadModel(uri)
                // gLView.requestRender()
            }
        }
    }

    public override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        gLView = findViewById(R.id.glSurfaceView)

        // Pass the activity context (this) to the renderer
        // The context is needed to open the "assets" folder
        mRenderer = MyGLRenderer(this)

        gLView.setEGLContextClientVersion(2)
        gLView.setRenderer(mRenderer)

        // Set render mode to only draw when requested
        // This is more efficient
        gLView.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY

        // Force the GLSurfaceView to be focusable
        gLView.isFocusable = true
        gLView.isFocusableInTouchMode = true
        gLView.requestFocus()

        // *** THIS IS THE CHANGE: ***
        // Updated the toast message to include new zoom controls
        Toast.makeText(this, "Up/Down: Zoom. Left/Right: Rotate. Select: Load.", Toast.LENGTH_LONG).show()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {

            // *** THIS IS THE CHANGE: ***
            // D-Pad Up/Down now controls ZOOM
            KeyEvent.KEYCODE_DPAD_UP -> {
                mRenderer.mZoom += 0.25f // Move camera closer
                gLView.requestRender() // Request a redraw
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                mRenderer.mZoom -= 0.25f // Move camera further away
                gLView.requestRender()
                return true
            }

            // D-Pad Left/Right now controls ROTATION
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                mRenderer.mAngleY -= 5.0f // Rotate left
                gLView.requestRender()
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                mRenderer.mAngleY += 5.0f // Rotate right
                gLView.requestRender()
                return true
            }

            // The Plus and Minus keys are no longer used
            // as they were not working on your emulator.

            // Check for both D-Pad Center AND the keyboard Enter key
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                // Load the file from the assets folder
                loadModelFromAssets()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    /**
     * This function now tells the renderer to load "cube.stl"
     * from the app's internal assets folder.
     */
    private fun loadModelFromAssets() {
        try {
            Log.i("MainActivity", "Loading asset: cube.stl")
            Toast.makeText(this, "Loading cube.stl...", Toast.LENGTH_SHORT).show()

            // We use queueEvent to run the model loading on the
            // dedicated GLThread, not the main UI thread.
            gLView.queueEvent {
                mRenderer.loadModelFromAsset("cube.stl")
                // We also request the render from this thread
                gLView.requestRender()
            }

        } catch (e: Exception) {
            Log.e("MainActivity", "Error loading asset", e)
            Toast.makeText(this, "Error: Could not load cube.stl from assets.", Toast.LENGTH_LONG).show()
        }
    }
}