package com.romeu.mytv.player

import android.app.Activity
import android.os.Build
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Switches the TV output to a refresh rate that is a whole multiple of the video's frame rate
 * (e.g. 50 Hz for 25 fps channels). Without this, 25/50 fps content on a 60 Hz screen judders,
 * which is most visible on slow pans and replays.
 */
object FrameRate {
    fun match(activity: Activity, fps: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || fps <= 0f) return
        val display = activity.window.decorView.display ?: return
        val current = display.mode
        val sameSize = display.supportedModes.filter {
            it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
        }
        fun fit(rate: Float): Float {
            val ratio = rate / fps
            return abs(ratio - ratio.roundToInt())
        }
        val best = sameSize
            .filter { fit(it.refreshRate) < 0.01f && it.refreshRate >= fps - 0.5f }
            .maxByOrNull { it.refreshRate } ?: return
        if (best.modeId == current.modeId) return
        val lp = activity.window.attributes
        lp.preferredDisplayModeId = best.modeId
        activity.window.attributes = lp
    }

    fun reset(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val lp = activity.window.attributes
        if (lp.preferredDisplayModeId == 0) return
        lp.preferredDisplayModeId = 0
        activity.window.attributes = lp
    }
}
