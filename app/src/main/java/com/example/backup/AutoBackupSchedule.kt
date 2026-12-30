package com.example.backup

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Works out when an automatic job should run. Pure date maths, no Android, so it can be tested.
 *
 * A "slot" is the chosen hour on any day. A run covers the latest slot at or before it, and the next
 * one is due one day / week / calendar month after that slot. Counting from the slot (not from the
 * moment the job really ran) stops late runs from pushing every following run later.
 */
object AutoBackupSchedule {

    /**
     * When the next run is due, or null when the job is off. The result can be in the past: that means
     * a run was missed. 0 means it has never run.
     */
    fun dueAt(
        frequency: AutoFrequency,
        hour: Int,
        status: AutoJobStatus,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (frequency == AutoFrequency.OFF) return null
        // A clock that was moved back must not leave the last run in the future and block the job.
        val lastSuccess = status.lastSuccessMillis.coerceAtMost(now)
        val enabledAt = status.enabledAtMillis.coerceAtMost(now)
        return when {
            enabledAt > lastSuccess -> slotAtOrBefore(enabledAt, hour, zone).plusDays(1).millis()
            lastSuccess > 0L -> {
                val slot = slotAtOrBefore(lastSuccess, hour, zone)
                when (frequency) {
                    AutoFrequency.WEEKLY -> slot.plusWeeks(1)
                    AutoFrequency.MONTHLY -> slot.plusMonths(1)
                    else -> slot.plusDays(1)
                }.millis()
            }
            else -> 0L
        }
    }

    /** The moment to ask Android for: [dueAt], or the next slot when that has already passed. */
    fun nextRunAt(due: Long, hour: Int, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        if (due > now) due else slotAtOrBefore(now, hour, zone).plusDays(1).millis()

    private fun slotAtOrBefore(millis: Long, hour: Int, zone: ZoneId): ZonedDateTime {
        val at = Instant.ofEpochMilli(millis).atZone(zone)
        val slot = at.toLocalDate().atTime(hour, 0).atZone(zone)
        return if (slot.isAfter(at)) at.toLocalDate().minusDays(1).atTime(hour, 0).atZone(zone) else slot
    }

    private fun ZonedDateTime.millis() = toInstant().toEpochMilli()
}
