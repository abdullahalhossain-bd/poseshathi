package com.posesathi.camera

import android.Manifest
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.camera.view.PreviewView
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Needs a real device (or an emulator with cameras). Keep the screen on and unlocked. */
class CameraDeviceTest {
    @get:Rule(order = 0) val permission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA)
    @get:Rule(order = 1) val activity = ActivityScenarioRule(ComponentActivity::class.java)

    private lateinit var camera: CameraXController
    private lateinit var view: PreviewView

    private fun main(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
    private fun ready() = runBlocking { withTimeout(10_000) { camera.awaitReady() } }
    private fun start() {
        activity.scenario.onActivity { camera.bind(it, view) }
        ready()
    }

    @Before fun setUp() {
        activity.scenario.onActivity {
            view = PreviewView(it)
            it.setContentView(view)
            camera = CameraXController(it)
        }
    }

    @After fun tearDown() = main { camera.clearCaptures(); camera.release() }

    @Test fun framesAreDeliveredAndMeasured() {
        val consumer = FakeFrameConsumer()
        main { consumer.attach(camera) }
        val begin = System.nanoTime()
        start()
        Log.i("CameraBench", "initMs=${(System.nanoTime() - begin) / 1_000_000}")
        Thread.sleep(10_000)
        Log.i("CameraBench", consumer.report().toString())
        assertTrue(consumer.deliveredCount > 0)
    }

    @Test fun burstReturnsRealFiles() {
        start()
        val begin = System.nanoTime()
        val uris = runBlocking { camera.captureBurst(3) }
        Log.i("CameraBench", "burst3Ms=${(System.nanoTime() - begin) / 1_000_000}")
        assertEquals(3, uris.size)
        uris.forEach { assertTrue(java.io.File(it.path!!).length() > 0) }
    }

    @Test fun survivesRepeatedStartStopAndLensSwitch() {
        repeat(10) { i ->
            start()
            main { camera.switchLens(if (i % 2 == 0) Lens.FRONT else Lens.BACK) }
            ready()
            main { camera.stop() }
        }
    }

    @Test fun captureWhileStoppedFails() {
        val e = assertThrows(CameraException::class.java) { runBlocking { camera.captureBurst(1) } }
        assertEquals(CameraErrorCode.NOT_READY, e.code)
    }

    @Test fun outOfRangeExposureDoesNotCrash() {
        start()
        main { camera.setExposureCompensation(1000); camera.setExposureCompensation(-1000) }
    }
}
