package dev.lez.codecopier.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle

object Clipboard {

    /** Writing the clipboard is allowed from the background; only reading it is restricted. */
    fun copy(context: Context, code: String, markSensitive: Boolean) {
        val clip = ClipData.newPlainText("Verification code", code)
        if (markSensitive) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }
}
