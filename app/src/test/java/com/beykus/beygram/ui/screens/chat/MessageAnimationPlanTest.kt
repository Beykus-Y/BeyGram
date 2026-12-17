package com.beykus.beygram.ui.screens.chat

import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.LayoutDirection
import com.beykus.beygram.data.appearance.MessageAnimationConfig
import com.beykus.beygram.data.appearance.MessageAnimationDirection
import com.beykus.beygram.data.appearance.MessageAnimationEasing
import com.beykus.beygram.data.appearance.MessageAnimationMotionDirection
import com.beykus.beygram.data.appearance.MessageAnimationPreset
import com.beykus.beygram.data.appearance.MessageAnimationTuning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageAnimationPlanTest {
    private fun direction(preset: MessageAnimationPreset, tuning: MessageAnimationTuning = MessageAnimationTuning()) =
        MessageAnimationDirection(preset, tuning)

    @Test fun noneHasNoPlan() {
        assertNull(messageAnimationPlan(direction(MessageAnimationPreset.None), outgoing = true))
    }

    @Test fun disabledOrAlreadyShownMessagesHaveNoPlan() {
        val config = MessageAnimationConfig(sent = direction(MessageAnimationPreset.Slide))
        assertNull(messageAnimationPlan(config.copy(enabled = false), animate = true, outgoing = true))
        assertNull(messageAnimationPlan(config, animate = false, outgoing = true))
        assertNotNull(messageAnimationPlan(config, animate = true, outgoing = true))
    }

    @Test fun removedSystemAnimationsSkipTheEntrancePlan() {
        val config = MessageAnimationConfig(sent = direction(MessageAnimationPreset.Slide))
        assertNull(messageAnimationPlan(config, animate = true, outgoing = true, motionEnabled = false))
        assertNotNull(messageAnimationPlan(config, animate = true, outgoing = true, motionEnabled = true))
    }

    @Test fun defaultSettlesUpWithNoHorizontalTravelAndMakesTextOpaqueEarly() {
        val config = MessageAnimationConfig()
        val sent = messageAnimationPlan(config, animate = true, outgoing = true)!!
        val received = messageAnimationPlan(config, animate = true, outgoing = false)!!
        assertEquals(7.7f, sent.offsetYDp, 0.0001f)
        assertEquals(5.5f, received.offsetYDp, 0.0001f)
        assertEquals(0f, sent.offsetXDp, 0f)
        assertEquals(0f, received.offsetXDp, 0f)
        assertEquals(210, sent.durationMillis)
        assertEquals(185, received.durationMillis)
        assertEquals(MessageAnimationEasing.EaseOut, sent.easing)
        assertEquals(0.68f, sent.alphaCompletionProgress, 0f)
        assertEquals(0.68f, received.alphaCompletionProgress, 0f)
        val explicitFade = messageAnimationPlan(direction(MessageAnimationPreset.Fade), outgoing = true)!!
        assertEquals(0f, explicitFade.offsetYDp, 0f)
        assertEquals(1f, explicitFade.alphaCompletionProgress, 0f)
    }

    @Test fun fadeStartsTransparentAndSlightlySmaller() {
        val plan = messageAnimationPlan(
            direction(MessageAnimationPreset.Fade, MessageAnimationTuning(intensity = 0.5f, scale = 0.9f)),
            outgoing = false
        )!!
        assertEquals(0.55f, plan.alphaFrom, 0.0001f)
        assertEquals(0.95f, plan.scaleFrom, 0.0001f)
        assertEquals(0f, plan.offsetXDp, 0f)
    }

    @Test fun slideMovesSentFromTheRightAndReceivedFromTheLeft() {
        val tuning = MessageAnimationTuning(intensity = 0.5f, offsetDp = 20)
        val sent = messageAnimationPlan(direction(MessageAnimationPreset.Slide, tuning), outgoing = true)!!
        val received = messageAnimationPlan(direction(MessageAnimationPreset.Slide, tuning), outgoing = false)!!
        assertEquals(10f, sent.offsetXDp, 0f)
        assertEquals(-10f, received.offsetXDp, 0f)
        assertEquals(1f, sent.scaleFrom, 0f)
    }

    @Test fun directionOverrideReplacesTheMirroredSide() {
        val tuning = MessageAnimationTuning(intensity = 1f, offsetDp = 20, motionDirection = MessageAnimationMotionDirection.FromBottom)
        val plan = messageAnimationPlan(direction(MessageAnimationPreset.Slide, tuning), outgoing = true)!!
        assertEquals(0f, plan.offsetXDp, 0f)
        assertEquals(20f, plan.offsetYDp, 0f)
    }

    @Test fun springUsesTheConfiguredSpringinessAndKeepsOldDefaultDamping() {
        val defaultPlan = messageAnimationPlan(direction(MessageAnimationPreset.Spring), outgoing = true)!!
        assertEquals(0.82f, defaultPlan.springDampingRatio ?: 0f, 0.0001f)

        val bouncy = messageAnimationPlan(
            direction(MessageAnimationPreset.Spring, MessageAnimationTuning(springiness = 1f)), outgoing = true
        )!!
        val firm = messageAnimationPlan(
            direction(MessageAnimationPreset.Spring, MessageAnimationTuning(springiness = 0f)), outgoing = true
        )!!
        assertTrue((bouncy.springDampingRatio ?: 0f) < (firm.springDampingRatio ?: 0f))
    }

    @Test fun popStartsSmallerThanSpringAndOvershootsGently() {
        val tuning = MessageAnimationTuning(scale = 1f, intensity = 1f)
        val pop = messageAnimationPlan(direction(MessageAnimationPreset.Pop, tuning), outgoing = true)!!
        val spring = messageAnimationPlan(direction(MessageAnimationPreset.Spring, tuning), outgoing = true)!!
        assertTrue(pop.scaleFrom < spring.scaleFrom)
        assertTrue((pop.springDampingRatio ?: 0f) > 0.55f)
        assertTrue((pop.springDampingRatio ?: 1f) < 0.9f)
    }

    @Test fun popHonorsZeroIntensityForItsExtraScale() {
        val plan = messageAnimationPlan(
            direction(
                MessageAnimationPreset.Pop,
                MessageAnimationTuning(intensity = 0f, scale = 0.8f)
            ),
            outgoing = true
        )!!
        assertEquals(1f, plan.scaleFrom, 0f)
        assertEquals(1f, plan.alphaFrom, 0f)
        assertEquals(0f, plan.offsetXDp, 0f)
        assertEquals(0f, plan.offsetYDp, 0f)
    }

    @Test fun zeroIntensityRemovesEveryVisibleTransformForEveryPreset() {
        val tuning = MessageAnimationTuning(
            intensity = 0f,
            scale = 0.8f,
            offsetDp = 32,
            motionDirection = MessageAnimationMotionDirection.FromBottom
        )
        MessageAnimationPreset.entries
            .filter { it != MessageAnimationPreset.None && it != MessageAnimationPreset.ComposerLaunch }
            .forEach { preset ->
                val plan = messageAnimationPlan(direction(preset, tuning), outgoing = true)
                    ?: error("$preset should have a plan")
                assertEquals("$preset alpha", 1f, plan.alphaFrom, 0f)
                assertEquals("$preset scale", 1f, plan.scaleFrom, 0f)
                assertEquals("$preset offsetX", 0f, plan.offsetXDp, 0f)
                assertEquals("$preset offsetY", 0f, plan.offsetYDp, 0f)
                assertEquals("$preset rotationY", 0f, plan.rotationYDegrees, 0f)
                assertEquals("$preset rotationZ", 0f, plan.rotationZDegrees, 0f)
            }
    }

    @Test fun fixedDirectionPresetsIgnoreAHiddenOverrideFromAnotherPreset() {
        // The user picked FromTop for Slide, then switched to presets that expose no Direction control.
        val carried = MessageAnimationTuning(intensity = 1f, motionDirection = MessageAnimationMotionDirection.FromTop)
        val quickSent = messageAnimationPlan(direction(MessageAnimationPreset.Quick, carried), outgoing = true)!!
        val quickReceived = messageAnimationPlan(direction(MessageAnimationPreset.Quick, carried), outgoing = false)!!
        val tiltSent = messageAnimationPlan(direction(MessageAnimationPreset.Tilt, carried), outgoing = true)!!
        val tiltReceived = messageAnimationPlan(direction(MessageAnimationPreset.Tilt, carried), outgoing = false)!!
        val swaySent = messageAnimationPlan(direction(MessageAnimationPreset.Sway, carried), outgoing = true)!!
        val swayReceived = messageAnimationPlan(direction(MessageAnimationPreset.Sway, carried), outgoing = false)!!
        val composerFallback = messageAnimationPlan(direction(MessageAnimationPreset.ComposerLaunch, carried), outgoing = true)!!

        assertTrue(quickSent.offsetXDp > 0f)
        assertTrue(quickReceived.offsetXDp < 0f)
        assertTrue(tiltSent.rotationYDegrees > 0f)
        assertTrue(tiltReceived.rotationYDegrees < 0f)
        assertTrue(swaySent.rotationZDegrees > 0f)
        assertTrue(swayReceived.rotationZDegrees < 0f)
        assertTrue(composerFallback.offsetXDp > 0f)
        assertTrue(composerFallback.offsetYDp < 0f)
    }

    @Test fun directionAwarePresetsStillHonorTheVisibleOverride() {
        val tuning = MessageAnimationTuning(intensity = 1f, offsetDp = 20, motionDirection = MessageAnimationMotionDirection.FromTop)
        val slide = messageAnimationPlan(direction(MessageAnimationPreset.Slide, tuning), outgoing = true)!!
        assertEquals(0f, slide.offsetXDp, 0f)
        assertTrue(slide.offsetYDp < 0f)
    }

    @Test fun flowCombinesMirroredHorizontalAndUpwardMotion() {
        val tuning = MessageAnimationTuning(intensity = 1f, offsetDp = 20)
        val sent = messageAnimationPlan(direction(MessageAnimationPreset.Flow, tuning), outgoing = true)!!
        val received = messageAnimationPlan(direction(MessageAnimationPreset.Flow, tuning), outgoing = false)!!
        assertEquals(20f, sent.offsetXDp, 0f)
        assertEquals(-20f, received.offsetXDp, 0f)
        assertTrue(sent.offsetYDp < 0f)
        assertEquals(sent.offsetYDp, received.offsetYDp, 0f)
    }

    @Test fun driftMovesDiagonallyWithStrongDeceleration() {
        val plan = messageAnimationPlan(
            direction(MessageAnimationPreset.Drift, MessageAnimationTuning(intensity = 1f, offsetDp = 20)),
            outgoing = true
        )!!
        assertEquals(26f, plan.offsetXDp, 0f)
        assertEquals(-17f, plan.offsetYDp, 0f)
        assertEquals(MessageAnimationEasing.EaseOut, plan.easing)
    }

    @Test fun quickIsShorterAndSubtlerThanFade() {
        val quick = messageAnimationPlan(direction(MessageAnimationPreset.Quick), outgoing = true)!!
        val fade = messageAnimationPlan(direction(MessageAnimationPreset.Fade), outgoing = true)!!
        assertTrue(quick.durationMillis < fade.durationMillis)
        assertTrue(quick.alphaFrom > fade.alphaFrom)
    }

    @Test fun tiltAndSwayMirrorTheirRotations() {
        val tiltOut = messageAnimationPlan(direction(MessageAnimationPreset.Tilt), outgoing = true)!!
        val tiltIn = messageAnimationPlan(direction(MessageAnimationPreset.Tilt), outgoing = false)!!
        val swayOut = messageAnimationPlan(direction(MessageAnimationPreset.Sway), outgoing = true)!!
        val swayIn = messageAnimationPlan(direction(MessageAnimationPreset.Sway), outgoing = false)!!
        assertTrue(tiltOut.rotationYDegrees > 0f)
        assertTrue(tiltIn.rotationYDegrees < 0f)
        assertTrue(swayOut.rotationZDegrees > 0f)
        assertTrue(swayIn.rotationZDegrees < 0f)
    }

    @Test fun composerLaunchFallsBackToFlowForTheRow() {
        val config = MessageAnimationConfig(
            linkedDirections = false,
            sent = direction(MessageAnimationPreset.ComposerLaunch),
            received = direction(MessageAnimationPreset.Slide)
        )
        val plan = messageAnimationPlan(config, animate = true, outgoing = true)!!
        assertEquals(-2.31f, plan.offsetYDp, 0.0001f)
        // Incoming is not touched by the outgoing-only preset.
        assertEquals(-6.6f, messageAnimationPlan(config, animate = true, outgoing = false)!!.offsetXDp, 0.0001f)
    }

    @Test fun composerLaunchFallbackIgnoresHiddenTuningExceptSpeed() {
        val hidden = MessageAnimationTuning(
            speed = 1.5f,
            intensity = 0f,
            offsetDp = 0,
            scale = 0.8f,
            easing = MessageAnimationEasing.Linear,
            springiness = 1f,
            motionDirection = MessageAnimationMotionDirection.FromTop
        )
        val plan = messageAnimationPlan(direction(MessageAnimationPreset.ComposerLaunch, hidden), outgoing = true)!!
        // Standard Flow defaults are restored, so the fallback stays visible and mirrored; only Speed is kept.
        assertEquals(0.725f, plan.alphaFrom, 0.0001f)
        assertTrue(plan.scaleFrom < 1f)
        assertTrue(plan.offsetXDp > 0f)
        assertTrue(plan.offsetYDp < 0f)
        assertEquals(MessageAnimationEasing.Smooth, plan.easing)
    }

    @Test fun customCombinesScaleOffsetAndFade() {
        val plan = messageAnimationPlan(
            direction(MessageAnimationPreset.Custom, MessageAnimationTuning(intensity = 1f, offsetDp = 8, scale = 0.8f)),
            outgoing = false
        )!!
        assertEquals(0.1f, plan.alphaFrom, 0.0001f)
        assertEquals(0.8f, plan.scaleFrom, 0.0001f)
        assertEquals(-8f, plan.offsetXDp, 0f)
    }

    @Test fun speedShortensTheEntranceAndIsBounded() {
        val slow = messageAnimationPlan(direction(MessageAnimationPreset.Fade, MessageAnimationTuning(speed = 1f)), outgoing = true)!!
        val fast = messageAnimationPlan(direction(MessageAnimationPreset.Fade, MessageAnimationTuning(speed = 2f)), outgoing = true)!!
        assertTrue(fast.durationMillis < slow.durationMillis)
        val extreme = messageAnimationPlan(direction(MessageAnimationPreset.Fade, MessageAnimationTuning(speed = 20f)), outgoing = true)!!
        assertEquals(110, extreme.durationMillis)
    }

    @Test fun activeEntranceRetainsItsOriginalPlanWhenPresetChanges() {
        val initial = messageAnimationPlan(direction(MessageAnimationPreset.Pop), outgoing = true)
        val replacement = messageAnimationPlan(direction(MessageAnimationPreset.Slide), outgoing = true)
        assertNotNull(initial)
        assertNotNull(replacement)
        assertTrue(initial != replacement)
        assertEquals(initial, retainMessageAnimationPlan(initial, replacement))
    }

    @Test fun disabledEntranceCannotReplayWhenMotionReturns() {
        val config = MessageAnimationConfig(sent = direction(MessageAnimationPreset.Pop))
        val initial = messageAnimationPlan(config, animate = true, outgoing = true, motionEnabled = true)
        val disabled = messageAnimationPlan(config, animate = true, outgoing = true, motionEnabled = false)
        assertNotNull(initial)
        val cancelled = retainMessageAnimationPlan(initial, disabled)
        assertNull(cancelled)
        assertNull(retainMessageAnimationPlan(cancelled, initial))
    }

    @Test fun withdrawnArrivalOrDisabledConfigCancelsEntrance() {
        val config = MessageAnimationConfig(sent = direction(MessageAnimationPreset.Pop))
        val initial = messageAnimationPlan(config, animate = true, outgoing = true, motionEnabled = true)
        assertNotNull(initial)
        val withdrawn = messageAnimationPlan(config, animate = false, outgoing = true, motionEnabled = true)
        val disabled = messageAnimationPlan(config.copy(enabled = false), animate = true, outgoing = true, motionEnabled = true)
        assertNull(retainMessageAnimationPlan(initial, withdrawn))
        assertNull(retainMessageAnimationPlan(initial, disabled))
    }

    @Test fun transformOriginAnchorsToBubbleSideInLtrAndFlipsInRtl() {
        val ltrOutgoing = messageAnimationTransformOrigin(outgoing = true, layoutDirection = LayoutDirection.Ltr)
        val ltrIncoming = messageAnimationTransformOrigin(outgoing = false, layoutDirection = LayoutDirection.Ltr)
        val rtlOutgoing = messageAnimationTransformOrigin(outgoing = true, layoutDirection = LayoutDirection.Rtl)
        val rtlIncoming = messageAnimationTransformOrigin(outgoing = false, layoutDirection = LayoutDirection.Rtl)

        assertEquals(TransformOrigin(1f, 1f), ltrOutgoing)
        assertEquals(TransformOrigin(0f, 1f), ltrIncoming)
        assertEquals(TransformOrigin(0f, 1f), rtlOutgoing)
        assertEquals(TransformOrigin(1f, 1f), rtlIncoming)
    }

    @Test fun transformOriginCentersCallAndServiceChipsInLtrAndRtl() {
        listOf(LayoutDirection.Ltr, LayoutDirection.Rtl).forEach { direction ->
            listOf(true, false).forEach { outgoing ->
                assertEquals(
                    TransformOrigin.Center,
                    messageAnimationTransformOrigin(
                        outgoing = outgoing,
                        layoutDirection = direction,
                        centered = true,
                        sideInsetPx = 14f,
                        containerWidthPx = 360f
                    )
                )
            }
        }
    }

    @Test fun transformOriginAccountsForBubbleSideInset() {
        val ltrOutgoing = messageAnimationTransformOrigin(
            outgoing = true,
            layoutDirection = LayoutDirection.Ltr,
            sideInsetPx = 14f,
            containerWidthPx = 360f
        )
        val ltrIncoming = messageAnimationTransformOrigin(
            outgoing = false,
            layoutDirection = LayoutDirection.Ltr,
            sideInsetPx = 14f,
            containerWidthPx = 360f
        )
        val rtlOutgoing = messageAnimationTransformOrigin(
            outgoing = true,
            layoutDirection = LayoutDirection.Rtl,
            sideInsetPx = 14f,
            containerWidthPx = 360f
        )
        val rtlIncoming = messageAnimationTransformOrigin(
            outgoing = false,
            layoutDirection = LayoutDirection.Rtl,
            sideInsetPx = 14f,
            containerWidthPx = 360f
        )

        assertEquals(1f - 14f / 360f, ltrOutgoing.pivotFractionX, 0.0001f)
        assertEquals(1f, ltrOutgoing.pivotFractionY, 0f)
        assertEquals(14f / 360f, ltrIncoming.pivotFractionX, 0.0001f)
        assertEquals(1f, ltrIncoming.pivotFractionY, 0f)
        assertEquals(14f / 360f, rtlOutgoing.pivotFractionX, 0.0001f)
        assertEquals(1f - 14f / 360f, rtlIncoming.pivotFractionX, 0.0001f)

        // Zero or undersized container falls back cleanly to the outer row edge.
        assertEquals(
            TransformOrigin(1f, 1f),
            messageAnimationTransformOrigin(
                outgoing = true,
                layoutDirection = LayoutDirection.Ltr,
                sideInsetPx = 14f,
                containerWidthPx = 0f
            )
        )
        assertEquals(
            TransformOrigin(0f, 1f),
            messageAnimationTransformOrigin(
                outgoing = false,
                layoutDirection = LayoutDirection.Ltr,
                sideInsetPx = 14f,
                containerWidthPx = 28f
            )
        )
    }

    @Test fun scaleAndRotationPresetsUseSideAnchoredOriginAndRespectMotionOff() {
        val presets = listOf(
            MessageAnimationPreset.Fade,
            MessageAnimationPreset.Spring,
            MessageAnimationPreset.Pop,
            MessageAnimationPreset.Flow,
            MessageAnimationPreset.Drift,
            MessageAnimationPreset.Quick,
            MessageAnimationPreset.Tilt,
            MessageAnimationPreset.Sway,
            MessageAnimationPreset.Custom
        )
        presets.forEach { preset ->
            val config = MessageAnimationConfig(
                linkedDirections = false,
                sent = direction(preset),
                received = direction(preset)
            )
            listOf(true, false).forEach { outgoing ->
                val plan = messageAnimationPlan(config, animate = true, outgoing = outgoing, motionEnabled = true)
                assertNotNull("$preset (outgoing=$outgoing) should produce a plan when motion is enabled", plan)
                assertTrue(
                    "$preset (outgoing=$outgoing) should transform scale or rotation",
                    plan!!.scaleFrom < 1f || plan.rotationYDegrees != 0f || plan.rotationZDegrees != 0f
                )
                assertNull(
                    "$preset (outgoing=$outgoing) should skip plan when motion is off",
                    messageAnimationPlan(config, animate = true, outgoing = outgoing, motionEnabled = false)
                )
            }
        }
        assertTrue(
            messageAnimationTransformOrigin(outgoing = true, layoutDirection = LayoutDirection.Ltr) != TransformOrigin.Center
        )
        assertTrue(
            messageAnimationTransformOrigin(outgoing = false, layoutDirection = LayoutDirection.Ltr) != TransformOrigin.Center
        )
    }
}
