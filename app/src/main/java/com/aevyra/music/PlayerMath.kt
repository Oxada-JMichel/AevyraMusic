package com.aevyra.music
import java.util.Locale
internal fun formatTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0)/1000
    return String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60)
}
internal fun remainingMinutes(deadline: Long, now: Long): Long = if(deadline<=now) 0 else (deadline-now-1)/60000+1
internal fun nextSpeed(speed: Float): Float {
    val speeds=listOf(0.75f,1f,1.25f,1.5f,2f)
    return speeds[(speeds.indexOf(speed)+1)%speeds.size]
}
