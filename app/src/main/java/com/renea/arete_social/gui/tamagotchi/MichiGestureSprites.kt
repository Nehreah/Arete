package com.renea.arete_social.gui.tamagotchi

import com.renea.arete_social.R
import com.renea.arete_social.feature.tamagotchi.model.PetMood
import com.renea.arete_social.feature.tamagotchi.model.PetStage

internal fun PetMood.gestureMood() = when (this) {
    PetMood.NORMAL -> MichiGestureMood.NEUTRAL
    PetMood.FELIZ -> MichiGestureMood.HAPPY
    PetMood.CANSADO -> MichiGestureMood.TIRED
    else -> MichiGestureMood.BLOCKED
}

internal fun michiGestureSprite(stage: PetStage, facing: HabitatFacing, mood: PetMood, pose: MichiGesturePose): Int? {
    val variant = when (mood.gestureMood()) {
        MichiGestureMood.NEUTRAL -> when (pose) {
            MichiGesturePose.EAR -> 0
            MichiGesturePose.TAIL -> 1
            MichiGesturePose.DROWSY -> 2
        }
        MichiGestureMood.HAPPY -> when (pose) {
            MichiGesturePose.EAR -> 3
            MichiGesturePose.TAIL -> 4
            else -> return null
        }
        MichiGestureMood.TIRED -> if (pose == MichiGesturePose.DROWSY) 5 else return null
        MichiGestureMood.BLOCKED -> return null
    }
    return when (stage) {
        PetStage.BEBE -> when (variant) {
            0 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_bebe_gesture_ear_south
                HabitatFacing.EAST -> R.drawable.michi_bebe_gesture_ear_east
                HabitatFacing.WEST -> R.drawable.michi_bebe_gesture_ear_west
                HabitatFacing.NORTH -> R.drawable.michi_bebe_gesture_ear_north
            }
            1 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_bebe_gesture_tail_south
                HabitatFacing.EAST -> R.drawable.michi_bebe_gesture_tail_east
                HabitatFacing.WEST -> R.drawable.michi_bebe_gesture_tail_west
                HabitatFacing.NORTH -> null
            }
            2 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_bebe_gesture_drowsy_south
                HabitatFacing.EAST -> R.drawable.michi_bebe_gesture_drowsy_east
                HabitatFacing.WEST -> R.drawable.michi_bebe_gesture_drowsy_west
                HabitatFacing.NORTH -> null
            }
            3 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_bebe_gesture_happy_ear_south
                HabitatFacing.EAST -> R.drawable.michi_bebe_gesture_happy_ear_east
                HabitatFacing.WEST -> R.drawable.michi_bebe_gesture_happy_ear_west
                HabitatFacing.NORTH -> R.drawable.michi_bebe_gesture_happy_ear_north
            }
            4 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_bebe_gesture_happy_tail_south
                HabitatFacing.EAST -> R.drawable.michi_bebe_gesture_happy_tail_east
                HabitatFacing.WEST -> R.drawable.michi_bebe_gesture_happy_tail_west
                HabitatFacing.NORTH -> null
            }
            5 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_bebe_gesture_tired_drowsy_south
                HabitatFacing.EAST -> R.drawable.michi_bebe_gesture_tired_drowsy_east
                HabitatFacing.WEST -> R.drawable.michi_bebe_gesture_tired_drowsy_west
                HabitatFacing.NORTH -> null
            }
            else -> null
        }
        PetStage.NINO -> when (variant) {
            0 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_nino_gesture_ear_south
                HabitatFacing.EAST -> R.drawable.michi_nino_gesture_ear_east
                HabitatFacing.WEST -> R.drawable.michi_nino_gesture_ear_west
                HabitatFacing.NORTH -> R.drawable.michi_nino_gesture_ear_north
            }
            1 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_nino_gesture_tail_south
                HabitatFacing.EAST -> R.drawable.michi_nino_gesture_tail_east
                HabitatFacing.WEST -> R.drawable.michi_nino_gesture_tail_west
                HabitatFacing.NORTH -> null
            }
            2 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_nino_gesture_drowsy_south
                HabitatFacing.EAST -> R.drawable.michi_nino_gesture_drowsy_east
                HabitatFacing.WEST -> R.drawable.michi_nino_gesture_drowsy_west
                HabitatFacing.NORTH -> null
            }
            3 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_nino_gesture_happy_ear_south
                HabitatFacing.EAST -> R.drawable.michi_nino_gesture_happy_ear_east
                HabitatFacing.WEST -> R.drawable.michi_nino_gesture_happy_ear_west
                HabitatFacing.NORTH -> R.drawable.michi_nino_gesture_happy_ear_north
            }
            4 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_nino_gesture_happy_tail_south
                HabitatFacing.EAST -> R.drawable.michi_nino_gesture_happy_tail_east
                HabitatFacing.WEST -> R.drawable.michi_nino_gesture_happy_tail_west
                HabitatFacing.NORTH -> null
            }
            5 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_nino_gesture_tired_drowsy_south
                HabitatFacing.EAST -> R.drawable.michi_nino_gesture_tired_drowsy_east
                HabitatFacing.WEST -> R.drawable.michi_nino_gesture_tired_drowsy_west
                HabitatFacing.NORTH -> null
            }
            else -> null
        }
        PetStage.ADULTO -> when (variant) {
            0 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_adult_gesture_ear_south
                HabitatFacing.EAST -> R.drawable.michi_adult_gesture_ear_east
                HabitatFacing.WEST -> R.drawable.michi_adult_gesture_ear_west
                HabitatFacing.NORTH -> R.drawable.michi_adult_gesture_ear_north
            }
            1 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_adult_gesture_tail_south
                HabitatFacing.EAST -> R.drawable.michi_adult_gesture_tail_east
                HabitatFacing.WEST -> R.drawable.michi_adult_gesture_tail_west
                HabitatFacing.NORTH -> null
            }
            2 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_adult_gesture_drowsy_south
                HabitatFacing.EAST -> R.drawable.michi_adult_gesture_drowsy_east
                HabitatFacing.WEST -> R.drawable.michi_adult_gesture_drowsy_west
                HabitatFacing.NORTH -> null
            }
            3 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_adult_gesture_happy_ear_south
                HabitatFacing.EAST -> R.drawable.michi_adult_gesture_happy_ear_east
                HabitatFacing.WEST -> R.drawable.michi_adult_gesture_happy_ear_west
                HabitatFacing.NORTH -> R.drawable.michi_adult_gesture_happy_ear_north
            }
            4 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_adult_gesture_happy_tail_south
                HabitatFacing.EAST -> R.drawable.michi_adult_gesture_happy_tail_east
                HabitatFacing.WEST -> R.drawable.michi_adult_gesture_happy_tail_west
                HabitatFacing.NORTH -> null
            }
            5 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_adult_gesture_tired_drowsy_south
                HabitatFacing.EAST -> R.drawable.michi_adult_gesture_tired_drowsy_east
                HabitatFacing.WEST -> R.drawable.michi_adult_gesture_tired_drowsy_west
                HabitatFacing.NORTH -> null
            }
            else -> null
        }
        PetStage.ANCIANO -> when (variant) {
            0 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_anciano_gesture_ear_south
                HabitatFacing.EAST -> R.drawable.michi_anciano_gesture_ear_east
                HabitatFacing.WEST -> R.drawable.michi_anciano_gesture_ear_west
                HabitatFacing.NORTH -> R.drawable.michi_anciano_gesture_ear_north
            }
            1 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_anciano_gesture_tail_south
                HabitatFacing.EAST -> R.drawable.michi_anciano_gesture_tail_east
                HabitatFacing.WEST -> R.drawable.michi_anciano_gesture_tail_west
                HabitatFacing.NORTH -> null
            }
            2 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_anciano_gesture_drowsy_south
                HabitatFacing.EAST -> R.drawable.michi_anciano_gesture_drowsy_east
                HabitatFacing.WEST -> R.drawable.michi_anciano_gesture_drowsy_west
                HabitatFacing.NORTH -> null
            }
            3 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_anciano_gesture_happy_ear_south
                HabitatFacing.EAST -> R.drawable.michi_anciano_gesture_happy_ear_east
                HabitatFacing.WEST -> R.drawable.michi_anciano_gesture_happy_ear_west
                HabitatFacing.NORTH -> R.drawable.michi_anciano_gesture_happy_ear_north
            }
            4 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_anciano_gesture_happy_tail_south
                HabitatFacing.EAST -> R.drawable.michi_anciano_gesture_happy_tail_east
                HabitatFacing.WEST -> R.drawable.michi_anciano_gesture_happy_tail_west
                HabitatFacing.NORTH -> null
            }
            5 -> when (facing) {
                HabitatFacing.SOUTH -> R.drawable.michi_anciano_gesture_tired_drowsy_south
                HabitatFacing.EAST -> R.drawable.michi_anciano_gesture_tired_drowsy_east
                HabitatFacing.WEST -> R.drawable.michi_anciano_gesture_tired_drowsy_west
                HabitatFacing.NORTH -> null
            }
            else -> null
        }
        else -> null
    }
}
