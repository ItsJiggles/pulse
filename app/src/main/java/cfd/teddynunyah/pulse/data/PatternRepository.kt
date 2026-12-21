package cfd.teddynunyah.pulse.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class PatternRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val builtInPatterns: List<VibrationPattern> = listOf(
        VibrationPattern(
            id = "steady",
            name = "Steady",
            description = "Smooth continuous hum",
            timings = longArrayOf(1000L, 1000L),
            amplitudes = intArrayOf(255, 255)
        ),
        VibrationPattern(
            id = "pulse",
            name = "Pulse",
            description = "Classic rhythmic beats",
            timings = longArrayOf(280L, 160L),
            amplitudes = intArrayOf(255, 0)
        ),
        buildWavePattern(),
        VibrationPattern(
            id = "heartbeat",
            name = "Heartbeat",
            description = "Warm double-thump rhythm",
            timings = longArrayOf(130L, 90L, 170L, 460L),
            amplitudes = intArrayOf(255, 0, 190, 0)
        ),
        buildEscalationPattern(),
        VibrationPattern(
            id = "tease",
            name = "Tease",
            description = "Playful bursts with pauses",
            timings = longArrayOf(90L, 120L, 90L, 120L, 260L, 420L),
            amplitudes = intArrayOf(170, 0, 210, 0, 255, 0)
        ),
        VibrationPattern(
            id = "tremor",
            name = "Tremor",
            description = "Rapid shimmering flutter",
            timings = longArrayOf(45L, 35L, 45L, 35L, 60L, 35L),
            amplitudes = intArrayOf(200, 70, 240, 80, 255, 60)
        ),
        VibrationPattern(
            id = "cascade",
            name = "Cascade",
            description = "Stepped intensity staircase",
            timings = longArrayOf(200L, 200L, 200L, 200L, 200L, 260L),
            amplitudes = intArrayOf(75, 125, 175, 220, 255, 0)
        ),
        VibrationPattern(
            id = "thunder",
            name = "Thunder",
            description = "Rolling swells & deep peaks",
            timings = longArrayOf(180L, 180L, 260L, 120L, 90L, 110L, 240L, 320L),
            amplitudes = intArrayOf(90, 150, 255, 130, 255, 90, 180, 0)
        ),
        VibrationPattern(
            id = "random",
            name = "Wild",
            description = "Unpredictable organic flow",
            timings = longArrayOf(150L, 90L, 220L, 140L, 110L, 80L, 260L, 200L),
            amplitudes = intArrayOf(160, 0, 240, 90, 255, 0, 200, 110),
            isRandom = true
        )
    )

    fun loadCustomPatterns(): List<VibrationPattern> {
        val raw = prefs.getString(KEY_CUSTOM_PATTERNS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val timingsJson = obj.getJSONArray("timings")
                    val ampsJson = obj.getJSONArray("amplitudes")
                    val timings = LongArray(timingsJson.length()) { idx -> timingsJson.getLong(idx) }
                    val amps = IntArray(ampsJson.length()) { idx -> ampsJson.getInt(idx) }
                    if (timings.isNotEmpty() && timings.size == amps.size) {
                        add(
                            VibrationPattern(
                                id = obj.getString("id"),
                                name = obj.getString("name"),
                                description = obj.optString("description", "Custom rhythm"),
                                timings = timings,
                                amplitudes = amps,
                                isCustom = true
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomPattern(
        name: String,
        timings: LongArray,
        amplitudes: IntArray,
        description: String = "Custom rhythm"
    ): VibrationPattern {
        val pattern = VibrationPattern(
            id = "custom_${UUID.randomUUID()}",
            name = name.trim().ifEmpty { "Custom" },
            description = description,
            timings = timings,
            amplitudes = amplitudes,
            isCustom = true
        )
        val updated = loadCustomPatterns() + pattern
        persistCustomPatterns(updated)
        return pattern
    }

    fun deleteCustomPattern(patternId: String) {
        val updated = loadCustomPatterns().filterNot { it.id == patternId }
        persistCustomPatterns(updated)
    }

    private fun persistCustomPatterns(patterns: List<VibrationPattern>) {
        val array = JSONArray()
        patterns.forEach { p ->
            val obj = JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("description", p.description)
                put("timings", JSONArray(p.timings.toList()))
                put("amplitudes", JSONArray(p.amplitudes.toList()))
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_CUSTOM_PATTERNS, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "pulse_patterns"
        private const val KEY_CUSTOM_PATTERNS = "custom_patterns_json"

        private fun buildWavePattern(): VibrationPattern {
            val steps = 16
            val timings = LongArray(steps) { 80L }
            val amplitudes = IntArray(steps) { i ->
                val phase = i.toDouble() / steps.toDouble()
                val sine = (sin(phase * 2.0 * PI - PI / 2.0) + 1.0) / 2.0
                (45 + (sine * 210)).toInt().coerceIn(0, 255)
            }
            return VibrationPattern(
                id = "wave",
                name = "Wave",
                description = "Slow swelling tide",
                timings = timings,
                amplitudes = amplitudes
            )
        }

        private fun buildEscalationPattern(): VibrationPattern {
            val steps = 12
            val timings = LongArray(steps) { i ->
                when (i) {
                    steps - 2 -> 320L
                    steps - 1 -> 260L
                    else -> 120L
                }
            }
            val amplitudes = IntArray(steps) { i ->
                if (i == steps - 1) 0
                else (60 + (i * 195 / (steps - 2))).coerceIn(0, 255)
            }
            return VibrationPattern(
                id = "escalation",
                name = "Climb",
                description = "Builds steadily to peak",
                timings = timings,
                amplitudes = amplitudes
            )
        }

        /** Generates a fresh organic random waveform segment sequence. */
        fun generateRandomWaveform(): Pair<LongArray, IntArray> {
            val count = 14
            val timings = LongArray(count) {
                if (Random.nextFloat() < 0.28f) Random.nextLong(70L, 260L)
                else Random.nextLong(90L, 340L)
            }
            val amplitudes = IntArray(count) { i ->
                if (i % 4 == 3 && Random.nextFloat() < 0.55f) 0
                else Random.nextInt(110, 256)
            }
            return timings to amplitudes
        }
    }
}
