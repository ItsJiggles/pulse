package cfd.teddynunyah.pulse.data

/**
 * Defines a repeating haptic waveform.
 *
 * [timings] are segment durations in milliseconds.
 * [amplitudes] are normalized intensities in 0..255 (same length as [timings]).
 * When the device lacks hardware amplitude control, the engine approximates
 * non-max amplitudes using pulse-width modulation or clean on/off fallback.
 */
data class VibrationPattern(
    val id: String,
    val name: String,
    val description: String,
    val timings: LongArray,
    val amplitudes: IntArray,
    val isCustom: Boolean = false,
    val isRandom: Boolean = false
) {
    init {
        require(timings.isNotEmpty()) { "Pattern timings cannot be empty" }
        require(timings.size == amplitudes.size) { "Timings and amplitudes must have the same length" }
    }

    /** Normalized 0f..1f preview bars for UI rendering. */
    val previewBars: List<Float>
        get() = amplitudes.map { (it / 255f).coerceIn(0f, 1f) }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VibrationPattern) return false
        return id == other.id &&
            name == other.name &&
            description == other.description &&
            timings.contentEquals(other.timings) &&
            amplitudes.contentEquals(other.amplitudes) &&
            isCustom == other.isCustom &&
            isRandom == other.isRandom
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + description.hashCode()
        result = 31 * result + timings.contentHashCode()
        result = 31 * result + amplitudes.contentHashCode()
        result = 31 * result + isCustom.hashCode()
        result = 31 * result + isRandom.hashCode()
        return result
    }
}
