package io.github.hazymorning.amsel.app

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Each time headphones connect; not for those connected already. */
internal fun AudioManager.headphonesConnecting(): Flow<Unit> = callbackFlow {
    val callback = object : AudioDeviceCallback() {
        private var listed = false

        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (listed && added.any { it.isSink && it.type in HEADPHONES }) trySend(Unit)
            listed = true
        }
    }
    registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    awaitClose { unregisterAudioDeviceCallback(callback) }
}

private val HEADPHONES = buildSet {
    add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
    add(AudioDeviceInfo.TYPE_WIRED_HEADSET)
    add(AudioDeviceInfo.TYPE_USB_HEADSET)
    add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(AudioDeviceInfo.TYPE_BLE_HEADSET)
}
