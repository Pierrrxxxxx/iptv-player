package com.example.iptvplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerVolumeTest {

    @Test
    fun gainStepsDescendToMinimumAndRiseBackToMaximum() {
        var gain = PlayerVolumeGain.MAX_GAIN
        val visited = mutableListOf(gain)
        repeat(PlayerVolumeGain.LEVELS.size + 2) {
            val next = PlayerVolumeGain.nextLower(gain)
            if (next != gain) {
                visited += next
                gain = next
            }
        }
        assertEquals(PlayerVolumeGain.LEVELS.toList(), visited)
        assertEquals(PlayerVolumeGain.MIN_GAIN, gain, 0.0001f)

        repeat(PlayerVolumeGain.LEVELS.size + 2) {
            gain = PlayerVolumeGain.nextHigher(gain)
        }
        assertEquals(PlayerVolumeGain.MAX_GAIN, gain, 0.0001f)
        assertFalse(PlayerVolumeGain.isReduced(gain))
        assertTrue(PlayerVolumeGain.isReduced(PlayerVolumeGain.nextLower(gain)))
        assertEquals(2, PlayerVolumeGain.percent(PlayerVolumeGain.MIN_GAIN))
        assertEquals(52, PlayerVolumeGain.percent(0.52f))
    }

    @Test
    fun sanitizeClampsInvalidGain() {
        assertEquals(PlayerVolumeGain.MAX_GAIN, PlayerVolumeGain.sanitize(Float.NaN), 0.0001f)
        assertEquals(PlayerVolumeGain.MAX_GAIN, PlayerVolumeGain.sanitize(5f), 0.0001f)
        assertEquals(PlayerVolumeGain.MIN_GAIN, PlayerVolumeGain.sanitize(0f), 0.0001f)
        assertEquals(PlayerVolumeGain.MIN_GAIN, PlayerVolumeGain.sanitize(-1f), 0.0001f)
    }

    @Test
    fun systemVolumeChangesFirstUntilLowestAudibleStep() {
        val lower = computePlaybackVolumeStep(
            raise = false,
            systemVolume = 5,
            minAudibleVolume = 1,
            maxVolume = 15,
            gain = 1f,
        )
        assertEquals(VolumeSystemAction.LOWER, lower.systemAction)
        assertEquals(1f, lower.gain, 0.0001f)

        val raise = computePlaybackVolumeStep(
            raise = true,
            systemVolume = 5,
            minAudibleVolume = 1,
            maxVolume = 15,
            gain = 1f,
        )
        assertEquals(VolumeSystemAction.RAISE, raise.systemAction)
        assertEquals(1f, raise.gain, 0.0001f)
    }

    @Test
    fun lowestAudibleStepExtendsIntoFineGain() {
        val lower = computePlaybackVolumeStep(
            raise = false,
            systemVolume = 1,
            minAudibleVolume = 1,
            maxVolume = 15,
            gain = 1f,
        )
        assertEquals(VolumeSystemAction.NONE, lower.systemAction)
        assertEquals(0.72f, lower.gain, 0.0001f)

        val raise = computePlaybackVolumeStep(
            raise = true,
            systemVolume = 1,
            minAudibleVolume = 1,
            maxVolume = 15,
            gain = 0.52f,
        )
        assertEquals(VolumeSystemAction.NONE, raise.systemAction)
        assertEquals(0.72f, raise.gain, 0.0001f)
    }

    @Test
    fun raisesSystemAgainAfterGainReturnsToMaximum() {
        val step = computePlaybackVolumeStep(
            raise = true,
            systemVolume = 1,
            minAudibleVolume = 1,
            maxVolume = 15,
            gain = 0.72f,
        )
        assertEquals(VolumeSystemAction.NONE, step.systemAction)
        assertEquals(1f, step.gain, 0.0001f)

        val nextUp = computePlaybackVolumeStep(
            raise = true,
            systemVolume = 1,
            minAudibleVolume = 1,
            maxVolume = 15,
            gain = 1f,
        )
        assertEquals(VolumeSystemAction.RAISE, nextUp.systemAction)
    }

    @Test
    fun minimumGainThenVolumeDownMutesSystem() {
        val atMin = computePlaybackVolumeStep(
            raise = false,
            systemVolume = 1,
            minAudibleVolume = 1,
            maxVolume = 15,
            gain = PlayerVolumeGain.MIN_GAIN,
        )
        assertEquals(VolumeSystemAction.LOWER, atMin.systemAction)
        assertEquals(PlayerVolumeGain.MIN_GAIN, atMin.gain, 0.0001f)
    }

    @Test
    fun mutedSystemRaisesBackBeforeChangingGain() {
        val unmute = computePlaybackVolumeStep(
            raise = true,
            systemVolume = 0,
            minAudibleVolume = 1,
            maxVolume = 15,
            gain = 0.19f,
        )
        assertEquals(VolumeSystemAction.RAISE, unmute.systemAction)
        assertEquals(0.19f, unmute.gain, 0.0001f)

        val noopDown = computePlaybackVolumeStep(
            raise = false,
            systemVolume = 0,
            minAudibleVolume = 1,
            maxVolume = 15,
            gain = 0.19f,
        )
        assertEquals(VolumeSystemAction.NONE, noopDown.systemAction)
        assertEquals(0.19f, noopDown.gain, 0.0001f)
    }

    @Test
    fun streamMinVolumeIsRespected() {
        assertEquals(1, lowestAudibleSystemVolume(0))
        assertEquals(1, lowestAudibleSystemVolume(1))
        assertEquals(2, lowestAudibleSystemVolume(2))

        val lower = computePlaybackVolumeStep(
            raise = false,
            systemVolume = 2,
            minAudibleVolume = 2,
            maxVolume = 15,
            gain = 1f,
        )
        assertEquals(VolumeSystemAction.NONE, lower.systemAction)
        assertEquals(0.72f, lower.gain, 0.0001f)
    }
}
