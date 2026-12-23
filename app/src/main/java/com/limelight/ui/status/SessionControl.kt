// Continue and quit as AppView and PcView do them, for screens that are not bound to the computer service.
package com.limelight.ui.status

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.limelight.computers.ComputerManagerService
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.NvApp
import com.limelight.preferences.PreferenceConfiguration
import com.limelight.profiles.ProfilesManager
import com.limelight.utils.DebugStream
import com.limelight.utils.ServerHelper
import com.limelight.utils.UiHelper

/** What the session piece of the status panel does with the app that runs on a PC. */
class SessionControl(private val activity: Activity) {

    /** Continues the running app with its own settings, asking for a display preset as every start does. */
    fun resume(pc: StatusPc) = withManager(pc) { binder, details, app ->
        if (DebugStream.isDebugPc(pc.uuid)) activity.startActivity(DebugStream.startIntent(activity, app.appName, app.appId))
        else ServerHelper.doStart(activity, app, details, binder, ServerHelper.usesVirtualDisplay(activity, details, app))
    }

    /** Ends the running app, after the same question as everywhere else unless the user turned that off. */
    fun quit(pc: StatusPc) = withManager(pc) { binder, details, app ->
        val go = {
            val done = Runnable { activity.runOnUiThread { StatusPcs.ended(pc.uuid) } }
            if (DebugStream.isDebugPc(pc.uuid)) {
                DebugStream.running = 0
                done.run()
            } else ServerHelper.doQuit(activity, details, app, binder, done)
        }
        val overlay = ProfilesManager.getInstance().overlayFor(activity, ServerHelper.targetFor(details, app))
        if (PreferenceConfiguration.readPreferences(activity, overlay).confirmQuit) UiHelper.displayQuitConfirmationDialog(activity, go, null)
        else go()
    }

    private fun withManager(pc: StatusPc, use: (ComputerManagerService.ComputerManagerBinder, ComputerDetails, NvApp) -> Unit) {
        // The application holds the connection: the screen may be gone before the service answers
        val app = activity.applicationContext
        app.bindService(Intent(app, ComputerManagerService::class.java), object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                val binder = service as ComputerManagerService.ComputerManagerBinder
                Thread {
                    binder.waitForReady()
                    val polled = if (DebugStream.isDebugPc(pc.uuid)) DebugStream.pcDetails() else binder.getComputer(pc.uuid)
                    val running = StatusPcs.app(app, pc.uuid, pc.runningId) ?: NvApp("app", null, pc.runningId, false)
                    activity.runOnUiThread {
                        // The service has no address of a PC no list has polled yet
                        val details = if (polled?.activeAddress == null) StatusPcs.details(pc.uuid) else polled
                        if (details != null && !activity.isFinishing && !activity.isDestroyed) use(binder, details, running)
                        app.unbindService(this)
                    }
                }.start()
            }

            override fun onServiceDisconnected(name: ComponentName) {}
        }, Context.BIND_AUTO_CREATE)
    }
}
