package com.hubery.byd.auto.ui

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout

class LockScreenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // 全屏，保持屏幕常亮（虽然是黑屏），隐藏导航栏和状态栏
        window.addFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN
            or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )
        
        // 尝试降低亮度为0，达到熄屏效果（LCD屏幕可能还是会有背光，OLED就是纯黑）
        val layoutParams = window.attributes
        layoutParams.screenBrightness = 0.0f
        window.attributes = layoutParams
        
        val layout = FrameLayout(this)
        layout.setBackgroundColor(Color.BLACK)
        layout.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, 
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        
        // 触摸退出息屏
        layout.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                finish()
                overridePendingTransition(0, 0)
                true
            } else {
                false
            }
        }
        
        setContentView(layout)
    }
}
