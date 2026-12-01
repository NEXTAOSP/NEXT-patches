// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

enum class TransformChannel(val neutral: Float, val minimum: Float, val maximum: Float) {
    TranslationX(0f, -4096f, 4096f), TranslationY(0f, -4096f, 4096f),
    ScaleX(1f, 0.1f, 4f), ScaleY(1f, 0.1f, 4f), Alpha(1f, 0f, 1f),
    CameraDistance(12f, 1f, 100f), RotationX(0f, -360f, 360f),
    RotationY(0f, -360f, 360f), RotationZ(0f, -360f, 360f),
    OriginX(0.5f, 0f, 1f), OriginY(0.5f, 0f, 1f), Shape(0f, 0f, 1f),
    FlipX(0f, -180f, 180f), FlipY(0f, -180f, 180f),
}

class InteractionGraph(programs: Map<TransformChannel, MotionProgram>) {
    private val compiled = Array(TransformChannel.entries.size) { programs[TransformChannel.entries[it]] }
    fun maps(channel: TransformChannel) = compiled[channel.ordinal] != null
    fun evaluate(channel: TransformChannel, workspace: MotionWorkspace): Float =
        compiled[channel.ordinal]?.evaluate(workspace)?.coerceIn(channel.minimum, channel.maximum) ?: channel.neutral
}

class Stagger(private val delay: MotionProgram, private val amplitude: MotionProgram) {
    fun delayMs(workspace: MotionWorkspace) = delay.evaluate(workspace).coerceIn(0f, 1000f)
    fun amplitude(workspace: MotionWorkspace) = amplitude.evaluate(workspace).coerceIn(0f, 2f)
}

fun normalizedTouch(position: Float, size: Int): Float =
    if (size <= 0 || !position.isFinite()) 0f else (2f * position / size - 1f).coerceIn(-1f, 1f)
