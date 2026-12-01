package org.documinder.android.data

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DateOrderTest {
    @Test fun preferredInputResolvesTheSameDigitsDifferently() {
        val indianDate = LocalDate.of(2028, 4, 3)
        val usDate = LocalDate.of(2028, 3, 4)
        assertEquals(DateOrder.DAY_FIRST, DateOrder.default)
        assertEquals(indianDate, DateOrder.DAY_FIRST.parseInput("03/04/2028"))
        assertEquals(usDate, DateOrder.MONTH_FIRST.parseInput("03/04/2028"))
        assertEquals("03/04/2028", indianDate.format(DateOrder.default.displayFormatter(Locale.forLanguageTag("en-IN"))))
        assertEquals("03/04/2028", DateOrder.default.formatInput(indianDate))
        assertEquals(indianDate, DateOrder.default.parseInput("3/4/2028"))
        assertEquals("3 April 2028", indianDate.format(DateOrder.default.reviewFormatter(Locale.ENGLISH)))
        assertEquals("April 3, 2028", indianDate.format(DateOrder.MONTH_FIRST.displayFormatter(Locale.ENGLISH)))
    }

    @Test fun bothOrdersRoundTripAndAcceptStrictIso() {
        val leapDate = LocalDate.of(2028, 2, 29)
        for (order in DateOrder.entries) {
            assertEquals(leapDate, order.parseInput(order.formatInput(leapDate)))
            assertEquals(leapDate, order.parseInput("2028-02-29"))
            assertNull(order.parseInput("2027-02-29"))
            assertNull(order.parseInput("1899-12-31"))
        }
        assertNull(DateOrder.DAY_FIRST.parseInput("04/31/2028"))
        assertNull(DateOrder.MONTH_FIRST.parseInput("31/04/2028"))
    }
}
