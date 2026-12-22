package com.greywolf.ebb.ui.screens

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.greywolf.ebb.BuildConfig
import com.greywolf.ebb.ui.components.*
import com.greywolf.ebb.ui.theme.*
import com.greywolf.uplink.Uplink
import com.greywolf.uplink.UplinkBanner
import com.greywolf.uplink.UplinkPanel
import com.greywolf.uplink.UplinkState
import com.greywolf.uplink.UplinkText

// 1.1: Uplink (in-app updates). The library draws classic Views; Ebb hosts them in Compose.

/** The current Uplink state as Compose state (null when Uplink isn't set up, e.g. in previews/tests). */
@Composable
fun rememberUplinkState(): UplinkState? {
    if (!Uplink.isInitialized) return null
    var s by remember { mutableStateOf(Uplink.state) }
    DisposableEffect(Unit) {
        val l: (UplinkState) -> Unit = { s = it }
        Uplink.addListener(l)
        onDispose { Uplink.removeListener(l) }
    }
    return s
}

/** One line for the Settings row. */
fun uplinkSummary(s: UplinkState?): String {
    val r = s?.releaseOrNull
    return when {
        s == null -> "New versions of Ebb, no reinstalling"
        s is UplinkState.Ready -> "${UplinkText.RECEIVED} · ${r?.versionName} ready to install"
        s.hasUpdate && r != null -> UplinkText.newUpdate(r.versionName)
        s is UplinkState.UpToDate -> "Up to date · ${BuildConfig.VERSION_NAME}"
        else -> "Ebb ${BuildConfig.VERSION_NAME} · new versions, no reinstalling"
    }
}

/** Settings > Updates (Uplink): Ebb's dark top bar around the library's panel. */
@Composable
fun UpdatesScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Ebb.Bg)) {
        TopBar(onBack, "Updates")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(top = 4.dp, bottom = 28.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(UplinkText.SUBTITLE, style = T.small, color = Ebb.Muted, modifier = Modifier.padding(horizontal = 2.dp))
            if (Uplink.isInitialized) {
                AndroidView(
                    factory = { ctx ->
                        // the panel needs the Activity context (LocalContext here) for Android's install screens
                        FrameLayout(ctx).apply {
                            clipChildren = false; clipToPadding = false
                            addView(UplinkPanel(ctx), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            EbbCard(Modifier.fillMaxWidth()) {
                Text("Your data stays put", style = T.bodyStrong)
                Text("Ebb only connects to the internet to check for updates and download them when you say so. Your screen time and app usage never leave this phone.",
                    style = T.small, color = Ebb.Muted, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

/** The "Incoming transmission" card for the top of Today. Takes no space unless an update is waiting, downloading or landed. */
@Composable
fun UplinkCard(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    if (!Uplink.isInitialized) return
    val open by rememberUpdatedState(onOpen)
    var shown by remember { mutableStateOf(false) }
    AndroidView(
        factory = { ctx ->
            UplinkBanner(ctx) { open() }.also { b ->
                shown = b.visibility == android.view.View.VISIBLE
                b.onVisibilityChanged = { shown = it }
            }
        },
        modifier = if (shown) modifier.fillMaxWidth().padding(top = 10.dp) else Modifier.fillMaxWidth().height(0.dp),
    )
}
