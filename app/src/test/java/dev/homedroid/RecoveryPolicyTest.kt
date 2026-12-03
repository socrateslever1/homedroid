package dev.homedroid
import org.junit.Assert.*
import org.junit.Test

class RecoveryPolicyTest {
    @Test fun waitsForGraceAndThreeSpacedFailures() {
        val p = RecoveryPolicy()
        val t = 120_000L
        assertFalse(p.observe("ntfy",t-1,t-1,false,true))
        assertFalse(p.observe("ntfy",t,t,false,true))
        assertFalse(p.observe("ntfy",t+1,t+1,false,true))
        assertFalse(p.observe("ntfy",t+15_000,t+15_000,false,true))
        assertTrue(p.observe("ntfy",t+30_000,t+30_000,false,true))
        assertFalse(p.observe("ntfy",t+45_000,t+45_000,false,true))
    }
    @Test fun healthyUnknownDisabledAndDatabaseNeverRestart() {
        val p = RecoveryPolicy()
        for (i in 0..20) {
            val t=120_000L+i*15_000L
            assertFalse(p.observe("postgres",t,t,false,true))
            assertFalse(p.observe("ntfy",t,t,false,false))
            assertFalse(p.observe("mosquitto",t,t,if(i%2==0) false else null,true))
        }
    }
    @Test fun capsAttemptsAcrossResetAndCooldown() {
        val p = RecoveryPolicy()
        for (i in 0..2) {
            val t=120_000L+i*RecoveryPolicy.COOLDOWN+i*30_000L
            assertFalse(p.observe("radicale",t,t,false,true))
            assertFalse(p.observe("radicale",t+15_000,t+15_000,false,true))
            assertTrue(p.observe("radicale",t+30_000,t+30_000,false,true))
            p.resetFailures()
        }
        for(i in 0..5) {
            val t=3_000_000L+i*15_000L
            assertFalse(p.observe("radicale",t,t,false,true))
        }
    }
    @Test fun deviceThresholds() {
        assertEquals(setOf(DeviceWarnings.Kind.HEAT,DeviceWarnings.Kind.BATTERY,DeviceWarnings.Kind.STORAGE,DeviceWarnings.Kind.MEMORY),
            DeviceWarnings.detect(45f,15,false,512,80,1000))
        assertTrue(DeviceWarnings.detect(30f,-1,false,2000,500,1000).isEmpty())
        assertTrue(DeviceWarnings.detect(30f,10,true,2000,500,1000).isEmpty())
    }
}
