package com.montecarlo.meai

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Push من Google (Firebase Cloud Messaging): Tecno بيوقف Me.ai بالخلفية، بس رسائل FCM بتصحّيه.
 * - type=wake: السيرفر بيبعتها كل نص ساعة. التطبيق بيصحى وبيفحص مستقل وخمسات وFreelancer وLinkedIn وبيبعت الإشعارات.
 * - type=lead: فرصة لقاها الـ Agent على GitHub: منعرض إشعار فوري ومنحفظها بشاشة الشغل.
 */
class PushService : FirebaseMessagingService() {

    companion object {
        const val TOPIC = "meai"
        fun subscribe() {
            runCatching { FirebaseMessaging.getInstance().subscribeToTopic(TOPIC) }
        }
    }

    override fun onNewToken(token: String) {
        subscribe()
    }

    override fun onMessageReceived(msg: RemoteMessage) {
        val c = applicationContext
        val d = msg.data
        when (d["type"]) {
            "lead" -> {
                val url = d["url"].orEmpty()
                val title = d["title"].orEmpty()
                val platform = d["platform"].orEmpty()
                // نفس الفرصة وصل عنها إشعار قبل (من الموبايل أو من السيرفر): ما منرن مرة ثانية
                if (url.isNotBlank() && !Jobs.savePhone(c, platform, title, url)) return
                Notify.show(
                    c,
                    d["head"] ?: Lang.t(c, "💼 فرصة جديدة", "💼 New lead"),
                    title,
                    if (url.isNotBlank()) Intent(Intent.ACTION_VIEW, Uri.parse(url)) else null,
                    7
                )
            }
            else -> {
                // صحّي التطبيق وافحص (الرسالة عندها حوالي 10 ثواني، فمنكمّل بخيط مع wakelock)
                val wl = c.getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "meai:push")
                wl.acquire(4 * 60 * 1000L)
                runCatching { Keeper.start(c) }
                Thread {
                    try {
                        runCatching { JobsWorker.check(c, "push") }
                    } finally {
                        if (wl.isHeld) runCatching { wl.release() }
                    }
                }.start()
            }
        }
    }
}
