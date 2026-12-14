package com.tkleisas.videoedit.media

/** Events exposed by the MediaCodec drain loop, kept Android-free for tests. */
sealed interface DrainEvent {
    data object TryAgain : DrainEvent
    data object FormatChanged : DrainEvent
    data class Output(
        val size: Int,
        val isCodecConfig: Boolean,
        val isEndOfStream: Boolean,
    ) : DrainEvent
}

sealed interface DrainAction {
    data object Continue : DrainAction
    data object ReturnToFrameLoop : DrainAction
    data object Finished : DrainAction
    data class Fail(val reason: String) : DrainAction
}

/**
 * Pure state machine for the export encoder drain. [nowUs] is supplied by the
 * caller so deadline behavior is deterministic in unit tests.
 */
class EncoderDrainPolicy(
    private val endOfStream: Boolean,
    private val deadlineUs: Long,
) {
    private var formatChanges = 0

    fun onEvent(event: DrainEvent, nowUs: Long): DrainAction {
        if (event is DrainEvent.Output && event.isEndOfStream) {
            return if (endOfStream) {
                DrainAction.Finished
            } else {
                DrainAction.Fail("Encoder signalled EOS before all frames were submitted")
            }
        }
        if (nowUs >= deadlineUs) {
            return DrainAction.Fail(
                if (endOfStream) "Encoder stalled before EOS" else "Encoder stalled",
            )
        }

        return when (event) {
            DrainEvent.TryAgain -> DrainAction.Continue

            DrainEvent.FormatChanged -> {
                formatChanges++
                if (formatChanges > 1) {
                    DrainAction.Fail("Encoder format changed twice")
                } else {
                    DrainAction.Continue
                }
            }

            is DrainEvent.Output -> when {
                endOfStream || event.isCodecConfig || event.size <= 0 -> DrainAction.Continue
                else -> DrainAction.ReturnToFrameLoop
            }
        }
    }
}
