package life.os.mobile.assist

import android.app.KeyguardManager
import android.content.Context
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService

class AmaxVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = AmaxVoiceInteractionSession(this)
}

private class AmaxVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val locked = context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true
        if (!locked) context.startActivity(AssistantIntegration.assistIntent(context))
        hide()
    }
}
