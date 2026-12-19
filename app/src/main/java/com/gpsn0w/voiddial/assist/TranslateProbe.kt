package com.gpsn0w.voiddial.assist

import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/** Debug builds only (adb: am start -n com.gpsn0w.voiddial/.ui.MainActivity --ez vdprobe true): what the phone can do for call translation. */
object TranslateProbe {
    fun run(ctx: Context, download: Boolean = false) {
        val pr = object { fun finish() {} }
        Log.i("VDProbe", "caps: " + CallTranslator.describe(ctx))
        Log.i("VDProbe", "en>bg=${CallTranslator.state(ctx, "en", "bg")} bg>en=${CallTranslator.state(ctx, "bg", "en")}")
        Log.i("VDProbe", "onDeviceRecognition=" + (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)))
        var left = 5
        if (Build.VERSION.SDK_INT >= 33) runCatching {
            Log.i("VDProbe", "standardRecognition=" + SpeechRecognizer.isRecognitionAvailable(ctx))
            SpeechRecognizer.createSpeechRecognizer(ctx).checkRecognitionSupport(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bg-BG"), ctx.mainExecutor,
                object : RecognitionSupportCallback {
                    override fun onSupportResult(s: RecognitionSupport) { Log.i("VDProbe", "std bg online=${s.onlineLanguages.filter { it.startsWith("bg") }} supportedOnDevice=${s.supportedOnDeviceLanguages.filter { it.startsWith("bg") }} installed=${s.installedOnDeviceLanguages.size}") }
                    override fun onError(e: Int) { Log.i("VDProbe", "std bg error $e") }
                })
        }.onFailure { Log.i("VDProbe", "std fail $it") }
        fun one() { if (--left == 0) pr.finish() }
        fun texts() {
            Log.i("VDProbe", "mlkit en>bg=${MlTranslator.state("en", "bg")} bg>en=${MlTranslator.state("bg", "en")} err=${MlTranslator.lastError}")
            CallTranslator.translate(ctx, "en", "bg", "Hello, how are you today?") { Log.i("VDProbe", "en>bg: $it"); one() }
            CallTranslator.translate(ctx, "bg", "en", "Здравей, къде си сега?") { Log.i("VDProbe", "bg>en: $it"); one() }
        }
        MlTranslator.refresh {
            if (download) { Log.i("VDProbe", "mlkit downloading (Wi-Fi only)"); MlTranslator.download(listOf("en", "bg"), wifiOnly = true) { ok -> Log.i("VDProbe", "mlkit download ok=$ok"); texts() } }
            else texts()
        }
        if (Build.VERSION.SDK_INT >= 33) {
            val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            for (lang in listOf("en-US", "bg-BG")) {
                val it2 = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                runCatching {
                    r.checkRecognitionSupport(it2, ctx.mainExecutor, object : RecognitionSupportCallback {
                        override fun onSupportResult(s: RecognitionSupport) {
                            Log.i("VDProbe", "asr $lang installed=${s.installedOnDeviceLanguages.take(40)} pending=${s.pendingOnDeviceLanguages} supported=${s.supportedOnDeviceLanguages.filter { it.startsWith("bg") || it.startsWith("en") }}"); one()
                        }
                        override fun onError(e: Int) { Log.i("VDProbe", "asr $lang error $e"); one() }
                    })
                }.onFailure { Log.i("VDProbe", "asr $lang fail $it"); one() }
            }
        } else { one(); one() }
    }
}
