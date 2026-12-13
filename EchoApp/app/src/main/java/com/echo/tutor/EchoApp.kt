package com.echo.tutor

import android.app.Application
import android.os.Build
import android.webkit.WebView

class EchoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // 部分机型（Android 9 以下）首次初始化 WebView 有额外开销，
        // 这里不做任何预热，保持启动最快。
    }
}
