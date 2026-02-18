package com.faceplugin.palmrecognition

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Size
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.faceplugin.palm.PalmEngine
import com.faceplugin.palm.PalmResult
import io.fotoapparat.Fotoapparat
import io.fotoapparat.parameter.Resolution
import io.fotoapparat.preview.Frame
import io.fotoapparat.preview.FrameProcessor
import io.fotoapparat.selector.back
import io.fotoapparat.selector.front
import io.fotoapparat.view.CameraView
import kotlin.random.Random

class CameraActivity : AppCompatActivity() {
  val PREVIEW_WIDTH = 720
  val PREVIEW_HEIGHT = 1280
  private val MIN_PALM_SCORE_THRESHOLD = 0.85f

  private lateinit var cameraView: CameraView
  private lateinit var faceView: FaceView
  private lateinit var switchButton: ImageButton
  private lateinit var enrollButton: Button
  private lateinit var fotoapparat: Fotoapparat
  private lateinit var context: Context

  private var recognized = false
  private var isFrontCamera = false
  private var currentMode = "VERIFY"

  // Flag to tell the background thread we want to capture the current frame
  @Volatile private var captureRequested = false

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContentView(R.layout.activity_camera)

    context = this
    cameraView = findViewById(R.id.preview)
    faceView = findViewById(R.id.faceView)
    switchButton = findViewById(R.id.btnSwitchCamera)
    enrollButton = findViewById(R.id.btnEnrollPalm)

    // Check which mode we are in (ENROLL or VERIFY)
    currentMode = intent.getStringExtra("MODE") ?: "VERIFY"

    if (currentMode == "ENROLL") {
      enrollButton.visibility = View.VISIBLE
    }

    enrollButton.setOnClickListener {
      captureRequested = true // Tell the frame processor to grab the next frame
    }

    switchButton.setOnClickListener { switchCamera() }

    setupFotoapparat()

    if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
      == PackageManager.PERMISSION_DENIED
    ) {
      ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 1)
    } else {
      fotoapparat.start()
    }
  }

  private fun setupFotoapparat() {
    fotoapparat = Fotoapparat.with(this)
      .into(cameraView)
      .lensPosition(if (isFrontCamera) front() else back())
      .frameProcessor(FaceFrameProcessor())
      .previewResolution { Resolution(PREVIEW_HEIGHT, PREVIEW_WIDTH) }
      .build()
  }

  private fun switchCamera() {
    fotoapparat.stop()
    isFrontCamera = !isFrontCamera
    setupFotoapparat()
    fotoapparat.start()
  }

  override fun onResume() {
    super.onResume()
    recognized = false
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
      if (::fotoapparat.isInitialized) fotoapparat.start()
    }
  }

  override fun onPause() {
    super.onPause()
    if (::fotoapparat.isInitialized) fotoapparat.stop()
    faceView.setFaceBoxes(null, null)
  }

  override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
    super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    if (requestCode == 1 && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
      setupFotoapparat()
      fotoapparat.start()
    }
  }

  inner class FaceFrameProcessor : FrameProcessor {

    override fun process(frame: Frame) {
      var cameraMode = 7 // Note: Depending on your engine, you may need to map this to 'isFrontCamera'
      val bitmap = PalmEngine.getInstance().yuv2Bitmap(frame.image, frame.size.width, frame.size.height, cameraMode)
      val palmBoxes: List<PalmResult> = PalmEngine.getInstance().FacepluginPalm_detect(bitmap)

      if (palmBoxes.isNotEmpty()) {
        val palmBox = palmBoxes[0]

        // --- ENROLLMENT MODE ---
        if (currentMode == "ENROLL") {
          // Send the score to FaceView to be drawn on screen
          val scoreText = "Score: %.2f".format(palmBox.score)

          runOnUiThread {
            faceView.setFrameSize(Size(bitmap.width, bitmap.height))
            faceView.setFaceBoxes(palmBoxes, scoreText)
          }

          if (captureRequested) {
            captureRequested = false // Reset flag immediately

            if (palmBox.score >= MIN_PALM_SCORE_THRESHOLD) {
              val templates = PalmEngine.getInstance().FacepluginPalm_extract(bitmap, palmBox)

              // Check if already enrolled
              val maxSimilarity = DBManager.personList.maxOfOrNull { person ->
                PalmEngine.getInstance().FacepluginPalm_similarity(templates, person.templates)
              } ?: 0f

              if (maxSimilarity >= 0.8f) {
                runOnUiThread { Toast.makeText(context, getString(R.string.duplicate_person), Toast.LENGTH_SHORT).show() }
              } else {
                val palmImage = Utils.cropFace(bitmap, palmBox)
                val dbManager = DBManager(context)
                dbManager.insertPerson("Palm - ${Random.nextInt(10000, 20000)}", palmImage, templates)

                runOnUiThread {
                  Toast.makeText(context, getString(R.string.person_enrolled), Toast.LENGTH_SHORT).show()
                  finish() // Close the camera and go back to the Main Menu
                }
              }
            } else {
              runOnUiThread {
                Toast.makeText(context, "Score too low! Hold steady.", Toast.LENGTH_SHORT).show()
              }
            }
          }
        }

        // --- VERIFICATION MODE ---
        else {
          val templates = PalmEngine.getInstance().FacepluginPalm_extract(bitmap, palmBox)
          var maxSimilarity = 0f
          var maxSimilarityPerson: Person? = null

          for (person in DBManager.personList) {
            val similarity = PalmEngine.getInstance().FacepluginPalm_similarity(templates, person.templates)
            if (similarity > maxSimilarity) {
              maxSimilarity = similarity
              maxSimilarityPerson = person
            }
          }

          if (maxSimilarity > 0.8f) {
            recognized = true
            val identifiedPerson = maxSimilarityPerson

            if (identifiedPerson != null) {
              runOnUiThread {
                faceView.setFrameSize(Size(bitmap.width, bitmap.height))
                faceView.setFaceBoxes(palmBoxes, identifiedPerson.name)
              }
            }
          } else {
            // Draw box with no name if unrecognised
            runOnUiThread {
              faceView.setFrameSize(Size(bitmap.width, bitmap.height))
              faceView.setFaceBoxes(palmBoxes, null)
            }
          }
        }
      } else {
        // No palms detected at all
        runOnUiThread {
          faceView.setFrameSize(Size(bitmap.width, bitmap.height))
          faceView.setFaceBoxes(null, null)
        }
      }
    }
  }
}