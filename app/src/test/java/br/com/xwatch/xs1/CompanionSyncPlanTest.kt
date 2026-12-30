package br.com.xwatch.xs1

import org.junit.Assert.*
import org.junit.Test

class CompanionSyncPlanTest {
    @Test fun ordersAllStepsAndRejectsOutOfOrderCompletion() {
        val plan=CompanionSyncPlan(includeTime=true,includeHistory=true)
        assertEquals(CompanionSyncPlan.Step.STANDARD_BATTERY,plan.current)
        plan.complete(CompanionSyncPlan.Step.STANDARD_BATTERY)
        assertEquals(CompanionSyncPlan.Step.BATTERY,plan.current)
        assertThrows(IllegalStateException::class.java){plan.complete(CompanionSyncPlan.Step.HISTORY)}
        plan.complete(CompanionSyncPlan.Step.BATTERY)
        plan.complete(CompanionSyncPlan.Step.INFO)
        assertEquals(CompanionSyncPlan.Step.TIME,plan.current)
        plan.complete(CompanionSyncPlan.Step.TIME)
        assertEquals(CompanionSyncPlan.Step.ACTIVITY,plan.current)
        plan.complete(CompanionSyncPlan.Step.ACTIVITY)
        assertEquals(CompanionSyncPlan.Step.HISTORY,plan.current)
        assertTrue(plan.progress.endsWith("6/6"))
        plan.complete(CompanionSyncPlan.Step.HISTORY)
        assertNull(plan.current)
    }
    @Test fun noAutomaticBindOrUnavailableHistory() {
        val plan=CompanionSyncPlan(includeTime=false,includeHistory=false)
        assertEquals(listOf(CompanionSyncPlan.Step.STANDARD_BATTERY,CompanionSyncPlan.Step.BATTERY,CompanionSyncPlan.Step.INFO,CompanionSyncPlan.Step.ACTIVITY),plan.steps)
    }
    @Test fun optionalFailureContinuesAndReportsPartial() {
        val plan=CompanionSyncPlan(false,false)
        plan.complete(CompanionSyncPlan.Step.STANDARD_BATTERY)
        plan.complete(CompanionSyncPlan.Step.BATTERY,false)
        assertEquals(CompanionSyncPlan.Step.INFO,plan.current)
        plan.complete(CompanionSyncPlan.Step.INFO)
        plan.complete(CompanionSyncPlan.Step.ACTIVITY)
        assertFalse(plan.successful)
        assertTrue(plan.summary.contains("Bateria detalhada"))
    }
    @Test fun alarmsAndRestartAreStrictlyAllowed() {
        for(slot in 0 until 5){
            assertTrue(IdoControlProtocol.allowed(IdoControlProtocol.alarm(slot,true,7,30,127)))
        }
        assertThrows(IllegalArgumentException::class.java){IdoControlProtocol.alarm(5,true,7,30)}
        assertFalse(IdoControlProtocol.allowed(byteArrayOf(3,2,5,0xAA.toByte(),0,7,30,127,0)))
        assertTrue(IdoControlProtocol.allowed(IdoControlProtocol.restart()))
        assertArrayEquals(byteArrayOf(0xF0.toByte(),1),IdoControlProtocol.restart())
        assertFalse(IdoControlProtocol.allowed(byteArrayOf(0xF0.toByte(),2)))
    }
    @Test fun rememberedDeviceTimeAndUnbindRemainSingleAttempt() {
        val session=IdoEntrySession()
        assertTrue(session.startRememberedTime())
        assertFalse(session.startRememberedTime())
        assertTrue(session.startRememberedUnbind())
        assertFalse(session.startRememberedUnbind())
    }
    @Test fun nativeMetricWidthsMustMatchExactly() {
        val header=ByteArray(25).apply{this[0]=0xEA.toByte();this[1]=7;this[2]=12;this[3]=29}
        val type=IdoHealthV3.Type.HR
        val minute=IdoHealthV3.metrics(IdoHealthV3.Block(type,2,header,byteArrayOf(70,80)))
        assertEquals(listOf(0,60),minute.map{it.secondOfDay})
        val indexed=IdoHealthV3.metrics(IdoHealthV3.Block(type,2,header,byteArrayOf(1,0,70,3,0,80)))
        assertEquals(listOf(60,180),indexed.map{it.secondOfDay})
        assertThrows(IllegalArgumentException::class.java){IdoHealthV3.metrics(IdoHealthV3.Block(type,2,header,ByteArray(5)))}
    }
}

