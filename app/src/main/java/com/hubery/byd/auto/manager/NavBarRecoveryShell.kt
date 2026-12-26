package com.hubery.byd.auto.manager

internal object NavBarRecoveryShell {
    const val PACKAGE_NAME = "com.hubery.byd.auto"
    const val CORE_SERVICE_COMPONENT = "com.hubery.byd.auto/.service.BYDCoreService"
    const val SCHEDULE_MARKER = "__HUBERY_RELAUNCH_SCHEDULED__"

    /**
     * 必须让 force-stop 和后续重启命令运行在独立于 App 进程的 shell 中。
     * 之前把整条命令交给 App 内的 ADB 客户端执行，force-stop 会连同客户端
     * 进程一起杀掉，后面的 am start 没有机会执行。
     *
     * 重启时只拉起 BYDCoreService（其 onCreate 会重新走提权 + 导航栏恢复），
     * 不要再 am start MainActivity：该自愈路径在开机阶段最容易被触发
     * （系统无障碍绑定慢），拉起主界面会表现为“每次开机都弹出 App 主界面”。
     */
    fun buildDetachedRelaunchCommand(): String {
        return "trap '' HUP; " +
            "/system/bin/nohup /system/bin/setsid /system/bin/sh -c '" +
            "sleep 2; " +
            "am force-stop $PACKAGE_NAME; " +
            "sleep 1; " +
            "am start-foreground-service -n $CORE_SERVICE_COMPONENT" +
            "' </dev/null >/dev/null 2>&1 & " +
            "sleep 1; " +
            "echo $SCHEDULE_MARKER"
    }

    fun isScheduleConfirmed(output: String?): Boolean {
        return output.orEmpty()
            .lineSequence()
            .any { it.trim() == SCHEDULE_MARKER }
    }
}
