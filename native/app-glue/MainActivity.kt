package com.posesathi.app

import android.Manifest
import android.app.ActivityManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import java.io.File
import com.posesathi.camera.CameraXController
import com.posesathi.camera.bridge.CameraChannel
import io.flutter.embedding.android.FlutterFragmentActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

/** FlutterFragmentActivity because CameraX needs a LifecycleOwner. */
class MainActivity : FlutterFragmentActivity() {
    private var cameraChannel: CameraChannel? = null
    private var engineChannel: PoseEngineChannel? = null
    private var pendingPermission: MethodChannel.Result? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val camera = CameraXController(this)
        val cameras = CameraChannel(camera, this)
        cameraChannel = cameras
        flutterEngine.platformViewsController.registry
            .registerViewFactory("posesathi/camera_preview", cameras.previewFactory)
        val messenger = flutterEngine.dartExecutor.binaryMessenger
        engineChannel = PoseEngineChannel(this, messenger, camera, cameras)
        MethodChannel(messenger, "posesathi/permissions").setMethodCallHandler { call, result ->
            if (call.method == "request") requestCamera(result) else result.notImplemented()
        }
        MethodChannel(messenger, "posesathi/models").setMethodCallHandler { call, result ->
            if (call.method != "storageInfo") return@setMethodCallHandler result.notImplemented()
            val stat = StatFs(filesDir.absolutePath)
            val memory = ActivityManager.MemoryInfo()
            (getSystemService(ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
            val modelDirectory = File(filesDir, "posesathi/models")
            result.success(
                mapOf(
                    "availableBytes" to stat.availableBytes,
                    "totalRamBytes" to memory.totalMem,
                    "modelDirectory" to modelDirectory.absolutePath,
                ),
            )
        }
    }

    private fun requestCamera(result: MethodChannel.Result) {
        val wanted = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT < 29) wanted += Manifest.permission.WRITE_EXTERNAL_STORAGE
        val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) return result.success(true)
        if (pendingPermission != null) return result.error("BUSY", "Permission request already open", null)
        pendingPermission = result
        requestPermissions(missing.toTypedArray(), PERMISSION_REQUEST)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != PERMISSION_REQUEST) return
        pendingPermission?.success(checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
        pendingPermission = null
    }

    override fun cleanUpFlutterEngine(flutterEngine: FlutterEngine) {
        engineChannel?.dispose(); engineChannel = null
        cameraChannel?.dispose(); cameraChannel = null
        super.cleanUpFlutterEngine(flutterEngine)
    }

    private companion object { const val PERMISSION_REQUEST = 71 }
}
