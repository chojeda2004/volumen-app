package pe.oro.ultralowvolume

import android.content.Context
import android.media.AudioManager
import kotlin.math.roundToInt

/**
 * One 0..100 control for media audio:
 * 0      = mute
 * 1..35  = native minimum stream step plus up to 45 dB software attenuation
 * 36..100 = normal Android media-volume range
 *
 * Global effects are device-dependent. AttenuatorService reports when Android
 * does not grant control of the global output effect.
 */
object VirtualVolumeController {
    private const val PREFS_NAME = "custom_volume_control"
    private const val KEY_PERCENT = "volume_percent"
    private const val ULTRA_LOW_MAX = 35

    fun currentPercent(context: Context, audioManager: AudioManager): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_PERCENT)) {
            return prefs.getInt(KEY_PERCENT, 35).coerceIn(0, 100)
        }

        val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            .coerceIn(0, maxVolume)

        val initial = when {
            currentVolume == 0 -> 0
            maxVolume <= 1 -> ULTRA_LOW_MAX
            else -> ULTRA_LOW_MAX +
                (((currentVolume - 1).toFloat() / (maxVolume - 1)) * (100 - ULTRA_LOW_MAX)).roundToInt()
        }.coerceIn(0, 100)

        prefs.edit().putInt(KEY_PERCENT, initial).apply()
        return initial
    }

    fun apply(context: Context, audioManager: AudioManager, percent: Int) {
        val value = percent.coerceIn(0, 100)
        val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

        val nativeVolume = when {
            value == 0 -> 0
            value <= ULTRA_LOW_MAX -> 1.coerceAtMost(maxVolume)
            maxVolume <= 1 -> 1
            else -> (
                1f + ((value - ULTRA_LOW_MAX).toFloat() /
                    (100 - ULTRA_LOW_MAX)) * (maxVolume - 1)
                ).roundToInt().coerceIn(1, maxVolume)
        }

        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nativeVolume, 0)
        }

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_PERCENT, value)
            .apply()

        val saved = AttenuatorPrefs.load(context)
        val attenuationDb = when {
            value == 0 -> 0f
            value <= ULTRA_LOW_MAX ->
                ((ULTRA_LOW_MAX - value).toFloat() / (ULTRA_LOW_MAX - 1)) * 45f
            else -> 0f
        }

        if (attenuationDb >= 0.5f) {
            runCatching {
                AttenuatorService.applyConfig(
                    context = context,
                    enabled = true,
                    db = attenuationDb,
                    mode = saved.mode
                )
            }
        } else {
            // Keep the last manual dB value saved, but disable its global effect.
            runCatching {
                AttenuatorService.applyConfig(
                    context = context,
                    enabled = false,
                    db = saved.attenuationDb,
                    mode = saved.mode
                )
            }
        }
    }

    /**
     * Keeps the custom slider in sync when the user changes the native slider
     * from inside the app.
     */
    fun setFromNativeVolume(
        context: Context,
        audioManager: AudioManager,
        nativeVolume: Int
    ): Int {
        val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val safeVolume = nativeVolume.coerceIn(0, maxVolume)

        val percent = when {
            safeVolume == 0 -> 0
            maxVolume <= 1 -> ULTRA_LOW_MAX
            else -> ULTRA_LOW_MAX +
                (((safeVolume - 1).toFloat() / (maxVolume - 1)) *
                    (100 - ULTRA_LOW_MAX)).roundToInt()
        }.coerceIn(0, 100)

        apply(context, audioManager, percent)
        return percent
    }
}
