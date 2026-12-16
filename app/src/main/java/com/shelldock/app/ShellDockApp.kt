package com.shelldock.app

import android.app.Application
import com.shelldock.app.data.Graph

class ShellDockApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
    }
}
