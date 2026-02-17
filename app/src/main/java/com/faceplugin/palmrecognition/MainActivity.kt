package com.faceplugin.palmrecognition

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.faceplugin.palm.PalmEngine
import com.faceplugin.palm.PalmResult
import kotlin.random.Random

class MainActivity : AppCompatActivity() {

  private lateinit var dbManager: DBManager
  private lateinit var textWarning: TextView
  private lateinit var personAdapter: PersonAdapter

  // Modern replacement for the deprecated startActivityForResult
  private val pickImageLauncher = registerForActivityResult(
    ActivityResultContracts.StartActivityForResult()
  ) { result ->
    if (result.resultCode == Activity.RESULT_OK) {
      // Safely unwrap the intent data
      result.data?.data?.let { uri ->
        processSelectedImage(uri)
      }
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContentView(R.layout.activity_main)

    textWarning = findViewById(R.id.textWarning)
    dbManager = DBManager(this)

    // Consolidated redundant setup logic into their respective functions
    setupDB()
    setupViews()
    setupFaceSDK()
  }

  private fun setupViews() {
    findViewById<Button>(R.id.btnVerify).setOnClickListener {
      startActivity(Intent(this, CameraActivity::class.java))
    }

    findViewById<Button>(R.id.btnEnroll).setOnClickListener {
      val intent = Intent(Intent.ACTION_PICK).apply {
        type = "image/*"
      }
      pickImageLauncher.launch(
        Intent.createChooser(intent, getString(R.string.select_picture))
      )
    }
  }

  private fun setupDB() {
    dbManager.loadPerson()
    personAdapter = PersonAdapter(this, DBManager.personList)
    findViewById<ListView>(R.id.listPerson).adapter = personAdapter
  }

  private fun setupFaceSDK() {
    val palmEngine = PalmEngine.createInstance(this)

    val activateRes = palmEngine.FacepluginPalm_activate("YPYMY3xUHJbJBuNWEuNiLf53HsoCF0J4IDHiEJbBDNHYZDtICtfjO0DCEDpPCNHiCtbkYDfiEeqdzi+tziudzMJ0JMV6BOYjYC5pBtxpEo8ml2HQNN9ImIM=")
    if (activateRes < 0) {
      Toast.makeText(this, "Engine Activation Failed !", Toast.LENGTH_SHORT).show()
    }

    val initRes = palmEngine.FacepluginPalm_init()
    if (initRes < 0) {
      Toast.makeText(this, "Engine Init Failed !", Toast.LENGTH_SHORT).show()
    }
  }

  private fun processSelectedImage(uri: Uri) {
    try {
      val bitmap: Bitmap = Utils.getCorrectlyOrientedImage(this, uri)
      val palmEngine = PalmEngine.getInstance()
      val palmResults: List<PalmResult> = palmEngine.FacepluginPalm_detect(bitmap)

      when {
        palmResults.isEmpty() -> {
          Toast.makeText(this, getString(R.string.no_face_detected), Toast.LENGTH_SHORT).show()
        }
        palmResults.size > 1 -> {
          Toast.makeText(this, getString(R.string.multiple_face_detected), Toast.LENGTH_SHORT).show()
        }
        else -> {
          val targetPalm = palmResults.first()
          // Kept the Utils.cropFace naming as it likely matches your Utils class,
          // though locally changed variable names to reflect Palm data instead of Face data
          val palmImage = Utils.cropFace(bitmap, targetPalm)
          val templates = palmEngine.FacepluginPalm_extract(bitmap, targetPalm)

          // Idiomatic Kotlin to find the maximum similarity without manual loops
          val maxSimilarity = DBManager.personList.maxOfOrNull { person ->
            palmEngine.FacepluginPalm_similarity(templates, person.templates)
          } ?: 0f

          val matchThreshold = 0.8f
          if (maxSimilarity >= matchThreshold) {
            Toast.makeText(this, getString(R.string.duplicate_person), Toast.LENGTH_SHORT).show()
          } else {
            dbManager.insertPerson(
              "Palm - ${Random.nextInt(10000, 20000)}",
              palmImage,
              templates
            )
            personAdapter.notifyDataSetChanged()
            Toast.makeText(this, getString(R.string.person_enrolled), Toast.LENGTH_SHORT).show()
          }
        }
      }
    } catch (e: Exception) {
      Log.e("MainActivity", "Error processing image", e)
      Toast.makeText(this, "An error occurred while processing the image.", Toast.LENGTH_SHORT).show()
    }
  }
}