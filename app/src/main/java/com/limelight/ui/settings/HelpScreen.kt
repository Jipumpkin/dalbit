// 참고: 화면 틀은 ui/settings/SettingsScreen.kt, 시안 ui-prototype/build/src/Help.html에서는 상단 바와 패널 모양만.
package com.limelight.ui.settings

import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.limelight.R
import com.limelight.ui.glass.*
import com.limelight.ui.intro.IntroOnboardingPopup

/*
 * The help pages, for devices without a browser (utils/HelpLauncher): the web page in a panel under the top bar,
 * and a window while a page loads. The page itself and its history stay in HelpActivity.
 */

@Stable
class HelpModel {
    var loading by mutableStateOf(false)
    /** Back goes to the page before this one. */
    var canGoBack by mutableStateOf(false)
    /** The first page is there; until then the web view is a white sheet. */
    var shown by mutableStateOf(false)
}

fun showHelpScreen(activity: ComponentActivity, page: WebView, model: HelpModel, back: Runnable) {
    activity.enableEdgeToEdge()
    hideSystemStatusBar(activity)
    activity.setContent { HelpScreen(page, model, back::run) }
}

@Composable
private fun HelpScreen(page: WebView, model: HelpModel, back: () -> Unit) {
    val status = rememberDalbitStatus()
    var showIntro by remember { mutableStateOf(false) }
    LaunchedEffect(model.loading) { if (model.shown && !model.loading) page.requestFocus() }

    GlassScreen(wallpaper = { NightWallpaper() }) {
        // The page before this one, and the screen before that
        BackHandler(enabled = model.canGoBack) { back() }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxWidth < 720.dp
            val iconOnly = maxWidth < 480.dp
            val replayLabel = stringResource(R.string.intro_replay)
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                AndroidView(
                    { page },
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (compact) Modifier.padding(start = 16.dp, end = 16.dp, top = 112.dp, bottom = 12.dp)
                            else Modifier.padding(start = 24.dp, end = 24.dp, top = 116.dp, bottom = 24.dp)
                        )
                        .alpha(if (model.shown) 1f else 0f)
                        .clip(GlassShapes.Card),
                )
                // Nothing of the page yet: back still leaves
                if (!model.shown && !model.loading) Box(Modifier.align(Alignment.Center)) { GlassSpinner(28.dp, 3.dp) }
                DalbitTopBar(
                    status = status, title = stringResource(R.string.help),
                    onBack = back, backLabel = stringResource(R.string.applist_back),
                    actions = {
                        if (iconOnly) {
                            GlassIconButton(R.drawable.gl_ic_info, replayLabel, { showIntro = true })
                        } else {
                            GlassCapsule({ showIntro = true }, replayLabel) {
                                GlassIcon(R.drawable.gl_ic_info, 18.dp)
                                GlassText(replayLabel, GlassType.Label, maxLines = 1)
                            }
                        }
                    },
                )
            }
            // Nothing closes it: it goes when the page is there
            GlassPopup(Unit.takeIf { model.loading }, {}) {
                GlassNoticeCard(
                    R.drawable.gl_ic_help, stringResource(R.string.help_loading_title), stringResource(R.string.help_loading_msg),
                    width = 460.dp, end = { GlassSpinner(22.dp, 2.5.dp) },
                )
            }
            IntroOnboardingPopup(open = showIntro, onDismiss = { showIntro = false })
        }
    }
}
