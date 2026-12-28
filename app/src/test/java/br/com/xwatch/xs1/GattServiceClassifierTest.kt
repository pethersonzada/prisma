package br.com.xwatch.xs1

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test

class GattServiceClassifierTest {
    @Test fun recognizesDeviceInformation() {
        assertEquals("Device Information", GattServiceClassifier.describe(
            UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")
        ))
    }

    @Test fun recognizesBatteryService() {
        assertEquals("Battery Service", GattServiceClassifier.describe(
            UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
        ))
    }

    @Test fun leavesVendorSpecificServiceUnclassified() {
        assertEquals("Serviço não classificado", GattServiceClassifier.describe(
            UUID.fromString("12345678-1234-5678-1234-56789abcdef0")
        ))
    }
}
