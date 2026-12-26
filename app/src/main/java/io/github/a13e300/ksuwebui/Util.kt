package io.github.a13e300.ksuwebui

import com.topjohnwu.superuser.Shell

/**
 * 进程内共享的 root shell。
 *
 * Shell.getShell() 会缓存"主 shell"：只在首次调用时 spawn 一次 `su`，
 * 之后所有命令都复用同一个 root 进程，不会再向 root 管理器发起新的授权请求。
 *
 * 之前每次执行命令都 Shell.Builder.build()，等于每条命令都新起一个 su 进程，
 * 于是每开一次 App / 每调一次 ksu.exec 都会弹一次授权提示与 toast。
 */
fun rootShell(): Shell = Shell.getShell()

inline fun <T> withRootShell(block: Shell.() -> T): T = rootShell().block()
