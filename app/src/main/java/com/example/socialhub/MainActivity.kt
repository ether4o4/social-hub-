package com.example.socialhub

import android.os.Bundle
import android.os.Build
import android.view.WindowManager
import android.graphics.drawable.ColorDrawable
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.provider.Settings
import android.os.PowerManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.collect
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.CookieManager
import com.example.socialhub.data.platforms
import com.example.socialhub.ui.theme.SocialHubTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        if (Build.VERSION.SDK_INT >= 31) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { setBlurBehindRadius(20) }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        setContent { SocialHubTheme { Dashboard() } }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun Dashboard() {
        val prefs = remember { getSharedPreferences("dashboard", MODE_PRIVATE) }
        val apps = remember { platforms.filter { it.id != "all" } }
        val sizes = remember { mutableStateListOf<Int>().apply {
            var remaining = 200
            apps.forEach { val v = prefs.getInt(it.id, 0).coerceIn(0, minOf(80, remaining)); add(v); remaining -= v }
        } }
        var opacity by remember { mutableStateOf(prefs.getFloat("opacity", 0.48f).coerceIn(0.25f, 0.85f)) }
        var blur by remember { mutableStateOf(prefs.getInt("blur", 20).coerceIn(0, 40)) }
        LaunchedEffect(blur) { if (Build.VERSION.SDK_INT >= 31) window.attributes = window.attributes.apply { setBlurBehindRadius(blur) } }
        var settings by remember { mutableStateOf(false) }
        val pager = rememberPagerState(pageCount = { 2 })
        val used = sizes.sum()
        val outerScroll = rememberScrollState(prefs.getInt("outerScroll", 0))
        LaunchedEffect(outerScroll) {
            snapshotFlow { outerScroll.value }.collect { prefs.edit().putInt("outerScroll", it).apply() }
        }
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(8.dp)) {
            val panelBase = ((maxHeight - 150.dp) / ((apps.size + 1) / 2)).coerceAtLeast(130.dp)
            Column(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp))
                .background(Color.Black.copy(alpha = opacity))
                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                .padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Veras", color = Color.White, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { settings = !settings }) { Text("Settings") }
                    TextButton(onClick = { apps.forEachIndexed { i, p -> sizes[i] = 0; prefs.edit().putInt(p.id, 0).apply() } }) { Text("Reset") }
                }
                Text(if (pager.currentPage == 0) "Dashboard  •  1 / 2" else "Notifications  •  2 / 2", color = Color.White)
                if (settings) {
                    TextButton(onClick = { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Notification access") }
                    TextButton(onClick = { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) { Text("Battery settings — select Unrestricted if available") }
                    TextButton(onClick = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }) { Text("App permissions and settings") }
                    Text("Screen stays awake while Veras is visible. Android still controls Home and background activity.", color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
                HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(), beyondBoundsPageCount = 1) { page ->
                    if (page == 1) {
                        NotificationFeed(Modifier.fillMaxSize())
                    } else {
                    Column(Modifier.fillMaxSize()) {
                Text("Expansion: $used / 200%", color = Color.White)
                LinearProgressIndicator(progress = used / 200f, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                if (settings) {
                    Text("Glass opacity", color = Color.White)
                    Slider(value = opacity, onValueChange = { opacity = it; prefs.edit().putFloat("opacity", it).apply() }, valueRange = 0.25f..0.85f)
                    Text("Background softness", color = Color.White)
                    Slider(value = blur.toFloat(), onValueChange = {
                        blur = it.toInt(); prefs.edit().putInt("blur", blur).apply()
                        if (Build.VERSION.SDK_INT >= 31) window.attributes = window.attributes.apply { setBlurBehindRadius(blur) }
                    }, valueRange = 0f..40f)
                }
                Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val minimum = 4f
                    val requested = sizes.map { it.toFloat() }
                    val available = 100f - apps.size * minimum
                    val extras = requested.map { (it - minimum).coerceAtLeast(0f) }
                    val scale = if (extras.sum() > available) available / extras.sum() else 1f
                    val spare = (available - extras.sum() * scale).coerceAtLeast(0f)
                    val unset = requested.count { it == 0f }
                    val shares = requested.mapIndexed { i, n -> minimum + extras[i] * scale + if (unset == 0) spare / apps.size else if (n == 0f) spare / unset else 0f }
                    val groups = mutableListOf<List<Int>>()
                    val small = mutableListOf<Int>()
                    apps.indices.forEach { i -> if (sizes[i] >= 25) groups.add(listOf(i)) else small.add(i) }
                    groups.addAll(small.chunked(2))
                    groups.forEach { group ->
                        Row(Modifier.weight(group.sumOf { shares[it].toDouble() }.toFloat()).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            group.forEach { i ->
                                val platform = apps[i]
                                val value = sizes[i]
                                Column(Modifier.weight(shares[i]).fillMaxHeight()
                                    .clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.28f))
                                    .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(14.dp)).padding(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(platform.name, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1)
                                        TextButton(onClick = { val next = (value - 5).coerceAtLeast(0); sizes[i] = next; prefs.edit().putInt(platform.id,next).apply() }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(28.dp)) { Text("-") }
                                        TextButton(enabled = used < 200 && value < 80, onClick = { val next = value + minOf(5,200-used,80-value); sizes[i] = next; prefs.edit().putInt(platform.id,next).apply() }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(28.dp)) { Text("+") }
                                    }
                                    Text("$value% requested", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                    key(platform.id) {
                                        AndroidView(modifier = Modifier.weight(1f).fillMaxWidth(), onReset = null, factory = { ctx ->
                                            WebView(ctx).apply {
                                                this.settings.javaScriptEnabled = true
                                                this.settings.domStorageEnabled = true
                                                this.settings.allowFileAccess = false
                                                this.settings.allowContentAccess = false
                                                CookieManager.getInstance().setAcceptCookie(true)
                                                webViewClient = object : WebViewClient() {
                                                    override fun onPageFinished(view: WebView, url: String) {
                                                        view.postDelayed({ view.scrollTo(0, prefs.getInt("scroll_" + platform.id, 0)) }, 500)
                                                    }
                                                }
                                                setOnScrollChangeListener { _, _, y, _, _ -> prefs.edit().putInt("scroll_" + platform.id, y).apply() }
                                                loadUrl(platform.link)
                                            }
                                        }, onRelease = { it.stopLoading(); it.destroy() }, update = {})
                                    }
                                    TextButton(onClick = { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(platform.link))) } }, contentPadding = PaddingValues(0.dp), modifier = Modifier.height(28.dp)) { Text("Open externally") }
                                }
                            }
                        }
                    }
                }
                    }
                    }
                }
            }
        }
    }
}
