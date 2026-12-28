package pe.oro.ultralowvolume

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.roundToInt

class AttenuatorService : Service() {

    private val engine = AudioAttenuatorEngine()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val saved = AttenuatorPrefs.load(this)

        when (intent?.action) {
            ACTION_STOP -> {
                applyAndPublish(enabled = false, db = saved.attenuationDb, mode = saved.mode)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_TOGGLE -> {
                val nextEnabled = !currentState.enabled
                applyAndPublish(enabled = nextEnabled, db = saved.attenuationDb, mode = saved.mode)
                if (!nextEnabled) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }

            ACTION_MORE_QUIET -> {
                val nextDb = (saved.attenuationDb + 5f).coerceIn(0f, 45f)
                applyAndPublish(enabled = true, db = nextDb, mode = saved.mode)
            }

            ACTION_LESS_QUIET -> {
                val nextDb = (saved.attenuationDb - 5f).coerceIn(0f, 45f)
                applyAndPublish(enabled = true, db = nextDb, mode = saved.mode)
            }

            ACTION_APPLY, null -> {
                val enabled = intent?.getBooleanExtra(EXTRA_ENABLED, saved.enabled) ?: saved.enabled
                val db = intent?.getFloatExtra(EXTRA_DB, saved.attenuationDb) ?: saved.attenuationDb
                val modeId = intent?.getStringExtra(EXTRA_MODE) ?: saved.mode.id
                val mode = EngineMode.fromId(modeId)
                applyAndPublish(enabled = enabled, db = db, mode = mode)
                if (!enabled) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }

        return START_STICKY
    }

    private fun applyAndPublish(enabled: Boolean, db: Float, mode: EngineMode) {
        AttenuatorPrefs.save(this, enabled, db, mode)
        val result = engine.apply(enabled, db, mode)
        val newState = AttenuatorState(
            enabled = enabled,
            attenuationDb = db.coerceIn(0f, 45f),
            mode = mode,
            activeBackend = result.activeBackend,
            warning = result.warning
        )
        updateState(newState)

        if (enabled) {
            val notification = buildNotification(newState)
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        } else {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    private fun buildNotification(state: AttenuatorState): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val quieterPending = PendingIntent.getService(
            this, 1,
            Intent(this, AttenuatorService::class.java).setAction(ACTION_MORE_QUIET),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val louderPending = PendingIntent.getService(
            this, 2,
            Intent(this, AttenuatorService::class.java).setAction(ACTION_LESS_QUIET),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPending = PendingIntent.getService(
            this, 3,
            Intent(this, AttenuatorService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_volume_whisper)
            .setContentTitle("Volumen Ultra Bajo: -${state.attenuationDb.roundToInt()} dB")
            .setContentText(state.activeBackend)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openPending)
            .addAction(0, "-5 dB", quieterPending)
            .addAction(0, "+5 dB", louderPending)
            .addAction(0, "Apagar", stopPending)
            .build()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Atenuador de volumen",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Mantiene activo el volumen ultra bajo en segundo plano"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        engine.release()
        if (currentState.enabled) {
            updateState(currentState.copy(enabled = false, activeBackend = "Inactivo"))
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "ultra_low_volume_channel"
        private const val NOTIFICATION_ID = 1042

        const val ACTION_APPLY = "pe.oro.ultralowvolume.ACTION_APPLY"
        const val ACTION_TOGGLE = "pe.oro.ultralowvolume.ACTION_TOGGLE"
        const val ACTION_MORE_QUIET = "pe.oro.ultralowvolume.ACTION_MORE_QUIET"
        const val ACTION_LESS_QUIET = "pe.oro.ultralowvolume.ACTION_LESS_QUIET"
        const val ACTION_STOP = "pe.oro.ultralowvolume.ACTION_STOP"

        const val EXTRA_ENABLED = "extra_enabled"
        const val EXTRA_DB = "extra_db"
        const val EXTRA_MODE = "extra_mode"

        private val mainHandler = Handler(Looper.getMainLooper())
        private val listeners = CopyOnWriteArraySet<(AttenuatorState) -> Unit>()

        @Volatile
        private var initialized = false

        @Volatile
        var currentState: AttenuatorState = AttenuatorState()
            private set

        fun ensureLoaded(context: Context) {
            if (!initialized) {
                val saved = AttenuatorPrefs.load(context.applicationContext)
                currentState = saved.copy(enabled = false, activeBackend = "Inactivo")
                initialized = true
            }
        }

        fun addListener(context: Context, listener: (AttenuatorState) -> Unit) {
            ensureLoaded(context)
            listeners.add(listener)
            listener(currentState)
        }

        fun removeListener(listener: (AttenuatorState) -> Unit) {
            listeners.remove(listener)
        }

        private fun updateState(state: AttenuatorState) {
            initialized = true
            currentState = state
            mainHandler.post {
                listeners.forEach { it(state) }
            }
        }

        fun applyConfig(context: Context, enabled: Boolean, db: Float, mode: EngineMode) {
            val intent = Intent(context, AttenuatorService::class.java).apply {
                action = ACTION_APPLY
                putExtra(EXTRA_ENABLED, enabled)
                putExtra(EXTRA_DB, db)
                putExtra(EXTRA_MODE, mode.id)
            }
            if (enabled) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                // Stop the running service directly. Starting a background service
                // only to disable audio effects can be rejected by modern Android.
                AttenuatorPrefs.save(context, false, db, mode)
                context.stopService(intent)
                updateState(
                    AttenuatorState(
                        enabled = false,
                        attenuationDb = db.coerceIn(0f, 45f),
                        mode = mode,
                        activeBackend = "Inactivo"
                    )
                )
            }
        }

        fun toggle(context: Context) {
            ensureLoaded(context)
            val nextEnabled = !currentState.enabled
            val saved = AttenuatorPrefs.load(context)
            applyConfig(context, nextEnabled, saved.attenuationDb, saved.mode)
        }
    }
}
