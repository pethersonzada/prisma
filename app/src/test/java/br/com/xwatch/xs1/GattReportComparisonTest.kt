package br.com.xwatch.xs1

import org.junit.Assert.assertEquals
import org.junit.Test

class GattReportComparisonTest {
    private val battery = "0000180f-0000-1000-8000-00805f9b34fb"
    private val gap = "00001800-0000-1000-8000-00805f9b34fb"

    @Test fun comparesObservedServicesIgnoringDuplicatesAndCase() {
        val old = "Serviço: ${battery.uppercase()} | Battery\nServiço: $battery | Battery"
        val current = "Serviço: $gap | GAP"
        assertEquals(setOf(gap) to setOf(battery), GattReportComparison.compare(old, current))
    }

    @Test fun doesNotInterpretOtherUuidsAsServices() {
        assertEquals(emptySet<String>(), GattReportComparison.services("Característica: $gap | READ"))
    }
    @Test fun recognizesIndentedServiceLines() {
        assertEquals(setOf(battery), GattReportComparison.services("  Serviço: $battery | Battery"))
    }
}
