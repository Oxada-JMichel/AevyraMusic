package com.aevyra.music
fun main() {
    check(formatTime(-1)=="0:00"); check(formatTime(125000)=="2:05"); check(formatTime(3600000)=="60:00")
    check(remainingMinutes(100,100)==0L); check(remainingMinutes(60000,0)==1L); check(remainingMinutes(60001,0)==2L)
    check(nextSpeed(1f)==1.25f); check(nextSpeed(2f)==0.75f); check(nextSpeed(3f)==0.75f)
    println("9 comprobaciones de lógica superadas")
}
