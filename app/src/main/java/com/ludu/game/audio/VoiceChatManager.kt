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
 * Fixes Agora ERR_JOIN_CHANNEL_REJECTED (-17) by:
 *  - Guarding duplicate joins while connecting,
 *  - Always calling `leaveChannel()` on fatal join errors so the native SDK never lingers in JOINING state,
 *  - Auto-recovering from `-17` with a clean `leaveChannel()` + single delayed retry,
 *  - Using `AUDIO_SCENARIO_GAME_STREAMING` and applying speakerphone routing on `onJoinChannelSuccess`,
 *  - Surfacing actionable diagnostics if the Agora project is in Secured (Token) mode instead of Testing (APP ID) mode.
 */
class VoiceChatManager(private val appContext: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var rtcEngine: RtcEngine? = null
    private val remoteUids = mutableSetOf<Int>()
    private var joinTimeoutRunnable: Runnable? = null

    var isJoined by mutableStateOf(false); private set
    var isConnecting by mutableStateOf(false); private set
    var isMuted by mutableStateOf(false); private set
    var isSpeakerOn by mutableStateOf(true); private set
    var remotePeerCount by mutableIntStateOf(0); private set
    var activeChannel by mutableStateOf(""); private set
    var errorMessage by mutableStateOf<String?>(null); private set
    var isLocalSpeaking by mutableStateOf(false); private set
    var isRemoteSpeaking by mutableStateOf(false); private set

    private val rtcEventHandler = object : IRtcEngineEventHandler() {
        override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
            mainHandler.post {
                cancelJoinTimeout()
                isConnecting = false
                isJoined = true
                activeChannel = channel.orEmpty()
                errorMessage = null
                try {
                    rtcEngine?.setEnableSpeakerphone(isSpeakerOn)
                    rtcEngine?.muteLocalAudioStream(isMuted)
                    rtcEngine?.enableAudioVolumeIndication(500, 3, true)
                } catch (_: Throwable) {}
            }
        }

        override fun onAudioVolumeIndication(speakers: Array<out AudioVolumeInfo>?, totalVolume: Int) {
            var local = false
            var remote = false
            if (speakers != null) {
                for (info in speakers) {
                    if (info.volume >= 22) {
                        if (info.uid == 0) local = true else remote = true
                    }
                }
            }
            val finalLocal = local && !isMuted
            mainHandler.post {
                if (isLocalSpeaking != finalLocal) isLocalSpeaking = finalLocal
                if (isRemoteSpeaking != remote) isRemoteSpeaking = remote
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
                if (remoteUids.isEmpty()) isRemoteSpeaking = false
            }
        }

        override fun onLeaveChannel(stats: RtcStats?) {
            mainHandler.post {
                cancelJoinTimeout()
                isJoined = false
                isConnecting = false
                isLocalSpeaking = false
                isRemoteSpeaking = false
                remoteUids.clear()
                remotePeerCount = 0
                activeChannel = ""
            }
        }

        override fun onConnectionStateChanged(state: Int, reason: Int) {
            Log.i(TAG, "Agora connection state=$state reason=$reason")
            mainHandler.post {
                when (state) {
                    Constants.CONNECTION_STATE_CONNECTED -> {
                        cancelJoinTimeout()
                        isConnecting = false
                        isJoined = true
                        errorMessage = null
                    }
                    Constants.CONNECTION_STATE_FAILED -> {
                        cancelJoinTimeout()
                        isConnecting = false
                        isJoined = false
                        try { rtcEngine?.leaveChannel() } catch (_: Throwable) {}
                        errorMessage = when (reason) {
                            Constants.CONNECTION_CHANGED_INVALID_TOKEN,
                            Constants.CONNECTION_CHANGED_TOKEN_EXPIRED,
                            Constants.CONNECTION_CHANGED_REJECTED_BY_SERVER,
                            -> "Agora প্রজেক্টে 'Testing mode (APP ID)' চালু করুন (কোড $reason)"
                            else -> "ভয়েস চ্যাট সংযোগ বিচ্ছিন্ন (কোড $reason)"
                        }
                    }
                }
            }
        }

        override fun onError(err: Int) {
            Log.w(TAG, "Agora RTC error code=$err")
            mainHandler.post {
                // Fatal join errors: leave cleanly so subsequent retries never hit -17
                val isTokenErr = err == Constants.ERR_INVALID_TOKEN ||
                    err == Constants.ERR_TOKEN_EXPIRED ||
                    err == 110 || err == 109
                if (!isJoined || isTokenErr) {
                    cancelJoinTimeout()
                    isConnecting = false
                    isJoined = false
                    try { rtcEngine?.leaveChannel() } catch (_: Throwable) {}
                    errorMessage = if (isTokenErr) {
                        "Agora-তে Testing mode (APP ID) চালু নেই (কোড $err)"
                    } else {
                        "ভয়েস চ্যাট সংযোগ সমস্যা (কোড $err)"
                    }
                }
            }
        }
    }

    fun joinChannel(roomCode: String) {
        val clean = roomCode.filter { it.isLetterOrDigit() }
        if (clean.isEmpty()) return
        val channelName = "ludu_room_$clean"
        if (isConnecting) return
        if (isJoined && activeChannel == channelName) return

        joinChannelInternal(channelName, allowRetryOnRejected = true)
    }

    private fun joinChannelInternal(channelName: String, allowRetryOnRejected: Boolean) {
        try {
            errorMessage = null
            isConnecting = true
            val engine = ensureEngine()
            engine.enableAudio()
            // Low-bitrate speech codec (~16-18 kbps Opus + DTX silence suppression) so weak 2G/3G networks
            // keep both crystal-clear voice and lag-free game turn packets.
            engine.setAudioProfile(Constants.AUDIO_PROFILE_SPEECH_STANDARD, Constants.AUDIO_SCENARIO_GAME_STREAMING)
            engine.setDefaultAudioRoutetoSpeakerphone(isSpeakerOn)
            engine.muteLocalAudioStream(isMuted)

            val options = ChannelMediaOptions().apply {
                channelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION
                clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                autoSubscribeAudio = true
                publishMicrophoneTrack = true
            }
            val token = AgoraTokenBuilder.buildRtcToken(
                appId = AGORA_APP_ID,
                appCertificate = AGORA_APP_CERTIFICATE,
                channelName = channelName,
                uid = 0,
            )
            val res = engine.joinChannel(token, channelName, 0, options)
            if (res == 0) {
                scheduleJoinTimeout()
            } else if (res == -17 && allowRetryOnRejected) {
                // ERR_JOIN_CHANNEL_REJECTED (-17): engine was still in a previous channel/joining state.
                // Leave cleanly and retry once after a short settle delay.
                try { engine.leaveChannel() } catch (_: Throwable) {}
                mainHandler.postDelayed({
                    joinChannelInternal(channelName, allowRetryOnRejected = false)
                }, 320L)
            } else {
                isConnecting = false
                try { engine.leaveChannel() } catch (_: Throwable) {}
                errorMessage = "ভয়েস চ্যাটে যুক্ত হওয়া যায়নি ($res)"
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to join Agora voice channel", t)
            cancelJoinTimeout()
            isConnecting = false
            errorMessage = t.message ?: "ভয়েস চ্যাট চালু করা যায়নি"
        }
    }

    private fun scheduleJoinTimeout() {
        cancelJoinTimeout()
        val task = Runnable {
            if (isConnecting && !isJoined) {
                isConnecting = false
                try { rtcEngine?.leaveChannel() } catch (_: Throwable) {}
                errorMessage = "ভয়েস চ্যাট কানেক্ট হতে বেশি সময় নিচ্ছে — আবার চেষ্টা করুন"
            }
        }
        joinTimeoutRunnable = task
        mainHandler.postDelayed(task, 12_000L)
    }

    private fun cancelJoinTimeout() {
        joinTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        joinTimeoutRunnable = null
    }

    fun toggleMute() {
        val next = !isMuted
        isMuted = next
        if (next) isLocalSpeaking = false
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
        cancelJoinTimeout()
        try {
            rtcEngine?.leaveChannel()
        } catch (_: Throwable) {}
        isJoined = false
        isConnecting = false
        isLocalSpeaking = false
        isRemoteSpeaking = false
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
        const val AGORA_APP_ID = "1097fc408e6843559113b794360988ca"
        const val AGORA_APP_CERTIFICATE = "1ee83477d6e94874a3e9667564400cbe"
    }
}
