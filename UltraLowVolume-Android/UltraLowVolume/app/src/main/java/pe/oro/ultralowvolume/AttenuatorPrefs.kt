package pe.oro.ultralowvolume

import android.content.Context

enum class EngineMode(val id: String, val displayName: String) {
    DYNAMICS("dynamics", "Preciso (Dynamics)"),
    EQUALIZER("equalizer", "Ecualizador"),
    COMBINED("combined", "Doble (Máximo)");

    companion object {
        fun fromId(id: String?): EngineMode =
            entries.firstOrNull { it.id == id } ?: DYNAMICS
    }
}

data class AttenuatorState(
    val enabled: Boolean = false,
    val attenuationDb: Float = 20f,
    val mode: EngineMode = EngineMode.DYNAMICS,
    val activeBackend: String = "Inactivo",
    val warning: String? = null
)

object AttenuatorPrefs {
    private const val PREFS_NAME = "ultra_low_volume_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DB = "attenuation_db"
    private const val KEY_MODE = "engine_mode"

    fun load(context: Context): AttenuatorState {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return AttenuatorState(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            attenuationDb = prefs.getFloat(KEY_DB, 20f).coerceIn(0f, 45f),
            mode = EngineMode.fromId(prefs.getString(KEY_MODE, EngineMode.DYNAMICS.id))
        )
    }

    fun save(context: Context, enabled: Boolean, attenuationDb: Float, mode: EngineMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putFloat(KEY_DB, attenuationDb.coerceIn(0f, 45f))
            .putString(KEY_MODE, mode.id)
            .apply()
    }
}
