package com.posesathi.vision

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.posesathi.vision.android.PoseDelegate
import com.posesathi.vision.android.VisionConfig
import com.posesathi.vision.core.Stats
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Back-to-back inference on person.jpg (engine throughput, excludes camera and UI).
 * Args: -e minutes 10 -e delegate CPU|GPU
 */
@RunWith(AndroidJUnit4::class)
class BenchmarkTest {
    @Test fun sustainedThroughput() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val args = InstrumentationRegistry.getArguments()
        val minutes = args.getString("minutes")?.toDouble() ?: 1.0
        val delegate = PoseDelegate.valueOf(args.getString("delegate") ?: "CPU")
        val root = context.getExternalFilesDir(null)!!
        val file = File(root, "person.jpg")
        assumeTrue("push a full-body photo to ${file.path}", file.exists())
        val bitmap = BitmapFactory.decodeFile(file.path)

        val battery0 = battery(context)
        val t0 = SystemClock.elapsedRealtime()
        EngineSession(context, VisionConfig(delegate = delegate)).use { session ->
            val first = session.run(bitmap)
            val initMs = SystemClock.elapsedRealtime() - t0
            val samples = mutableListOf<Double>()
            var errors = 0
            var detected = 0
            var peakPssKb = 0L
            var maxThermal = -1
            var nextProbe = 0L
            val start = SystemClock.elapsedRealtime()
            val cpu0 = Process.getElapsedCpuTime()
            while (SystemClock.elapsedRealtime() - start < minutes * 60_000) {
                val (result, error, ms) = session.run(bitmap)
                if (error != null) errors++ else samples += ms
                if (result?.landmarks?.size == 33) detected++
                if (SystemClock.elapsedRealtime() > nextProbe) {
                    nextProbe = SystemClock.elapsedRealtime() + 1000
                    peakPssKb = maxOf(peakPssKb, Debug.getPss())
                    if (Build.VERSION.SDK_INT >= 29) {
                        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                        maxThermal = maxOf(maxThermal, power.currentThermalStatus)
                    }
                }
            }
            val seconds = (SystemClock.elapsedRealtime() - start) / 1000.0
            val report = """
                device=${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, abi=${Build.SUPPORTED_ABIS.first()}
                requestedDelegate=$delegate gpuFellBackToCpu=${session.warning != null}, image=${bitmap.width}x${bitmap.height}, minutes=$minutes
                initPlusFirstInferenceMs=$initMs firstFrameError=${first.second?.code}
                fps=${samples.size / seconds} latency=${Stats.summarize(samples)}
                errors=$errors framesWithPose=$detected
                cpuCores=${(Process.getElapsedCpuTime() - cpu0) / 1000.0 / seconds} peakPssKb=$peakPssKb
                maxThermalStatus=$maxThermal (-1 = unavailable)
                batteryPercent=$battery0 -> ${battery(context)} (only meaningful when unplugged)
            """.trimIndent()
            File(root, "benchmark_$delegate.txt").writeText(report)
            Log.i("PoseBenchmark", report)
        }
    }

    private fun battery(context: Context): Int =
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
}
