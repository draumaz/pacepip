package xyz.draumaz.workout

import android.view.HapticFeedbackConstants
import android.view.View

fun View.keyTap() {
    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
}

// Let the control handle disabled states and cancelled gestures before playing the tap.
fun View.withKeyTap(action: () -> Unit): () -> Unit = {
    keyTap()
    action()
}
