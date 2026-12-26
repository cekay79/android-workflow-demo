package de.cekay.workflowdemo

import android.app.Application
import com.google.firebase.FirebaseApp
import de.cekay.workflowdemo.logging.RemoteDebugLogger

class WorkflowDemoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseApp.initializeApp(this)
        RemoteDebugLogger.init(this)
    }
}
