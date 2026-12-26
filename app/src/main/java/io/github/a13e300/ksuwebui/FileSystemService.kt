package io.github.a13e300.ksuwebui

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.annotation.MainThread
import com.topjohnwu.superuser.ipc.RootService
import com.topjohnwu.superuser.nio.FileSystemManager
import java.util.concurrent.CopyOnWriteArraySet

class FileSystemService : RootService() {
    override fun onBind(intent: Intent): IBinder {
        return FileSystemManager.getService()
    }

    interface Listener {
        fun onServiceAvailable(fs: FileSystemManager)
        fun onLaunchFailed()
    }

    companion object {
        private sealed class Status {
            data object Uninitialized : Status()
            data object CheckRoot : Status()
            data class ServiceAvailable(val fs: FileSystemManager) : Status()
        }

        private var status: Status = Status.Uninitialized
        private val connection = object : ServiceConnection {
            override fun onServiceConnected(p0: ComponentName, p1: IBinder) {
                val fs = FileSystemManager.getRemote(p1)
                status = Status.ServiceAvailable(fs)
                pendingListeners.forEach { l ->
                    l.onServiceAvailable(fs)
                    pendingListeners.remove(l)
                }
            }

            override fun onServiceDisconnected(p0: ComponentName) {
                // root 服务进程已退出（通常是被系统回收），
                // 这里必须把状态清掉并通知等待者，否则界面会永远停在 Loading。
                status = Status.Uninitialized
                pendingListeners.forEach { l ->
                    l.onLaunchFailed()
                    pendingListeners.remove(l)
                }
            }

        }
        private val pendingListeners = CopyOnWriteArraySet<Listener>()

        @MainThread
        fun start(listener: Listener) {
            (status as? Status.ServiceAvailable)?.let {
                listener.onServiceAvailable(it.fs)
                return
            }
            pendingListeners.add(listener)
            if (status == Status.Uninitialized) {
                checkRoot()
            }
        }

        private fun checkRoot() {
            status = Status.CheckRoot
            App.executor.submit {
                // 复用主 shell 判断 root，不再单独 build 一个 shell。
                // 首次调用会 spawn 一次 su，之后整个进程生命周期都不会再申请。
                val isRoot = runCatching { rootShell().isRoot }.getOrDefault(false)
                App.handler.post {
                    if (isRoot) {
                        launchService()
                    } else {
                        // 授权被拒时丢弃缓存里的非 root shell，用户下次授权后可以重新创建
                        runCatching { rootShell().close() }
                        status = Status.Uninitialized
                        pendingListeners.forEach { l ->
                            l.onLaunchFailed()
                            pendingListeners.remove(l)
                        }
                    }
                }
            }
        }

        private fun launchService() {
            bind(Intent(App.instance, FileSystemService::class.java), connection)
        }

        fun removeListener(listener: Listener) {
            pendingListeners.remove(listener)
        }
    }
}
