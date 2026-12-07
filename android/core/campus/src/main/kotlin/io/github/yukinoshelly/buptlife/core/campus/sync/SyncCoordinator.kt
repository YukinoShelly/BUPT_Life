package io.github.yukinoshelly.buptlife.core.campus.sync

import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

enum class SyncSource {
    JWGL_TIMETABLE,
    JWGL_EXAM,
    JWGL_GRADE,
    UCLOUD_UNDONE,
    UCLOUD_COURSES,
}

data class QuotaState(
    val lastAttemptAt: Instant? = null,
    val lastSuccessAt: Instant? = null,
    val nextAllowedAt: Instant? = null,
    val dayKey: LocalDate? = null,
    val dailyCount: Int = 0,
)

/**
 * Multi-source sync orchestrator:
 * - Single-flight deduplication per SyncSource (concurrent callers share 1 network run)
 * - UCloud undone 30-min cooldown + 6/day Beijing natural-day quota (charged only when invoked)
 * - JWGL timetable 12h auto / 30m retry cooldown
 * - Clock rollback protection: clamps nextAllowedAt if wall clock jumps backwards
 */
class SyncCoordinator(
    private val clock: Clock = Clock.systemUTC(),
) {
    companion object {
        val CAMPUS_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
        const val UCLOUD_DAILY_LIMIT = 6
        val UCLOUD_COOLDOWN: Duration = Duration.ofMinutes(30)
        val JWGL_AUTO_INTERVAL: Duration = Duration.ofHours(12)
        val JWGL_RETRY_COOLDOWN: Duration = Duration.ofMinutes(30)
    }

    private val mutexes = ConcurrentHashMap<SyncSource, Mutex>()
    private val inFlight = ConcurrentHashMap<SyncSource, CompletableDeferred<CampusResult<Int>>>()
    private val states = ConcurrentHashMap<SyncSource, QuotaState>()

    fun stateOf(source: SyncSource): QuotaState = states[source] ?: QuotaState()

    fun checkAllowance(source: SyncSource, manual: Boolean): CampusResult<Unit> {
        val now = clock.instant()
        val today = now.atZone(CAMPUS_ZONE).toLocalDate()
        val raw = stateOf(source)

        // Clock rollback guard: if now < lastAttemptAt, prevent permanent lock-out while preserving daily count
        val effectiveNextAllowed = if (raw.lastAttemptAt != null && now.isBefore(raw.lastAttemptAt) && raw.nextAllowedAt != null) {
            val cooldown = if (source == SyncSource.UCLOUD_UNDONE) UCLOUD_COOLDOWN else JWGL_RETRY_COOLDOWN
            minOf(raw.nextAllowedAt, now.plus(cooldown))
        } else {
            raw.nextAllowedAt
        }

        val effectiveDailyCount = if (raw.dayKey == today) raw.dailyCount else 0

        if (source == SyncSource.UCLOUD_UNDONE) {
            if (effectiveDailyCount >= UCLOUD_DAILY_LIMIT) {
                val nextMidnight = today.plusDays(1).atStartOfDay(CAMPUS_ZONE).toInstant()
                return CampusResult.Err(CampusError.RateLimited(nextMidnight, "教学云今日同步已达 $UCLOUD_DAILY_LIMIT 次上限"))
            }
            if (effectiveNextAllowed != null && now.isBefore(effectiveNextAllowed)) {
                return CampusResult.Err(CampusError.RateLimited(effectiveNextAllowed, "教学云刷新冷却中（间隔 30 分钟）"))
            }
        } else if (source == SyncSource.JWGL_TIMETABLE && !manual) {
            if (raw.lastSuccessAt != null && Duration.between(raw.lastSuccessAt, now) < JWGL_AUTO_INTERVAL) {
                return CampusResult.Err(CampusError.RateLimited(raw.lastSuccessAt.plus(JWGL_AUTO_INTERVAL), "12 小时内已同步课表"))
            }
            if (effectiveNextAllowed != null && now.isBefore(effectiveNextAllowed)) {
                return CampusResult.Err(CampusError.RateLimited(effectiveNextAllowed, "上次同步失败，30 分钟冷却中"))
            }
        }
        return CampusResult.Ok(Unit)
    }

    suspend fun run(
        source: SyncSource,
        manual: Boolean = true,
        action: suspend () -> CampusResult<Int>,
    ): CampusResult<Int> {
        // Coalesce concurrent callers into the same in-flight deferred
        val existing = inFlight[source]
        if (existing != null) return existing.await()

        val mutex = mutexes.computeIfAbsent(source) { Mutex() }
        return mutex.withLock {
            inFlight[source]?.let { return@withLock it.await() }

            val allowed = checkAllowance(source, manual)
            if (allowed is CampusResult.Err) return@withLock allowed

            val deferred = CompletableDeferred<CampusResult<Int>>()
            inFlight[source] = deferred
            try {
                val now = clock.instant()
                val today = now.atZone(CAMPUS_ZONE).toLocalDate()
                val prev = stateOf(source)
                val newCount = if (prev.dayKey == today) prev.dailyCount + 1 else 1
                // Charge quota right when list request starts
                states[source] = prev.copy(
                    lastAttemptAt = now,
                    dayKey = today,
                    dailyCount = if (source == SyncSource.UCLOUD_UNDONE) newCount else prev.dailyCount,
                    nextAllowedAt = if (source == SyncSource.UCLOUD_UNDONE) now.plus(UCLOUD_COOLDOWN) else prev.nextAllowedAt,
                )

                val outcome = action()
                val after = stateOf(source)
                states[source] = when (outcome) {
                    is CampusResult.Ok -> after.copy(lastSuccessAt = now)
                    is CampusResult.Err -> after.copy(
                        nextAllowedAt = if (source == SyncSource.JWGL_TIMETABLE) now.plus(JWGL_RETRY_COOLDOWN) else after.nextAllowedAt,
                    )
                }
                deferred.complete(outcome)
                outcome
            } finally {
                inFlight.remove(source, deferred)
            }
        }
    }
}
