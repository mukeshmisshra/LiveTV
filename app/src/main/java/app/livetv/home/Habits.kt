package app.livetv.home

import kotlin.math.pow

/** Minutes watched per channel. Older watching counts less and less, so the slides follow a change of taste. Stays on the phone. */
object Habits {
    private const val KEPT_PER_DAY = 0.93 // half after about ten days
    private const val LONGEST = 180.0 // a television left on overnight is not a preference
    const val SHORTEST = 1 / 3.0 // skipping through channels does not count

    fun faded(minutes: Map<String, Double>, days: Long): Map<String, Double> =
        if (days <= 0) minutes else minutes.mapValues { it.value * KEPT_PER_DAY.pow(days.toDouble()) }.filterValues { it > 0.1 }

    fun add(minutes: Map<String, Double>, key: String, more: Double): Map<String, Double> =
        if (more < SHORTEST) minutes else minutes + (key to (minutes[key] ?: 0.0) + more.coerceAtMost(LONGEST))
}
