// 참고: ui/pcs/NetworkTestWindow.kt (기다리는 창이 결과로 바뀌는 방법).
package com.limelight.utils

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.limelight.BuildConfig
import com.limelight.R
import com.limelight.ui.glass.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Asks GitHub for the latest release and compares its tag (e.g. "v20.2.6.4") with this build's version name ("20.2.6-kr.3").
 * Nothing is downloaded here: a newer release opens its page in the browser. The window can be closed at any time: nobody hears
 * of the answer then.
 */
class UpdateChecker private constructor(activity: Activity) : GlassWindow(activity) {
    /** [tag] is null when GitHub did not answer. */
    private class Release(val tag: String?, val page: String, val name: String) {
        val version = tag?.removePrefix("v").orEmpty()
        val newer = tag != null && compare(version, BuildConfig.VERSION_NAME) > 0
    }

    /** null while GitHub is asked. */
    private var release by mutableStateOf<Release?>(null)
    private val main = FocusRequester()

    override val step: Any? get() = release

    override fun first(step: Any?) = if (step != null) main else null

    private fun start() = Thread {
        val found = ask()
        activity.runOnUiThread { if (open) release = found }
    }.start()

    /** The buttons are there until the window has gone: only the first one hit counts. */
    private fun press(action: () -> Unit) {
        if (!open) return
        close()
        action()
    }

    @Composable
    override fun Content(step: Any?) {
        val release = step as Release?
        val title = stringResource(R.string.update_title)
        when {
            release == null -> GlassNoticeCard(
                R.drawable.gl_ic_refresh, title, stringResource(R.string.update_checking), end = { GlassSpinner(22.dp, 2.5.dp) },
            ) { GlassPill(stringResource(R.string.cancel), ::close, tone = ButtonTone.Ghost) }
            release.tag == null -> GlassNoticeCard(R.drawable.gl_ic_warn, title, stringResource(R.string.update_failed), tone = BadgeTone.Warn) {
                GlassPill(stringResource(R.string.update_open_page), { press { show(release.page) } }, icon = R.drawable.gl_ic_globe)
                GlassPill(stringResource(android.R.string.ok), { press {} }, Modifier.focusRequester(main), tone = ButtonTone.Accent)
            }
            release.newer -> GlassNoticeCard(
                R.drawable.gl_ic_download, title,
                stringResource(R.string.update_available, release.version, BuildConfig.VERSION_NAME) +
                    if (release.name.isNotBlank() && release.name != release.tag) "\n\n${release.name}" else "",
                tone = BadgeTone.Accent,
            ) {
                GlassPill(stringResource(R.string.update_later), { press {} })
                GlassPill(
                    stringResource(R.string.update_open_page), { press { show(release.page) } }, Modifier.focusRequester(main),
                    icon = R.drawable.gl_ic_globe, tone = ButtonTone.Accent,
                )
            }
            else -> GlassNoticeCard(
                R.drawable.gl_ic_check, title, stringResource(R.string.update_latest, BuildConfig.VERSION_NAME), tone = BadgeTone.Ok,
            ) { GlassPill(stringResource(android.R.string.ok), { press {} }, Modifier.focusRequester(main), tone = ButtonTone.Accent) }
        }
    }

    private fun show(url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            android.widget.Toast.makeText(activity, url, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        private const val API = "https://api.github.com/repos/Jipumpkin/dalbit/releases/latest"
        private const val RELEASES_PAGE = "https://github.com/Jipumpkin/dalbit/releases"

        /** Main thread only. */
        @JvmStatic
        fun check(activity: Activity) {
            if (isOpen<UpdateChecker>(activity)) return
            val window = UpdateChecker(activity)
            if (window.show()) window.start()
        }

        private fun ask(): Release {
            try {
                val conn = URL(API).openConnection() as HttpURLConnection
                try {
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000
                    conn.setRequestProperty("Accept", "application/vnd.github+json")
                    conn.setRequestProperty("User-Agent", "ArtemisKR-UpdateCheck")
                    if (conn.responseCode == 200) {
                        val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                        return Release(json.optString("tag_name").ifEmpty { null }, json.optString("html_url").ifEmpty { RELEASES_PAGE }, json.optString("name"))
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (_: Exception) {
            }
            return Release(null, RELEASES_PAGE, "")
        }

        /** Compares the numbers in two version names in order: "20.2.6.4" > "20.2.6-kr.3". */
        private fun compare(a: String, b: String): Int {
            val x = Regex("\\d+").findAll(a).map { it.value.toLong() }.toList()
            val y = Regex("\\d+").findAll(b).map { it.value.toLong() }.toList()
            for (i in 0 until maxOf(x.size, y.size)) {
                val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
                if (c != 0) return c
            }
            return 0
        }
    }
}
