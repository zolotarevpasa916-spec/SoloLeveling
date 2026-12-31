package com.doxy.sololeveling

import org.junit.Assert.*
import org.junit.Test

class PoseEngineTest {
    private fun counter() = SquatCounter(Calibration(.8f, .55f, 175f))
    @Test fun angleIsRight() {
        assertEquals(90f, angle(Joint(1f,0f,1f),Joint(0f,0f,1f),Joint(0f,1f,1f)), .01f)
    }
    @Test fun countsCompleteRepOnly() {
        val c = counter()
        repeat(15) { c.observe(175f) }
        repeat(15) { c.observe(90f) }
        assertEquals(0,c.reps)
        repeat(15) { c.observe(175f) }
        assertEquals(1,c.reps)
        repeat(15) { c.observe(175f) }
        assertEquals(1,c.reps)
    }
    @Test fun lossCancelsPartialRep() {
        val c = counter()
        repeat(15) { c.observe(175f) }
        repeat(15) { c.observe(90f) }
        c.lost()
        repeat(15) { c.observe(175f) }
        assertEquals(0,c.reps)
    }
    @Test fun rejectsInitialBentPose() {
        val c = counter()
        repeat(15) { c.observe(90f) }
        repeat(15) { c.observe(175f) }
        assertEquals(0,c.reps)
    }
}
