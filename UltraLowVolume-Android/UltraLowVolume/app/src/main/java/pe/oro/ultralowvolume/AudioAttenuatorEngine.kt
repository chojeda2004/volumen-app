package pe.oro.ultralowvolume

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import androidx.annotation.RequiresApi
import kotlin.math.roundToInt

/**
 * Applies system-wide negative gain on Android's global output mix (audioSessionId = 0)
 * so media volume can go significantly quieter than the hardware/OS minimum step.
 */
class AudioAttenuatorEngine {

    private var dynamics: DynamicsProcessing? = null
    private var equalizer: Equalizer? = null

    data class ApplyResult(
        val activeBackend: String,
        val warning: String? = null
    )

    @Synchronized
    fun apply(enabled: Boolean, attenuationDb: Float, mode: EngineMode): ApplyResult {
        val clampedDb = attenuationDb.coerceIn(0f, 45f)

        if (!enabled || clampedDb < 0.5f) {
            release()
            return ApplyResult(activeBackend = "Inactivo", warning = null)
        }

        val warnings = mutableListOf<String>()
        var dynamicsOk = false
        var eqOk = false

        val wantDynamics = mode == EngineMode.DYNAMICS || mode == EngineMode.COMBINED
        val wantEq = mode == EngineMode.EQUALIZER || mode == EngineMode.COMBINED

        if (wantDynamics) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val dp = ensureDynamics()
                    dp.setInputGainAllChannelsTo(-clampedDb)
                    dp.enabled = true
                    dynamicsOk = true
                } catch (e: Throwable) {
                    releaseDynamics()
                    warnings.add("DynamicsProcessing no disponible en este equipo (${e.javaClass.simpleName}).")
                }
            } else {
                warnings.add("DynamicsProcessing requiere Android 9 o superior.")
            }
        } else {
            releaseDynamics()
        }

        // Fall back to Equalizer automatically if Dynamics failed in DYNAMICS mode
        val shouldUseEq = wantEq || (mode == EngineMode.DYNAMICS && !dynamicsOk)
        if (shouldUseEq) {
            try {
                val eq = ensureEqualizer()
                val range = eq.bandLevelRange
                val minMb = range[0].toInt() // Typically -1500 mB (-15 dB)
                val targetMb = if (mode == EngineMode.COMBINED && dynamicsOk) {
                    val extraRatio = (clampedDb / 45f).coerceIn(0f, 1f)
                    (minMb * extraRatio).roundToInt()
                } else {
                    (-clampedDb * 100f).roundToInt().coerceIn(minMb, 0)
                }
                val bands = eq.numberOfBands
                for (band in 0 until bands) {
                    eq.setBandLevel(band.toShort(), targetMb.toShort())
                }
                eq.enabled = true
                eqOk = true
            } catch (e: Throwable) {
                releaseEqualizer()
                warnings.add("Ecualizador global bloqueado por el sistema (${e.javaClass.simpleName}).")
            }
        } else {
            releaseEqualizer()
        }

        val backendLabel = when {
            dynamicsOk && eqOk -> "Doble (Dynamics -${clampedDb.roundToInt()} dB + EQ)"
            dynamicsOk -> "DynamicsProcessing (-${clampedDb.roundToInt()} dB)"
            eqOk -> "Ecualizador global (respaldo)"
            else -> "Sin efecto activo"
        }

        return ApplyResult(
            activeBackend = backendLabel,
            warning = warnings.takeIf { it.isNotEmpty() }?.joinToString(" ")
        )
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun ensureDynamics(): DynamicsProcessing {
        val existing = dynamics
        if (existing != null) return existing

        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            1,
            false, 0,
            false, 0,
            false, 0,
            false
        ).build()

        // Priority 0, audioSessionId 0 = global output mix
        val created = DynamicsProcessing(0, 0, config)
        dynamics = created
        return created
    }

    private fun ensureEqualizer(): Equalizer {
        val existing = equalizer
        if (existing != null) return existing

        val created = Equalizer(0, 0)
        equalizer = created
        return created
    }

    private fun releaseDynamics() {
        runCatching { dynamics?.enabled = false }
        runCatching { dynamics?.release() }
        dynamics = null
    }

    private fun releaseEqualizer() {
        runCatching { equalizer?.enabled = false }
        runCatching { equalizer?.release() }
        equalizer = null
    }

    @Synchronized
    fun release() {
        releaseDynamics()
        releaseEqualizer()
    }
}
