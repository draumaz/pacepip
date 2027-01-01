package xyz.draumaz.workout

import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.Resetter
import org.robolectric.shadows.ShadowViewGroup

// Count requests across the activity, sheet and dialog windows, including duplicates.
@Implements(ViewGroup::class)
class HapticView : ShadowViewGroup() {
    @Implementation
    override fun performHapticFeedback(feedback: Int): Boolean {
        requests += feedback
        return super.performHapticFeedback(feedback)
    }

    companion object {
        private val requests = mutableListOf<Int>()

        @JvmStatic @Resetter fun resetFeedback() = requests.clear()

        fun expect(vararg feedback: Int) {
            assertEquals(feedback.toList(), requests)
            requests.clear()
        }
    }
}
