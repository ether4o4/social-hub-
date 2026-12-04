package com.example.socialhub

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.MutableStateFlow

data class SocialNotice(val key: String, val pkg: String, val app: String, val title: String, val body: String, val time: Long, val image: Bitmap?, val intent: PendingIntent?)

class SocialNotificationListener : NotificationListenerService() {
    companion object {
        val notices = MutableStateFlow<List<SocialNotice>>(emptyList())
        val connected = MutableStateFlow(false)
        private val supported = setOf("com.twitter.android", "com.instagram.android", "com.facebook.katana", "com.facebook.lite", "com.facebook.orca", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.google.android.youtube", "com.linkedin.android", "com.reddit.frontpage", "com.snapchat.android")
    }
    override fun onListenerConnected() {
        connected.value = true
        activeNotifications?.forEach { onNotificationPosted(it) }
    }
    override fun onListenerDisconnected() {
        connected.value = false
        notices.value = emptyList()
    }
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in supported || sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val n = sbn.notification
        val e = n.extras
        val app = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString() }.getOrDefault(sbn.packageName)
        val drawable = runCatching { n.getLargeIcon()?.loadDrawable(this) ?: packageManager.getApplicationIcon(sbn.packageName) }.getOrNull()
        val picture = if (android.os.Build.VERSION.SDK_INT >= 33) e.getParcelable(Notification.EXTRA_PICTURE, Bitmap::class.java) else @Suppress("DEPRECATION") (e.getParcelable<Bitmap>(Notification.EXTRA_PICTURE))
        val thumbnail = picture?.let { Bitmap.createScaledBitmap(it, 128, 128, true) } ?: drawable?.let { icon ->
            Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).also { b -> icon.setBounds(0,0,128,128); icon.draw(Canvas(b)) }
        }
        val item = SocialNotice(sbn.key, sbn.packageName, app, e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(), (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty(), sbn.postTime, thumbnail, n.contentIntent)
        notices.value = (listOf(item) + notices.value.filterNot { it.key == item.key }).sortedByDescending { it.time }.take(300)
    }
}

@Composable
fun NotificationFeed(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val items by SocialNotificationListener.notices.collectAsState()
    val connected by SocialNotificationListener.connected.collectAsState()
    Column(modifier.fillMaxWidth()) {
        if (!connected) {
            Text("Enable notification access to show your social notifications.", color = Color.White)
            Button(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Enable notification access") }
        } else if (items.isEmpty()) {
            Text("No social notifications yet.", color = Color.White)
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.key }) { notice ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.3f)).clickable {
                    val opened = notice.intent?.let { runCatching { it.send(); true }.getOrDefault(false) } ?: false
                    if (!opened) runCatching {
                        context.packageManager.getLaunchIntentForPackage(notice.pkg)?.let { context.startActivity(it) }
                    }
                }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    notice.image?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp))) }
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(notice.app + " · " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(notice.time)), color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
                        Text(notice.title, color = Color.White, style = MaterialTheme.typography.titleSmall)
                        Text(notice.body, color = Color.White, maxLines = 4)
                    }
                }
            }
        }
    }
}
