package com.krishna.autocallagent
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.media.AudioManager
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var numbers: EditText
    private lateinit var message: EditText
    private lateinit var consent: CheckBox
    private lateinit var status: TextView
    private lateinit var start: Button
    private lateinit var stop: Button
    private lateinit var tts: TextToSpeech
    private lateinit var tm: TelephonyManager
    private val handler = Handler(Looper.getMainLooper())
    private val queue = mutableListOf<String>()
    private var index = 0
    private var retries = 0
    private var running = false
    private var inCall = false
    private var ttsReady = false
    private var offHookAt = 0L
    private var current = ""

    private val speech = Runnable {
        if (running && inCall && ttsReady) {
            val audio = getSystemService(AUDIO_SERVICE) as AudioManager
            audio.mode = AudioManager.MODE_IN_CALL
            audio.isSpeakerphoneOn = true
            tts.speak(message.text.toString().trim(), TextToSpeech.QUEUE_FLUSH, null, "call-$index")
            setStatus("TTS message playing: $current")
        }
    }

    private val listener = object : PhoneStateListener() {
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
            if (state == TelephonyManager.CALL_STATE_OFFHOOK && !inCall) {
                inCall = true
                offHookAt = System.currentTimeMillis()
                handler.postDelayed(speech, 10_000)
                setStatus("Call in progress: $current")
            } else if (state == TelephonyManager.CALL_STATE_IDLE && inCall) {
                inCall = false
                handler.removeCallbacks(speech)
                if (ttsReady) tts.stop()
                val duration = (System.currentTimeMillis() - offHookAt) / 1000
                if (running) {
                    if (duration < 25 && retries < 1) {
                        retries++
                        setStatus("No answer / short call; retrying once…")
                        handler.postDelayed({ dialCurrent() }, 2500)
                    } else {
                        retries = 0
                        index++
                        handler.postDelayed({ dialCurrent() }, 10_000)
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        tts = TextToSpeech(this, this)
        tm = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
        makeUi()
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE), 41)
        }
    }

    private fun makeUi() {
        val root = LinearLayout(this).apply { orientation = 1; setPadding(26, 24, 26, 24); setBackgroundColor(0xFFF5F7FB.toInt()) }
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = 1 }
        body.addView(TextView(this).apply { text = "Auto Call Agent App"; textSize = 27f; setTextColor(0xFF172554.toInt()) })
        body.addView(TextView(this).apply { text = "आपकी SIM • TTS • 10 सेकंड का अंतर"; textSize = 14f; setPadding(0, 6, 0, 18) })
        body.addView(TextView(this).apply { text = "नंबर (+91...); हर लाइन में एक नंबर" })
        numbers = EditText(this).apply { hint = "+919876543210\n+919812345678"; minLines = 5; gravity = Gravity.TOP }
        body.addView(numbers, LinearLayout.LayoutParams(-1, 240))
        body.addView(Button(this).apply {
            text = "Import CSV / TXT"
            setOnClickListener {
                val i = Intent(Intent.ACTION_GET_CONTENT).apply { type = "*/*"; addCategory(Intent.CATEGORY_OPENABLE) }
                startActivityForResult(i, 42)
            }
        })
        body.addView(TextView(this).apply { text = "TTS संदेश"; setPadding(0, 12, 0, 0) })
        message = EditText(this).apply { hint = "नमस्ते, यह एक जानकारी संबंधी कॉल है।"; minLines = 3; gravity = Gravity.TOP }
        body.addView(message, LinearLayout.LayoutParams(-1, 140))
        consent = CheckBox(this).apply { text = "सभी प्राप्तकर्ताओं ने कॉल की सहमति दी है।" }
        body.addView(consent)
        status = TextView(this).apply { text = "स्थिति: तैयार"; textSize = 15f; setPadding(0, 12, 0, 12) }
        body.addView(status)
        start = Button(this).apply { text = "Start automatic queue"; setOnClickListener { startQueue() } }
        body.addView(start)
        stop = Button(this).apply { text = "Stop"; isEnabled = false; setOnClickListener { stopQueue() } }
        body.addView(stop)
        body.addView(TextView(this).apply {
            text = "सीमा: Android सामान्य ऐप को cellular call में सीधे audio inject करने नहीं देता। TTS speakerphone/mic से पहुँचाने का प्रयास है, इसकी remote audio delivery की गारंटी नहीं। छोटी कॉल को unanswered मानकर अधिकतम एक retry होगा।"
            textSize = 12f; setPadding(0, 18, 0, 0)
        })
        scroll.addView(body); root.addView(scroll); setContentView(root)
    }

    override fun onInit(result: Int) {
        ttsReady = result == TextToSpeech.SUCCESS
        if (ttsReady) tts.language = Locale("hi", "IN")
        else setStatus("Hindi TTS engine उपलब्ध नहीं है।")
    }

    private fun startQueue() {
        if (!consent.isChecked) { setStatus("पहले recipient consent confirm करें।"); return }
        val list = numbers.text.toString().split(Regex("[\\s,;]+")).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (list.isEmpty() || list.any { !Regex("^\\+[1-9][0-9]{7,14}$").matches(it) }) {
            setStatus("नंबर +919876543210 जैसे international format में डालें।"); return
        }
        if (message.text.toString().trim().isEmpty()) { setStatus("TTS संदेश लिखें।"); return }
        if (!ttsReady) { setStatus("TTS अभी तैयार नहीं है।"); return }
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE), 41)
            setStatus("Permissions दें और फिर Start दबाएँ।"); return
        }
        queue.clear(); queue.addAll(list); index = 0; retries = 0; running = true
        start.isEnabled = false; stop.isEnabled = true
        tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
        setStatus("Queue started: " + queue.size + " numbers")
        dialCurrent()
    }

    private fun dialCurrent() {
        if (!running) return
        if (index >= queue.size) { stopQueue("सभी नंबर process हो गए।"); return }
        current = queue[index]
        inCall = false
        try {
            startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + current)))
            setStatus("Dialing " + (index + 1) + "/" + queue.size + ": " + current)
        } catch (e: Exception) {
            setStatus("Call start failed: " + e.message)
            retryOrNext()
        }
    }

    private fun retryOrNext() {
        if (retries < 1) { retries++; handler.postDelayed({ dialCurrent() }, 2500) }
        else { retries = 0; index++; handler.postDelayed({ dialCurrent() }, 10_000) }
    }

    private fun stopQueue(messageText: String = "Queue रोक दी गई।") {
        running = false
        handler.removeCallbacksAndMessages(null)
        if (::tm.isInitialized) tm.listen(listener, PhoneStateListener.LISTEN_NONE)
        if (::tts.isInitialized) tts.stop()
        if (::start.isInitialized) start.isEnabled = true
        if (::stop.isInitialized) stop.isEnabled = false
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        audio.isSpeakerphoneOn = false; audio.mode = AudioManager.MODE_NORMAL
        setStatus(messageText)
    }

    private fun setStatus(s: String) { if (::status.isInitialized) status.text = "स्थिति: " + s }

    @Deprecated("Deprecated")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 42 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    val extracted = reader.readLines().mapNotNull { line ->
                        Regex("\\+?[0-9]{8,15}").find(line)?.value?.let { if (it.startsWith("+")) it else "+$it" }
                    }.distinct().joinToString("\n")
                    numbers.setText(extracted); setStatus("फ़ाइल से नंबर import हुए।")
                }
            } catch (e: Exception) { setStatus("फ़ाइल पढ़ने में त्रुटि: " + e.message) }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == 41) setStatus(if (results.isNotEmpty() && results.all { it == PackageManager.PERMISSION_GRANTED }) "Permissions granted; Start दबाएँ।" else "CALL_PHONE और PHONE_STATE permissions जरूरी हैं।")
    }

    override fun onDestroy() {
        stopQueue("ऐप बंद।")
        if (::tts.isInitialized) tts.shutdown()
        super.onDestroy()
    }
}
