package com.limelight.utils

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.limelight.BuildConfig
import com.limelight.R
import com.limelight.ui.DeckDialog
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Artemis KR: asks GitHub for the latest release of the KR fork and compares its tag
 * (e.g. "v20.2.6-kr.3") with this build's version name ("20.2.6-kr.2"). Nothing is
 * downloaded here: a newer release opens its page in the browser.
 */
object UpdateChecker {
    private const val API = "https://api.github.com/repos/Jipumpkin/artemis-kr/releases/latest"
    private const val RELEASES_PAGE = "https://github.com/Jipumpkin/artemis-kr/releases"

    @JvmStatic
    fun check(activity: Activity) {
        Toast.makeText(activity, R.string.update_checking, Toast.LENGTH_SHORT).show()
        val main = Handler(Looper.getMainLooper())
        Thread {
            var tag: String? = null
            var page = RELEASES_PAGE
            var notes = ""
            try {
                val conn = URL(API).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "ArtemisKR-UpdateCheck")
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    tag = json.optString("tag_name").ifEmpty { null }
                    page = json.optString("html_url").ifEmpty { RELEASES_PAGE }
                    notes = json.optString("name")
                }
                conn.disconnect()
            } catch (_: Exception) {
            }
            main.post { if (!activity.isFinishing) show(activity, tag, page, notes) }
        }.start()
    }

    private fun show(activity: Activity, tag: String?, page: String, name: String) {
        val current = BuildConfig.VERSION_NAME
        if (tag == null) {
            DeckDialog.confirm(activity, activity.getString(R.string.update_title),
                activity.getString(R.string.update_failed),
                listOf(DeckDialog.Button(activity.getString(R.string.update_open_page), false, Runnable { open(activity, RELEASES_PAGE) }),
                    DeckDialog.Button(activity.getString(android.R.string.ok), true, null)), null).show()
            return
        }
        val latest = tag.removePrefix("v")
        if (compare(latest, current) > 0) {
            val msg = activity.getString(R.string.update_available, latest, current) +
                (if (name.isNotBlank() && name != tag) "\n\n$name" else "")
            DeckDialog.confirm(activity, activity.getString(R.string.update_title), msg,
                listOf(DeckDialog.Button(activity.getString(R.string.update_later), false, null),
                    DeckDialog.Button(activity.getString(R.string.update_open_page), true, Runnable { open(activity, page) })), null).show()
        } else {
            DeckDialog.confirm(activity, activity.getString(R.string.update_title),
                activity.getString(R.string.update_latest, current),
                listOf(DeckDialog.Button(activity.getString(android.R.string.ok), true, null)), null).show()
        }
    }

    /** Compares the numbers in two version names in order: "20.2.6-kr.3" > "20.2.6-kr.2". */
    private fun compare(a: String, b: String): Int {
        val x = Regex("\\d+").findAll(a).map { it.value.toLong() }.toList()
        val y = Regex("\\d+").findAll(b).map { it.value.toLong() }.toList()
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    private fun open(activity: Activity, url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(activity, url, Toast.LENGTH_LONG).show()
        }
    }
}
