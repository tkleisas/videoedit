package com.tkleisas.videoedit.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EncoderDrainPolicyTest {

    private fun output(
        size: Int = 100,
        config: Boolean = false,
        eos: Boolean = false,
    ) = DrainEvent.Output(size, config, eos)

    @Test
    fun normal_nonempty_output_returns_to_frame_loop() {
        val policy = EncoderDrainPolicy(endOfStream = false, deadlineUs = 1_000)
        assertEquals(
            DrainAction.ReturnToFrameLoop,
            policy.onEvent(output(), nowUs = 0),
        )
    }

    @Test
    fun empty_and_codec_config_output_do_not_satisfy_backpressure() {
        val policy = EncoderDrainPolicy(endOfStream = false, deadlineUs = 1_000)
        assertEquals(DrainAction.Continue, policy.onEvent(output(size = 0), 0))
        assertEquals(
            DrainAction.Continue,
            policy.onEvent(output(config = true), 0),
        )
        assertEquals(
            DrainAction.ReturnToFrameLoop,
            policy.onEvent(output(), 0),
        )
    }

    @Test
    fun try_again_waits_until_the_overall_deadline() {
        val policy = EncoderDrainPolicy(endOfStream = false, deadlineUs = 1_000)
        assertEquals(
            DrainAction.Continue,
            policy.onEvent(DrainEvent.TryAgain, nowUs = 999),
        )
        val failed = policy.onEvent(DrainEvent.TryAgain, nowUs = 1_000)
        assertTrue(failed is DrainAction.Fail)
        assertTrue((failed as DrainAction.Fail).reason.contains("stalled"))
    }

    @Test
    fun empty_output_at_and_after_normal_deadline_fails() {
        val policy = EncoderDrainPolicy(endOfStream = false, deadlineUs = 1_000)
        assertEquals(DrainAction.Continue, policy.onEvent(output(size = 0), 999))
        assertTrue(policy.onEvent(output(size = 0), 1_000) is DrainAction.Fail)
        assertTrue(policy.onEvent(output(size = 0), 1_001) is DrainAction.Fail)
    }

    @Test
    fun codec_config_after_normal_deadline_fails() {
        val policy = EncoderDrainPolicy(endOfStream = false, deadlineUs = 1_000)
        assertTrue(policy.onEvent(output(config = true), 1_000) is DrainAction.Fail)
    }

    @Test
    fun repeated_output_past_eos_deadline_fails() {
        val policy = EncoderDrainPolicy(endOfStream = true, deadlineUs = 2_000)
        assertEquals(DrainAction.Continue, policy.onEvent(output(), 1_999))
        assertTrue(policy.onEvent(output(), 2_000) is DrainAction.Fail)
        assertTrue(policy.onEvent(output(size = 0), 2_001) is DrainAction.Fail)
    }

    @Test
    fun premature_eos_during_the_frame_loop_fails() {
        val policy = EncoderDrainPolicy(endOfStream = false, deadlineUs = 1_000)
        val failed = policy.onEvent(output(eos = true), nowUs = 0)
        assertTrue(failed is DrainAction.Fail)
        assertTrue((failed as DrainAction.Fail).reason.contains("EOS"))
    }

    @Test
    fun eos_output_finishes_even_at_deadline() {
        val policy = EncoderDrainPolicy(endOfStream = true, deadlineUs = 1_000)
        assertEquals(
            DrainAction.Continue,
            policy.onEvent(output(), nowUs = 999),
        )
        assertEquals(
            DrainAction.Finished,
            policy.onEvent(output(eos = true), nowUs = 1_000),
        )
    }

    @Test
    fun eos_without_eos_output_fails_at_deadline() {
        val policy = EncoderDrainPolicy(endOfStream = true, deadlineUs = 2_000)
        assertEquals(
            DrainAction.Continue,
            policy.onEvent(DrainEvent.TryAgain, nowUs = 1_999),
        )
        val failed = policy.onEvent(DrainEvent.TryAgain, nowUs = 2_000)
        assertTrue(failed is DrainAction.Fail)
        assertTrue((failed as DrainAction.Fail).reason.contains("EOS"))
    }

    @Test
    fun format_change_is_allowed_once() {
        val policy = EncoderDrainPolicy(endOfStream = false, deadlineUs = 1_000)
        assertEquals(
            DrainAction.Continue,
            policy.onEvent(DrainEvent.FormatChanged, 0),
        )
        val failed = policy.onEvent(DrainEvent.FormatChanged, 0)
        assertTrue(failed is DrainAction.Fail)
        assertTrue((failed as DrainAction.Fail).reason.contains("twice"))
    }
}
