package pe.oro.ultralowvolume

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import androidx.annotation.RequiresApi
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Attempts to attenuate Android's global output mix (audioSessionId = 0).
 * Device vendors may reject global effects; callers must inspect warning/state.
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
        val requestedDb = attenuationDb.coerceIn(0f, 45f)

        if (!enabled || requestedDb < 0.5f) {
            release()
            return ApplyResult(activeBackend = "Inactivo", warning = null)
        }

        val warnings = mutableListOf<String>()
        var dynamicsOk = false
        var eqOk = false
        var actualEqDb = 0f
        var eqMaxDb = 0f

        val wantDynamics = mode != EngineMode.EQUALIZER
        val wantEq = mode != EngineMode.DYNAMICS

        if (wantDynamics && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val dp = ensureDynamics()
                dp.setInputGainAllChannelsTo(-requestedDb)
                dp.enabled = true
                dynamicsOk = true
            } catch (e: Throwable) {
                releaseDynamics()
                warnings.add("DynamicsProcessing no disponible en este equipo (\${e.javaClass.simpleName}).")
            }
        } else if (wantDynamics) {
            warnings.add("DynamicsProcessing requiere Android 9 o superior.")
        } else {
            releaseDynamics()
        }

        val shouldUseEq = wantEq || (mode == EngineMode.DYNAMICS && !dynamicsOk)
        if (shouldUseEq) {
            try {
                val eq = ensureEqualizer()
                val minMb = eq.bandLevelRange[0].toInt()
                eqMaxDb = abs(minMb.toFloat()) / 100f

                if (mode == EngineMode.COMBINED && dynamicsOk) {
                    actualEqDb = requestedDb.coerceAtMost(eqMaxDb)
                    val remainingForDynamics = (requestedDb - actualEqDb).coerceAtLeast(0f)
                    dynamics?.setInputGainAllChannelsTo(-remainingForDynamics)
                } else {
                    actualEqDb = requestedDb.coerceAtMost(eqMaxDb)
                }

                val targetMb = (-actualEqDb * 100f).roundToInt().coerceIn(minMb, 0)
                for (band in 0 until eq.numberOfBands) {
                    eq.setBandLevel(band.toShort(), targetMb.toShort())
                }
                eq.enabled = true
                eqOk = true

                if (!dynamicsOk && requestedDb > eqMaxDb + 0.5f) {
                    warnings.add(
                        "Este teléfono limita el ecualizador a \${eqMaxDb.roundToInt()} dB; " +
                            "no se pudo aplicar toda la atenuación solicitada (\${requestedDb.roundToInt()} dB)."
                    )
                }
            } catch (e: Throwable) {
                releaseEqualizer()
                warnings.add("El ecualizador global está bloqueado por el sistema (\${e.javaClass.simpleName}).")
            }
        } else {
            releaseEqualizer()
        }

        // If combined mode cannot create the EQ, Dynamics still applies the full request.
        if (mode == EngineMode.COMBINED && !eqOk && dynamicsOk) {
            runCatching { dynamics?.setInputGainAllChannelsTo(-requestedDb) }
        }

        val backendLabel = when {
            dynamicsOk && eqOk -> "Doble: DSP + EQ (\${requestedDb.roundToInt()} dB solicitados)"
            dynamicsOk -> "DynamicsProcessing (-\${requestedDb.roundToInt()} dB)"
            eqOk -> "Ecualizador global (-\${actualEqDb.roundToInt()} dB)"
            else -> "Sin efecto global activo"
        }

        return ApplyResult(
            activeBackend = backendLabel,
            warning = warnings.takeIf { it.isNotEmpty() }?.joinToString(" ")
        )
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun ensureDynamics(): DynamicsProcessing {
        dynamics?.let { return it }

        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2,
            false, 0,
            false, 0,
            false, 0,
            false
        ).build()

        return DynamicsProcessing(0, 0, config).also { dynamics = it }
    }

    private fun ensureEqualizer(): Equalizer {
        equalizer?.let { return it }
        return Equalizer(0, 0).also { equalizer = it }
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
