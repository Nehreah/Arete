package com.renea.arete_social.gui.tamagotchi
import com.renea.arete_social.R
import com.renea.arete_social.feature.tamagotchi.model.PetMood
import com.renea.arete_social.feature.tamagotchi.model.PetStage

fun main() {
    val allIds = R.drawable::class.java.fields.filter { it.type == Int::class.javaPrimitiveType }.associate { it.name to it.getInt(null) }
    val stageNames = mapOf(PetStage.BEBE to "bebe", PetStage.NINO to "nino", PetStage.ADULTO to "adult", PetStage.ANCIANO to "anciano")
    val seen = mutableSetOf<Int>()
    var count = 0
    for (stage in PetStage.entries) for (direction in HabitatFacing.entries) for (mood in PetMood.entries) for (pose in MichiGesturePose.entries) {
        val token = when (mood) {
            PetMood.NORMAL -> pose.name.lowercase()
            PetMood.FELIZ -> if (pose != MichiGesturePose.DROWSY) "happy_${pose.name.lowercase()}" else null
            PetMood.CANSADO -> if (pose == MichiGesturePose.DROWSY) "tired_drowsy" else null
            else -> null
        }
        val expected = if (stage in stageNames && token != null && (direction != HabitatFacing.NORTH || pose == MichiGesturePose.EAR))
            allIds.getValue("michi_${stageNames.getValue(stage)}_gesture_${token}_${direction.name.lowercase()}") else null
        val actual = michiGestureSprite(stage,direction,mood,pose)
        check(actual == expected) { "$stage $direction $mood $pose: $actual != $expected" }
        if (actual != null) seen += actual
        count++
    }
    check(seen == allIds.values.toSet())
    println("$count combinaciones del selector Kotlin verificadas con R y tipos de entorno simulados; ${seen.size} recursos alcanzables")
}
