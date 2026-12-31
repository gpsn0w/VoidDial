package com.gpsn0w.voiddial.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import java.io.File

/**
 * "Intruder photo" (optional, off by default): when someone enters the fake PIN or a wrong one,
 * the front camera takes one picture. It's sealed with the vault's public key at once, so it can be
 * written while locked and only the owner can open it after unlocking. Nothing leaves the phone.
 *
 * Android 12+ shows its green camera dot while the camera is on; an app can't (and shouldn't) hide it.
 */
object Intruder {
    private const val TAG = "VDIntruder"
    @Volatile private var busy = false

    fun dir(ctx: Context) = File(File(ctx.filesDir, "v"), "shots").apply { mkdirs() }

    fun allowed(ctx: Context) = androidx.core.content.ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Takes one front-camera photo and stores it sealed, named by [time] (the log entry's time). */
    @SuppressLint("MissingPermission")
    fun snap(ctx: Context, time: Long) {
        val app = ctx.applicationContext
        if (!Prefs(app).intruderPhoto || !allowed(app) || busy) return
        val pub = Vault(app).publicKey() ?: return
        busy = true
        val thread = HandlerThread("vd-intruder").apply { start() }
        val h = Handler(thread.looper)
        var device: CameraDevice? = null
        var reader: ImageReader? = null
        fun done() {
            runCatching { device?.close() }; runCatching { reader?.close() }
            thread.quitSafely(); busy = false
        }
        h.postDelayed({ if (busy) { Log.i(TAG, "timeout"); done() } }, 8000)
        runCatching {
            val cm = app.getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            } ?: run { done(); return }
            val ch = cm.getCameraCharacteristics(id)
            val sizes = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(ImageFormat.JPEG).orEmpty()
            // About 1-2 MP is plenty to recognise a face and keeps the sealed file small.
            val size = sizes.filter { it.width * it.height <= 2_200_000 }.maxByOrNull { it.width * it.height } ?: sizes.firstOrNull() ?: Size(640, 480)
            val rotation = ch.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 270
            val r = ImageReader.newInstance(size.width, size.height, ImageFormat.JPEG, 2).also { reader = it }
            var taken = false
            r.setOnImageAvailableListener({ ir ->
                val img = runCatching { ir.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                if (taken) { img.close(); return@setOnImageAvailableListener }
                taken = true
                val buf = img.planes[0].buffer; val bytes = ByteArray(buf.remaining()).also { buf.get(it) }; img.close()
                runCatching {
                    // rotation travels with the photo so it can be shown upright
                    val payload = java.nio.ByteBuffer.allocate(4 + bytes.size).putInt(rotation).put(bytes).array()
                    File(dir(app), "$time.vds").writeBytes(Crypto.seal(pub, payload))
                    bytes.fill(0); payload.fill(0)
                    Log.i(TAG, "saved")
                }.onFailure { Log.w(TAG, "save", it) }
                done()
            }, h)
            cm.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(cam: CameraDevice) {
                    device = cam
                    @Suppress("DEPRECATION")
                    cam.createCaptureSession(listOf(r.surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(s: CameraCaptureSession) {
                            runCatching {
                                // A few frames first, so exposure settles; then the picture.
                                val warm = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                    addTarget(r.surface); set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                                }
                                val still = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                    addTarget(r.surface); set(CaptureRequest.JPEG_QUALITY, 85.toByte())
                                    set(CaptureRequest.JPEG_ORIENTATION, rotation)
                                }.build()
                                // Preview frames land in the reader too but are skipped until the still one.
                                taken = true
                                s.setRepeatingRequest(warm.build(), null, h)
                                h.postDelayed({
                                    runCatching { s.stopRepeating(); taken = false; s.capture(still, null, h) }.onFailure { done() }
                                }, 900)
                            }.onFailure { Log.w(TAG, "capture", it); done() }
                        }
                        override fun onConfigureFailed(s: CameraCaptureSession) { done() }
                    }, h)
                }
                override fun onDisconnected(cam: CameraDevice) { done() }
                override fun onError(cam: CameraDevice, e: Int) { Log.i(TAG, "camera error $e"); done() }
            }, h)
        }.onFailure { Log.w(TAG, "open", it); done() }
    }

    /** Photos (time → rotation+JPEG), only while unlocked. */
    fun list(ctx: Context): List<Long> =
        dir(ctx).listFiles()?.mapNotNull { it.name.removeSuffix(".vds").toLongOrNull() }?.sortedDescending() ?: emptyList()

    /** The photo for a log entry at [time] (taken within a few seconds of it). */
    fun near(ctx: Context, time: Long): Long? = list(ctx).firstOrNull { kotlin.math.abs(it - time) < 5000 }

    fun open(ctx: Context, time: Long): android.graphics.Bitmap? = runCatching {
        val priv = Session.privateKey ?: return null
        val plain = Crypto.open(priv, File(dir(ctx), "$time.vds").readBytes())
        val bb = java.nio.ByteBuffer.wrap(plain); bb.int
        val jpeg = ByteArray(bb.remaining()).also { bb.get(it) }
        // JPEG_ORIENTATION already rotated the picture; the front camera still mirrors nothing.
        android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).also { plain.fill(0); jpeg.fill(0) }
    }.getOrNull()

    fun deleteAll(ctx: Context) { dir(ctx).listFiles()?.forEach { f -> runCatching { f.writeBytes(ByteArray(f.length().toInt())); f.delete() } } }
}
