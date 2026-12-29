package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class IdoDeviceInfoTest {
    @Test fun comandoInformativoFixo() {
        assertArrayEquals(byteArrayOf(0x02, 0x01), IdoDeviceInfo.request)
    }
    @Test fun decodificaRespostaValida() {
        val info = IdoDeviceInfo.decode(byteArrayOf(2, 1, 0x14, 2, 17, 0, 2, 100))
        assertNotNull(info)
        assertEquals(0x0214, info!!.deviceId)
        assertEquals(17, info.firmwareCode)
        assertEquals(100, info.batteryPercent)
    }
    @Test fun ignoraRespostaNaoRelacionada() {
        assertNull(IdoDeviceInfo.decode(byteArrayOf(2, 5, 0, 0, 0, 0, 0, 80)))
        assertNull(IdoDeviceInfo.decode(byteArrayOf(3, 1, 0, 0, 0, 0, 0, 80)))
    }
    @Test fun rejeitaTruncamentoEPercentualInvalido() {
        assertNull(IdoDeviceInfo.decode(byteArrayOf(2, 1, 0)))
        assertNull(IdoDeviceInfo.decode(byteArrayOf(2, 1, 0, 0, 0, 0, 0, -1)))
    }
}
