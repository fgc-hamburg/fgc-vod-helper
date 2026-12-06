package de.fgchamburg.vodhelper.app.player

import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import de.fgchamburg.vodhelper.core.tools.HostOs
import de.fgchamburg.vodhelper.core.tools.VideoToolsLayout

/**
 * The parts of libVLC 3's C API the player uses, called directly through JNA (no vlcj, which is GPL).
 * Loaded by full path from the bundled engine, never from a system VLC.
 */
@Suppress("FunctionName", "ktlint:standard:function-naming")
interface LibVlc : Library {
    fun libvlc_new(argc: Int, argv: Array<String>): Pointer?
    fun libvlc_release(instance: Pointer)
    fun libvlc_errmsg(): String?

    fun libvlc_media_new_path(instance: Pointer, path: String): Pointer?
    fun libvlc_media_add_option(media: Pointer, option: String)
    fun libvlc_media_release(media: Pointer)

    fun libvlc_media_player_new(instance: Pointer): Pointer?
    fun libvlc_media_player_release(player: Pointer)
    fun libvlc_media_player_set_media(player: Pointer, media: Pointer)
    fun libvlc_media_player_play(player: Pointer): Int
    fun libvlc_media_player_set_pause(player: Pointer, pause: Int)
    fun libvlc_media_player_stop(player: Pointer)
    fun libvlc_media_player_get_time(player: Pointer): Long
    fun libvlc_media_player_set_time(player: Pointer, millis: Long)
    fun libvlc_media_player_get_state(player: Pointer): Int
    fun libvlc_audio_set_mute(player: Pointer, mute: Int)

    fun libvlc_video_set_callbacks(player: Pointer, lock: LockCallback, unlock: UnlockCallback?, display: DisplayCallback?, opaque: Pointer?)
    fun libvlc_video_set_format_callbacks(player: Pointer, setup: FormatCallback, cleanup: CleanupCallback?)

    /** `void *lock(void *opaque, void **planes)` */
    fun interface LockCallback : Callback {
        fun invoke(opaque: Pointer?, planes: Pointer): Pointer?
    }

    /** `void unlock(void *opaque, void *picture, void *const *planes)` */
    fun interface UnlockCallback : Callback {
        fun invoke(opaque: Pointer?, picture: Pointer?, planes: Pointer?)
    }

    /** `void display(void *opaque, void *picture)` */
    fun interface DisplayCallback : Callback {
        fun invoke(opaque: Pointer?, picture: Pointer?)
    }

    /** `unsigned setup(void **opaque, char *chroma, unsigned *width, unsigned *height, unsigned *pitches, unsigned *lines)` */
    fun interface FormatCallback : Callback {
        fun invoke(opaque: PointerByReference?, chroma: Pointer, width: Pointer, height: Pointer, pitches: Pointer, lines: Pointer): Int
    }

    /** `void cleanup(void *opaque)` */
    fun interface CleanupCallback : Callback {
        fun invoke(opaque: Pointer?)
    }

    companion object {
        /** libvlc_state_t: libvlc_Ended. */
        const val STATE_ENDED = 6

        /** libvlc_state_t: libvlc_Error. */
        const val STATE_ERROR = 7

        /** Loads the bundled engine from [layout]; throws if it can't. */
        fun load(layout: VideoToolsLayout): LibVlc {
            if (layout.os == HostOs.MAC) {
                // libVLC on macOS finds its plugins through this variable. Windows finds them next to libvlc.dll.
                CLib.INSTANCE.setenv("VLC_PLUGIN_PATH", layout.vlcPluginDir.toAbsolutePath().toString(), 1)
            }
            val (core, vlc) = layout.vlcLibraries
            // libvlccore first, so libvlc's dependency resolves to our copy.
            NativeLibrary.getInstance(core.toAbsolutePath().toString())
            return Native.load(vlc.toAbsolutePath().toString(), LibVlc::class.java)
        }
    }
}

private interface CLib : Library {
    fun setenv(name: String, value: String, overwrite: Int): Int

    companion object {
        val INSTANCE: CLib by lazy { Native.load("c", CLib::class.java) }
    }
}
