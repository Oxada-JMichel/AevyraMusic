package com.aevyra.music
import org.junit.Assert.assertEquals
import org.junit.Test
class PlayerMathTest {
    @Test fun formatting() { assertEquals("0:00",formatTime(-1)); assertEquals("2:05",formatTime(125000)); assertEquals("60:00",formatTime(3600000)) }
    @Test fun timer() { assertEquals(0L,remainingMinutes(100,100)); assertEquals(1L,remainingMinutes(60000,0)); assertEquals(2L,remainingMinutes(60001,0)) }
    @Test fun speed() { assertEquals(1.25f,nextSpeed(1f),0f); assertEquals(0.75f,nextSpeed(2f),0f); assertEquals(0.75f,nextSpeed(3f),0f) }
}
