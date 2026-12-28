package pe.oro.ultralowvolume

import android.Manifest
import android.content.pm.PackageManager
import android.content.ComponentName
import android.content.Intent
import android.database.ContentObserver
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : AppCompatActivity() {

    private lateinit var audioManager: AudioManager

    private lateinit var tvDbValue: TextView
    private lateinit var tvStatusBadge: TextView
    private lateinit var tvBackendInfo: TextView
    private lateinit var tvWarning: TextView
    private lateinit var switchEnable: MaterialSwitch
    private lateinit var sliderAttenuation: Slider
    private lateinit var tvCustomVolValue: TextView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var sliderCustomVolume: Slider
    private lateinit var btnEnableCustomVolume: MaterialButton
    private lateinit var tvSystemVolValue: TextView
    private lateinit var sliderSystemVol: Slider
    private lateinit var btnSetMinSystem: MaterialButton
    private lateinit var btnTestTone: MaterialButton
    private lateinit var toggleMode: MaterialButtonToggleGroup

    private var isUpdatingUi = false
    private var selectedMode: EngineMode = EngineMode.DYNAMICS
    private var isPlayingTestTone = false

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            // Foreground service still functions even if notification is dismissed/denied
        }

    private val volumeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refreshSystemVolumeUi()
        }
    }

    private val serviceListener: (AttenuatorState) -> Unit = { state ->
        renderState(state)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        audioManager = getSystemService(AudioManager::class.java)

        bindViews()
        setupListeners()
        requestNotificationPermissionIfNeeded()
        refreshCustomVolumeUi()
    }

    override fun onStart() {
        super.onStart()
        AttenuatorService.addListener(this, serviceListener)
        contentResolver.registerContentObserver(
            Settings.System.CONTENT_URI,
            true,
            volumeObserver
        )
        refreshSystemVolumeUi()
    }

    override fun onResume() {
        super.onResume()
        if (::tvAccessibilityStatus.isInitialized) refreshCustomVolumeUi()
    }

    override fun onStop() {
        AttenuatorService.removeListener(serviceListener)
        contentResolver.unregisterContentObserver(volumeObserver)
        super.onStop()
    }

    private fun bindViews() {
        tvDbValue = findViewById(R.id.tvDbValue)
        tvStatusBadge = findViewById(R.id.tvStatusBadge)
        tvBackendInfo = findViewById(R.id.tvBackendInfo)
        tvWarning = findViewById(R.id.tvWarning)
        switchEnable = findViewById(R.id.switchEnable)
        sliderAttenuation = findViewById(R.id.sliderAttenuation)
        tvCustomVolValue = findViewById(R.id.tvCustomVolValue)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)
        sliderCustomVolume = findViewById(R.id.sliderCustomVolume)
        btnEnableCustomVolume = findViewById(R.id.btnEnableCustomVolume)
        tvSystemVolValue = findViewById(R.id.tvSystemVolValue)
        sliderSystemVol = findViewById(R.id.sliderSystemVol)
        btnSetMinSystem = findViewById(R.id.btnSetMinSystem)
        btnTestTone = findViewById(R.id.btnTestTone)
        toggleMode = findViewById(R.id.toggleMode)
    }

    private fun setupListeners() {
        switchEnable.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUi) return@setOnCheckedChangeListener
            pushConfig(enabled = isChecked, db = sliderAttenuation.value, mode = selectedMode)
        }

        sliderAttenuation.addOnChangeListener { _, value, fromUser ->
            tvDbValue.text = "-${value.roundToInt()} dB"
            if (fromUser) {
                if (!switchEnable.isChecked) {
                    isUpdatingUi = true
                    switchEnable.isChecked = true
                    isUpdatingUi = false
                }
                pushConfig(enabled = true, db = value, mode = selectedMode)
            }
        }

        findViewById<Chip>(R.id.chipNight).setOnClickListener { applyPreset(12f) }
        findViewById<Chip>(R.id.chipRoom).setOnClickListener { applyPreset(22f) }
        findViewById<Chip>(R.id.chipWhisper).setOnClickListener { applyPreset(32f) }
        findViewById<Chip>(R.id.chipExtreme).setOnClickListener { applyPreset(42f) }

        toggleMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isUpdatingUi) return@addOnButtonCheckedListener
            selectedMode = when (checkedId) {
                R.id.btnModeEqualizer -> EngineMode.EQUALIZER
                R.id.btnModeCombined -> EngineMode.COMBINED
                else -> EngineMode.DYNAMICS
            }
            if (switchEnable.isChecked) {
                pushConfig(enabled = true, db = sliderAttenuation.value, mode = selectedMode)
            } else {
                AttenuatorPrefs.save(this, false, sliderAttenuation.value, selectedMode)
            }
        }

        sliderCustomVolume.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                val percent = value.roundToInt().coerceIn(0, 100)
                tvCustomVolValue.text = "$percent%"
                VirtualVolumeController.apply(this, audioManager, percent)
            }
        }

        btnEnableCustomVolume.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        sliderSystemVol.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                val target = value.roundToInt()
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                refreshSystemVolumeUi()
            }
        }

        btnSetMinSystem.setOnClickListener {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
            refreshSystemVolumeUi()
        }

        btnTestTone.setOnClickListener {
            playGentleTestTone()
        }
    }

    private fun applyPreset(db: Float) {
        isUpdatingUi = true
        sliderAttenuation.value = db
        switchEnable.isChecked = true
        tvDbValue.text = "-${db.roundToInt()} dB"
        isUpdatingUi = false
        pushConfig(enabled = true, db = db, mode = selectedMode)
    }

    private fun pushConfig(enabled: Boolean, db: Float, mode: EngineMode) {
        AttenuatorService.applyConfig(this, enabled, db, mode)
    }

    private fun renderState(state: AttenuatorState) {
        isUpdatingUi = true
        switchEnable.isChecked = state.enabled
        sliderAttenuation.value = state.attenuationDb.coerceIn(0f, 45f)
        tvDbValue.text = "-${state.attenuationDb.roundToInt()} dB"
        selectedMode = state.mode
        val buttonId = when (state.mode) {
            EngineMode.DYNAMICS -> R.id.btnModeDynamics
            EngineMode.EQUALIZER -> R.id.btnModeEqualizer
            EngineMode.COMBINED -> R.id.btnModeCombined
        }
        if (toggleMode.checkedButtonId != buttonId) {
            toggleMode.check(buttonId)
        }
        isUpdatingUi = false

        tvStatusBadge.text = if (state.enabled) "ACTIVO" else "APAGADO"
        tvStatusBadge.setTextColor(
            ContextCompat.getColor(
                this,
                if (state.enabled) R.color.accent_green else R.color.text_muted
            )
        )
        tvBackendInfo.text = "Motor: ${state.activeBackend}"

        if (!state.warning.isNullOrBlank()) {
            tvWarning.visibility = View.VISIBLE
            tvWarning.text = state.warning
        } else {
            tvWarning.visibility = View.GONE
        }
    }

    private fun refreshCustomVolumeUi() {
        if (!::sliderCustomVolume.isInitialized) return

        val percent = VirtualVolumeController.currentPercent(this, audioManager)
        isUpdatingUi = true
        sliderCustomVolume.value = percent.toFloat()
        tvCustomVolValue.text = "$percent%"

        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty().split(':')
        val expected = ComponentName(this, VolumeKeyAccessibilityService::class.java).flattenToString()
        val serviceEnabled = enabledServices.any { it.equals(expected, ignoreCase = true) }

        tvAccessibilityStatus.text = if (serviceEnabled) {
            "Barra personalizada activada. Los botones físicos controlan esta barra."
        } else {
            "Activa el servicio para reemplazar el panel que aparece al pulsar volumen."
        }
        btnEnableCustomVolume.text = if (serviceEnabled) {
            "Configurar barra personalizada"
        } else {
            "Activar barra personalizada"
        }
        isUpdatingUi = false
    }

    private fun refreshSystemVolumeUi() {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxVol)
        sliderSystemVol.valueFrom = 0f
        sliderSystemVol.valueTo = maxVol.toFloat()
        sliderSystemVol.stepSize = 1f
        sliderSystemVol.value = curVol.toFloat()
        tvSystemVolValue.text = "$curVol / $maxVol"
    }

    private fun playGentleTestTone() {
        if (isPlayingTestTone) return
        isPlayingTestTone = true
        btnTestTone.isEnabled = false
        btnTestTone.text = "Reproduciendo..."

        thread {
            try {
                val sampleRate = 44100
                val durationSec = 1.2
                val numSamples = (sampleRate * durationSec).toInt()
                val samples = ShortArray(numSamples)
                val freq = 440.0

                for (i in 0 until numSamples) {
                    val envelope = when {
                        i < 1500 -> i / 1500.0
                        i > numSamples - 4000 -> (numSamples - i) / 4000.0
                        else -> 1.0
                    }
                    val angle = 2.0 * PI * i * freq / sampleRate
                    samples[i] = (sin(angle) * envelope * 14000.0).toInt().toShort()
                }

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep((durationSec * 1000).toLong() + 100L)
                track.stop()
                track.release()
            } catch (_: Throwable) {
                // Ignore playback errors on locked audio devices
            } finally {
                runOnUiThread {
                    isPlayingTestTone = false
                    btnTestTone.isEnabled = true
                    btnTestTone.text = "Probar sonido"
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
