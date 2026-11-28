package app.kompaktfit.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BleSensorRepositoryTest {
    @Test
    fun parsesEightAndSixteenBitHeartRatePayloads() {
        assertEquals(82, BleSensorRepository.parseHeartRate(byteArrayOf(0, 82)))
        assertEquals(200, BleSensorRepository.parseHeartRate(byteArrayOf(1, 200.toByte(), 0)))
    }

    @Test
    fun rejectsMalformedOrImplausibleHeartRatePayloads() {
        assertNull(BleSensorRepository.parseHeartRate(byteArrayOf(0)))
        assertNull(BleSensorRepository.parseHeartRate(byteArrayOf(0, 10)))
    }

    @Test
    fun parsesRscCadence() {
        assertEquals(176, BleSensorRepository.parseCadence(byteArrayOf(1, 0, 0, 176.toByte())))
        assertEquals(0, BleSensorRepository.parseCadence(byteArrayOf(0, 0, 0, 0)))
    }
}
