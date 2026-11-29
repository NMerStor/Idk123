package com.tensei.ytxtube

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Lets the Chess Assistant intent ("open_tab") select a tab in the main UI. */
object TabRequest {
    var requested by mutableStateOf<String?>(null)

    fun from(intent: Intent?) {
        val name = intent?.getStringExtra(EXTRA) ?: return
        requested = name
        intent.removeExtra(EXTRA)
    }

    const val EXTRA = "open_tab"
}

/**
 * Static facade used by the Java overlay (bubble panel) to drive the YTXTube player.
 * The main UI registers its [PlayerState] here while it is alive. All calls must happen on the main thread,
 * which is where the overlay runs.
 */
object OverlayMedia {
    @Volatile
    private var state: PlayerState? = null

    fun attach(p: PlayerState) { state = p }
    fun detach(p: PlayerState) { if (state === p) state = null }

    @JvmStatic fun available(): Boolean = state != null
    @JvmStatic fun hasMedia(): Boolean = state?.current != null
    @JvmStatic fun title(): String = state?.current?.title.orEmpty()
    @JvmStatic fun channel(): String = state?.current?.channel.orEmpty()
    @JvmStatic fun isPlaying(): Boolean = state?.isPlaying == true
    @JvmStatic fun isMusic(): Boolean = state?.isMusicMode == true
    @JvmStatic fun audioOnly(): Boolean = AudioOnly.enabled

    @JvmStatic fun togglePlay() { state?.togglePlay() }
    @JvmStatic fun next() { state?.skipNext() }
    @JvmStatic fun previous() { state?.skipPrevious() }
    @JvmStatic fun toggleAudioOnly() { AudioOnly.toggle() }

    /** Bring the main UI to the front, optionally on a given tab ("Music", "Home", "Chess" ...). */
    @JvmStatic
    fun openApp(context: Context, tab: String?) {
        val i = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        if (tab != null) i.putExtra(TabRequest.EXTRA, tab)
        context.startActivity(i)
    }
}
