package xyz.draumaz.workout

import android.content.Context
import com.google.android.gms.wearable.Wearable

fun Context.broadcast(path: String, data: ByteArray = byteArrayOf()) {
    val app = applicationContext
    Wearable.getNodeClient(app).connectedNodes.addOnSuccessListener { nodes ->
        nodes.forEach { Wearable.getMessageClient(app).sendMessage(it.id, path, data) }
    }
}
