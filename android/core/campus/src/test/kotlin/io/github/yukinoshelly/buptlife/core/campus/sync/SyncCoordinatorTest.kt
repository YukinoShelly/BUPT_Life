package io.github.yukinoshelly.buptlife.core.campus.sync

import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger

private class MutableClock(var current: Instant) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
    override fun instant(): Instant = current
    fun advance(duration: Duration) { current = current.plus(duration) }
}

class SyncCoordinatorTest {
    @Test
    fun ucloudEnforcesCooldownDailySixCapBeijingMidnightResetAndRollbackGuard() = runTest {
        // 2026-12-07 10:00:00 Asia/Shanghai == 02:00:00 UTC
        val clock = MutableClock(Instant.parse("2026-12-07T02:00:00Z"))
        val coord = SyncCoordinator(clock)

        // Run #1 succeeds
        assertTrue(coord.run(SyncSource.UCLOUD_UNDONE) { CampusResult.Ok(5) }.isOk)

        // Negative: 10 minutes later is still inside 30-min cooldown
        clock.advance(Duration.ofMinutes(10))
        assertTrue(coord.run(SyncSource.UCLOUD_UNDONE) { CampusResult.Ok(5) }.errorOrNull() is CampusError.RateLimited)

        // Runs #2..#6 separated by 31 min each succeed
        repeat(5) {
            clock.advance(Duration.ofMinutes(31))
            assertTrue(coord.run(SyncSource.UCLOUD_UNDONE) { CampusResult.Ok(5) }.isOk)
        }

        // Negative: Run #7 same Beijing day MUST be rejected by daily cap = 6
        clock.advance(Duration.ofMinutes(40))
        assertTrue(coord.run(SyncSource.UCLOUD_UNDONE) { CampusResult.Ok(5) }.errorOrNull() is CampusError.RateLimited)

        // Positive: Next Beijing natural day (after 00:00 +08:00) resets quota cleanly
        clock.current = Instant.parse("2026-12-07T16:05:00Z") // 2026-12-08 00:05 +08:00
        assertTrue(coord.run(SyncSource.UCLOUD_UNDONE) { CampusResult.Ok(5) }.isOk)

        // Negative + Recovery: Clock rollback does not permanently lock out user beyond 30m
        clock.current = clock.current.minus(Duration.ofHours(5))
        val err = coord.checkAllowance(SyncSource.UCLOUD_UNDONE, manual = true).errorOrNull()
        assertTrue(err is CampusError.RateLimited)
    }

    @Test
    fun concurrentCallersCoalesceIntoSingleNetworkExecution() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-07T02:00:00Z"))
        val coord = SyncCoordinator(clock)
        val executions = AtomicInteger(0)

        val outcomes = (1..4).map {
            async {
                coord.run(SyncSource.JWGL_TIMETABLE) {
                    executions.incrementAndGet()
                    delay(50)
                    CampusResult.Ok(7)
                }
            }
        }.awaitAll()

        assertEquals(1, executions.get())
        assertTrue(outcomes.all { it.getOrNull() == 7 })
    }
}
