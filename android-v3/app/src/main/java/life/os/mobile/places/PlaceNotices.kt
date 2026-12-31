package life.os.mobile.places

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import life.os.mobile.R
import life.os.mobile.core.navigation.Routes
import life.os.mobile.widget.Widgets

object PlaceNotices {
    const val CHANNEL = "amax_places"
    const val CHECK_IN_ID = 91
    const val CHECK_OUT_ID = 92
    const val DONE_ID = 93
    const val CHECKOUT = "life.os.mobile.places.CHECKOUT"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun allowed(context: Context) =
        manager(context).areNotificationsEnabled() &&
            manager(context).getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    private fun ensure(context: Context) {
        manager(context).createNotificationChannel(
            NotificationChannel(CHANNEL, "Places", NotificationManager.IMPORTANCE_HIGH),
        )
    }

    private fun open(context: Context, route: String) = PendingIntent.getActivity(
        context, route.hashCode(), Widgets.openIntent(context, route), FLAGS,
    )

    private fun builder(context: Context, title: String, text: String, route: String) =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notice_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open(context, route))
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notice_shield)
                    .setContentTitle("AMAX")
                    .build(),
            )

    fun checkedIn(context: Context) {
        if (!allowed(context)) return
        ensure(context)
        manager(context).notify(
            CHECK_IN_ID,
            builder(context, "Checked in at the office", "AMAX detected that you are at the office and marked check-in.", Routes.Places).build(),
        )
    }

    fun leftOffice(context: Context) {
        if (!allowed(context)) return
        ensure(context)
        val checkout = PendingIntent.getBroadcast(
            context, CHECKOUT.hashCode(),
            Intent(context, PlaceReceiver::class.java).setAction(CHECKOUT),
            FLAGS,
        )
        manager(context).notify(
            CHECK_OUT_ID,
            builder(context, "Checkout", "You are no longer at the office. Mark checkout done.", Routes.Places)
                .addAction(0, "Mark checkout done", checkout)
                .build(),
        )
    }

    fun checkoutDone(context: Context) {
        manager(context).cancel(CHECK_OUT_ID)
        if (!allowed(context)) return
        ensure(context)
        manager(context).notify(
            DONE_ID,
            builder(context, "Checkout done", "Office checkout is marked done.", Routes.Work).build(),
        )
    }

    fun clearCheckout(context: Context) {
        manager(context).cancel(CHECK_OUT_ID)
    }

    fun clear(context: Context) {
        manager(context).cancel(CHECK_IN_ID)
        manager(context).cancel(CHECK_OUT_ID)
        manager(context).cancel(DONE_ID)
    }
}
