package pl.planlekcji.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class WidgetRefresherTest {

    private val now = LocalDateTime.of(2026, 12, 1, 8, 30)
    private val midnight = LocalDateTime.of(2026, 12, 2, 0, 0)

    @Test
    fun `refresh at the next bell when it is today`() {
        val bell = LocalDateTime.of(2026, 12, 1, 8, 45)
        assertEquals(bell, WidgetRefresher.nextRefresh(bell, now))
    }

    @Test
    fun `refresh at midnight when the next change is later`() {
        val tomorrowBell = LocalDateTime.of(2026, 12, 2, 8, 0)
        assertEquals(midnight, WidgetRefresher.nextRefresh(tomorrowBell, now))
    }

    @Test
    fun `refresh at midnight when nothing is planned`() {
        assertEquals(midnight, WidgetRefresher.nextRefresh(null, now))
    }
}
