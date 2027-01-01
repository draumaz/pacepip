package xyz.draumaz.workout

import android.content.Context
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

// Activity resume normally queries Wear OS. Keep UI tests independent of Google Play services.
@Implements(Phone::class, isInAndroidSdk = false)
class ConnectedWatch {
    @Implementation
    fun query(context: Context) {
        Phone.status.value = "Connected"
    }
}
