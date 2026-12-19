package com.zesty.capture.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.zesty.capture.R
import com.zesty.capture.core.CaptureEngine
import com.zesty.capture.core.RootShell
import com.zesty.capture.databinding.ActivityMainBinding
import com.zesty.capture.service.CaptureService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: SessionAdapter
    private var service: CaptureService? = null
    private var bound = false

    private var targetPackage: String = ""
    private var targetUid: Int = -1
    private var capturing = false

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val exportDoc = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        val json = service?.store?.exportJson() ?: return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
            Toast.makeText(this, "Exported", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private val exportHar = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        val har = service?.store?.exportHar() ?: return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)?.use { it.write(har.toByteArray()) }
            Toast.makeText(this, "HAR exported", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = (binder as CaptureService.LocalBinder).getService()
            bound = true
            refreshList()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            bound = false
        }
    }

    private val refreshReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshList()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        adapter = SessionAdapter { session ->
            startActivity(
                Intent(this, DetailActivity::class.java)
                    .putExtra(DetailActivity.EXTRA_JSON, session.toJson().toString())
            )
        }
        binding.sessionList.layoutManager = LinearLayoutManager(this)
        binding.sessionList.adapter = adapter

        binding.btnSelectApp.setOnClickListener { showAppPicker() }
        binding.btnStartStop.setOnClickListener { toggleCapture() }
        binding.btnClear.setOnClickListener {
            service?.store?.clear()
            refreshList()
        }
        binding.btnExport.setOnClickListener { showExportMenu() }
        binding.btnModule.setOnClickListener { showModuleStatus() }

        checkRoot()
        // bind store service even when not capturing (for saved sessions)
        bindService(Intent(this, CaptureService::class.java), conn, Context.BIND_AUTO_CREATE)
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(
            refreshReceiver,
            android.content.IntentFilter("com.zesty.capture.SESSION"),
            RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(refreshReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        if (bound) unbindService(conn)
        super.onDestroy()
    }

    private fun checkRoot() {
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { RootShell.available() }
            binding.rootStatus.text = if (ok) getString(R.string.root_ok) else getString(R.string.root_required)
            binding.rootStatus.setTextColor(
                ContextCompat.getColor(this@MainActivity, if (ok) R.color.ok else R.color.danger)
            )
        }
    }

    private fun showAppPicker() {
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val pm = packageManager
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
                    .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }
            }
            val labels = mutableListOf(getString(R.string.all_apps))
            val packages = mutableListOf("" to -1)
            apps.forEach { ai ->
                labels += "${packageManager.getApplicationLabel(ai)} (${ai.packageName})"
                packages += ai.packageName to ai.uid
            }
            AlertDialog.Builder(this@MainActivity)
                .setTitle("Select target")
                .setItems(labels.toTypedArray()) { _, which ->
                    val (pkg, uid) = packages[which]
                    targetPackage = pkg
                    targetUid = uid
                    binding.targetLabel.text = labels[which]
                }
                .show()
        }
    }

    private fun toggleCapture() {
        if (capturing) {
            stopCapture()
        } else {
            startCapture()
        }
    }

    private fun startCapture() {
        lifecycleScope.launch {
            val root = withContext(Dispatchers.IO) { RootShell.available() }
            if (!root) {
                Toast.makeText(this@MainActivity, "Grant root / install Magisk", Toast.LENGTH_LONG).show()
                return@launch
            }
            val intent = Intent(this@MainActivity, CaptureService::class.java)
                .putExtra(CaptureService.EXTRA_PACKAGE, targetPackage)
                .putExtra(CaptureService.EXTRA_UID, targetUid)
            ContextCompat.startForegroundService(this@MainActivity, intent)
            capturing = true
            binding.btnStartStop.text = getString(R.string.stop_capture)
            binding.btnStartStop.backgroundTintList =
                ContextCompat.getColorStateList(this@MainActivity, R.color.danger)
            Toast.makeText(this@MainActivity, "Capture started", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopCapture() {
        val stop = Intent(this, CaptureService::class.java).setAction(CaptureService.ACTION_STOP)
        startService(stop)
        CaptureEngine.stop()
        capturing = false
        binding.btnStartStop.text = getString(R.string.start_capture)
        binding.btnStartStop.backgroundTintList =
            ContextCompat.getColorStateList(this, R.color.accent)
        Toast.makeText(this, "Capture stopped", Toast.LENGTH_SHORT).show()
    }

    private fun refreshList() {
        val list = service?.store?.all() ?: emptyList()
        adapter.submit(list)
        binding.sessionCount.text = list.size.toString()
        binding.emptyHint.visibility =
            if (list.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }

    private fun showExportMenu() {
        AlertDialog.Builder(this)
            .setTitle("Export")
            .setItems(arrayOf("JSON (full)", "HAR 1.2")) { _, which ->
                when (which) {
                    0 -> exportDoc.launch("zesty_capture_${System.currentTimeMillis()}.json")
                    1 -> exportHar.launch("zesty_capture_${System.currentTimeMillis()}.har")
                }
            }
            .show()
    }

    private fun showModuleStatus() {
        lifecycleScope.launch {
            val installed = withContext(Dispatchers.IO) { CaptureEngine.moduleInstalled() }
            val root = withContext(Dispatchers.IO) { RootShell.available() }
            AlertDialog.Builder(this@MainActivity)
                .setTitle("Module / Root")
                .setMessage(
                    buildString {
                        appendLine("Root: ${if (root) "YES" else "NO"}")
                        appendLine("Magisk module zesty_capture: ${if (installed) "INSTALLED" else "NOT FOUND"}")
                        appendLine()
                        appendLine("Install: flash module/zesty_capture_module.zip in Magisk")
                        appendLine("Then reboot. Proxy binary lands in /system/bin/zesty_proxy")
                    }
                )
                .setPositiveButton("OK", null)
                .show()
        }
    }
}
