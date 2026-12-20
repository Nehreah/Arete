package com.renea.arete_social.gui.tamagotchi

fun main() {
    var checks = 0
    fun verify(ok: Boolean) { check(ok); checks++ }
    val expectedFront = listOf(0, 1, 2, 3, 2, 3, 4, 0)
    val expectedOther = listOf(0, 1, 2, 3, 2, 3, 1, 0)
    for (frame in -100..100) {
        verify(MichiBodyMotion.chewPose(frame, true) == expectedFront[frame.coerceIn(0, 7)])
        verify(MichiBodyMotion.chewPose(frame, false) == expectedOther[frame.coerceIn(0, 7)])
    }
    var lastDirection = 0
    for (i in 0..10000) {
        val p = i / 10000f
        val entering = MichiBodyMotion.bedPose(p, false)
        val leaving = MichiBodyMotion.bedPose(p, true)
        verify(entering.direction.ordinal >= lastDirection)
        verify(entering.direction.ordinal - lastDirection <= 1)
        lastDirection = entering.direction.ordinal
        verify(entering.walkFrame == null || entering.walkFrame in 0..3)
        verify((entering.walkFrame != null) == (p > 0f && p < .82f))
        verify(leaving.direction == MichiBodyMotion.Direction.SOUTH)
        verify(leaving.walkFrame == null || leaving.walkFrame in 0..3)
        verify((leaving.walkFrame != null) == (p > 0f && p < 1f))
    }
    verify(MichiBodyMotion.bedPose(0f, false) == MichiBodyMotion.BedPose(MichiBodyMotion.Direction.NORTH, null))
    verify(MichiBodyMotion.bedPose(.88f, false) == MichiBodyMotion.BedPose(MichiBodyMotion.Direction.EAST, null))
    verify(MichiBodyMotion.bedPose(1f, false) == MichiBodyMotion.BedPose(MichiBodyMotion.Direction.SOUTH, null))
    for (p in listOf(Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, -1f))
        verify(MichiBodyMotion.bedPose(p, false) == MichiBodyMotion.bedPose(0f, false))
    verify(MichiBodyMotion.bedPose(2f, false) == MichiBodyMotion.bedPose(1f, false))
    for ((id, expectedDuration) in listOf("bowl" to 6400L, "sun_food" to 7680L)) {
        val timeline = checkNotNull(HabitatInteractionTimeline.forProp(id))
        verify(timeline.durationMs == expectedDuration)
        for (front in listOf(true,false)) {
            val poses = timeline.frames.map { MichiBodyMotion.chewPose(it, front) }
            verify(poses.first() == 0 && poses.last() == 0)
            verify(poses.subList(2,poses.size-2).chunked(4).all { it == listOf(2,3,2,3) })
            verify(poses[poses.size-2] == if (front) 4 else 1)
        }
    }
    verify(BedMotion.ENTRY_MS == 650 && BedMotion.EXIT_MS == 650 && BedMotion.WAKE_POSE_MS == 480L)
    println("$checks comprobaciones de secuencias corporales y duraciones superadas")
}
