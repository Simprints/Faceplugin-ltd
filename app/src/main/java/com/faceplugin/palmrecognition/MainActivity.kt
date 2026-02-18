package com.faceplugin.palmrecognition

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.faceplugin.palm.PalmEngine

class MainActivity : AppCompatActivity() {

  private lateinit var dbManager: DBManager
  private lateinit var textWarning: TextView
  private lateinit var personAdapter: PersonAdapter

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContentView(R.layout.activity_main)

    textWarning = findViewById(R.id.textWarning)
    dbManager = DBManager(this)

    setupDB()
    setupViews()
    setupFaceSDK()
  }

  override fun onResume() {
    super.onResume()
    // Refresh the list whenever we return from the CameraActivity
    // in case a new palm was enrolled
    dbManager.loadPerson()
    personAdapter.notifyDataSetChanged()
  }

  private fun setupViews() {
    // Launch Camera in VERIFY mode
    findViewById<Button>(R.id.btnVerify).setOnClickListener {
      val intent = Intent(this, CameraActivity::class.java).apply {
        putExtra("MODE", "VERIFY")
      }
      startActivity(intent)
    }

    // Launch Camera in ENROLL mode
    findViewById<Button>(R.id.btnEnroll).setOnClickListener {
      val intent = Intent(this, CameraActivity::class.java).apply {
        putExtra("MODE", "ENROLL")
      }
      startActivity(intent)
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
}