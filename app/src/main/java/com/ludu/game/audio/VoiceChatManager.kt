package com.ludu.game.audio

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig

/**
 * Real-time Voice Chat manager powered by Agora Voice-only RTC SDK (Testing mode: APP ID).
 *
 * Designed for private 2–4 player rooms: all players in the same online room join the same
 * channel (`ludu_room_<roomCode>`) with echo cancellation, speakerphone routing, and
 * one-tap Mic Mute / Speaker toggles.
 */
class VoiceChatManager(private val appContext: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var rtcEngine: RtcEngine? = null
    private val remoteUids = mutableSetOf<Int>()

    var isJoined by mutableStateOf(false); private set
    var isConnecting by mutableStateOf(false); private set
    var isMuted by mutableStateOf(false); private set
    var isSpeakerOn by mutableStateOf(true); private set
    var remotePeerCount by mutableIntStateOf(0); private set
    var activeChannel by mutableStateOf(""); private set
    var errorMessage by mutableStateOf<String?>(null); private set

    private val rtcEventHandler = object : IRtcEngineEventHandler() {
        override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
            mainHandler.post {
                isConnecting = false
                isJoined = true
                activeChannel = channel.orEmpty()
                errorMessage = null
            }
        }

        override fun onUserJoined(uid: Int, elapsed: Int) {
            mainHandler.post {
                remoteUids.add(uid)
                remotePeerCount = remoteUids.size
            }
        }

        override fun onUserOffline(uid: Int, reason: Int) {
            mainHandler.post {
                remoteUids.remove(uid)
                remotePeerCount = remoteUids.size
            }
        }

        override fun onLeaveChannel(stats: RtcStats?) {
            mainHandler.post {
                isJoined = false
                isConnecting = false
                remoteUids.clear()
                remotePeerCount = 0
                activeChannel = ""
            }
        }

        override fun onError(err: Int) {
            Log.w(TAG, "Agora RTC error code=$err")
            mainHandler.post {
                isConnecting = false
                errorMessage = "ভয়েস চ্যাট সংযোগ সমস্যা (কোড $err)"
            }
        }
    }

    fun joinChannel(roomCode: String) {
        val clean = roomCode.filter { it.isLetterOrDigit() }
        if (clean.isEmpty()) return
        val channelName = "ludu_room_$clean"
        if (isJoined && activeChannel == channelName) return

        try {
            errorMessage = null
            isConnecting = true
            val engine = ensureEngine()
            engine.enableAudio()
            engine.setDefaultAudioRoutetoSpeakerphone(isSpeakerOn)
            engine.setEnableSpeakerphone(isSpeakerOn)
            engine.muteLocalAudioStream(isMuted)

            val options = ChannelMediaOptions().apply {
                channelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION
                clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                autoSubscribeAudio = true
                publishMicrophoneTrack = true
            }
            val res = engine.joinChannel(null, channelName, 0, options)
            if (res != 0) {
                isConnecting = false
                errorMessage = "ভয়েস চ্যাটে যুক্ত হওয়া যায়নি ($res)"
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to join Agora voice channel", t)
            isConnecting = false
            errorMessage = t.message ?: "ভয়েস চ্যাট চালু করা যায়নি"
        }
    }

    fun toggleMute() {
        val next = !isMuted
        isMuted = next
        try {
            rtcEngine?.muteLocalAudioStream(next)
        } catch (_: Throwable) {}
    }

    fun toggleSpeaker() {
        val next = !isSpeakerOn
        isSpeakerOn = next
        try {
            rtcEngine?.setEnableSpeakerphone(next)
        } catch (_: Throwable) {}
    }

    fun leaveChannel() {
        try {
            rtcEngine?.leaveChannel()
        } catch (_: Throwable) {}
        isJoined = false
        isConnecting = false
        remoteUids.clear()
        remotePeerCount = 0
        activeChannel = ""
        errorMessage = null
    }

    fun destroy() {
        leaveChannel()
        try {
            if (rtcEngine != null) {
                RtcEngine.destroy()
                rtcEngine = null
            }
        } catch (_: Throwable) {}
    }

    private fun ensureEngine(): RtcEngine {
        rtcEngine?.let { return it }
        val config = RtcEngineConfig().apply {
            mContext = appContext.applicationContext
            mAppId = AGORA_APP_ID
            mEventHandler = rtcEventHandler
        }
        return RtcEngine.create(config).also { rtcEngine = it }
    }

    companion object {
        private const val TAG = "LuduVoice"
        const val AGORA_APP_ID = "1559a8a8937149f795b6f166db45e2cf"
    }
}
