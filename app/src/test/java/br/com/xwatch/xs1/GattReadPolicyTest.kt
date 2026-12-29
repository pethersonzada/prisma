package br.com.xwatch.xs1

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class GattReadPolicyTest {
    private fun uuid(id: String) = UUID.fromString("0000$id-0000-1000-8000-00805f9b34fb")
    @Test fun permitsOnlyReadEnabledCharacteristicsInTheExpectedService() {
        assertTrue(GattReadPolicy.allows(uuid("180f"), uuid("2a19"), true))
        assertFalse(GattReadPolicy.allows(uuid("180f"), uuid("2a19"), false))
        assertFalse(GattReadPolicy.allows(uuid("1800"), uuid("2a19"), true))
        assertFalse(GattReadPolicy.allows(uuid("0af0"), uuid("0af7"), true))
        assertTrue(GattReadPolicy.allows(uuid("180a"), uuid("2a29"), true))
        assertFalse(GattReadPolicy.allows(uuid("0af0"), uuid("2a29"), true))
        assertFalse(GattReadPolicy.allows(uuid("180a"), uuid("2a29"), false))
    }
    @Test fun deviceInformationReadsRequireExactServiceAndReadProperty() {
        for (id in listOf("2a29", "2a24", "2a27", "2a26", "2a28")) {
            assertTrue(GattReadPolicy.allows(uuid("180a"), uuid(id), true))
            assertFalse(GattReadPolicy.allows(uuid("180a"), uuid(id), false))
            assertFalse(GattReadPolicy.allows(uuid("0af0"), uuid(id), true))
        }
        assertFalse(GattReadPolicy.allows(uuid("180a"), uuid("2a25"), true))
        assertEquals(8, GattReadPolicy.approvedCharacteristics().distinct().size)
    }
    @Test fun ordersSafeReadsPredictably() {
        assertTrue(GattReadPolicy.order(uuid("1800"), uuid("2a00")) < GattReadPolicy.order(uuid("180f"), uuid("2a19")))
    }
    @Test fun approvedListExcludesVendorCharacteristics() {
        assertEquals(8, GattReadPolicy.approvedCharacteristics().size)
        assertFalse(GattReadPolicy.approvedCharacteristics().any { it.first == uuid("0af0") })
    }
}
