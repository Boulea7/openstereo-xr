package io.github.boulea7.openstereo.app

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import io.github.boulea7.openstereo.app.ports.FrameScheduler
import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch

/**
 * 生产环境调度拓扑（WP6）：
 *
 * - [ProductionFrameScheduler] 把控制器的串行状态机 / 打开回调 / 渲染循环投递到
 *   单条专用 `openstereo-stereo-frames` [HandlerThread]（串行、后台优先级），
 *   使媒体解码取帧（[io.github.boulea7.openstereo.app.ports.MediaFrameSource.renderAt]）
 *   与 DIBR 合成不占用主线程；控制器本身不持有 Android View，StateFlow 线程安全。
 * - [AndroidMainBridge] 是「主线程桥」：vendored `MovieAudio` 的 prepare/play/
 *   pause/seek/setMuted/close 契约要求主线程（见 MovieAudio.mainThread 检查），
 *   [io.github.boulea7.openstereo.app.ports.android.AndroidAudioPort] 经此桥把
 *   音频调用切回主线程；需要返回值的调用在帧线程上同步等待主线程执行完成。
 *
 * 线程模型的真机帧率 / MiDaS 延迟 / 30 分钟 soak 属头显侧验收项（任务书 WP6
 * 明确 deferred）；本文件只保证编译与纯 JVM 逻辑测试，不写依赖设备的断言。
 */
class ProductionFrameScheduler(
    private val frameThread: HandlerThread = HandlerThread(
        "openstereo-stereo-frames",
        Process.THREAD_PRIORITY_DEFAULT,
    ).also { it.start() },
) : FrameScheduler {

    private val frameHandler = Handler(frameThread.looper)
    private val wrappers = WeakHashMap<() -> Unit, Runnable>()

    override fun post(action: () -> Unit) {
        frameHandler.post(wrap(action))
    }

    override fun postDelayed(delayMs: Long, action: () -> Unit) {
        frameHandler.postDelayed(wrap(action), delayMs.coerceAtLeast(0L))
    }

    override fun removeCallbacks(action: () -> Unit) {
        wrappers.remove(action)?.let { frameHandler.removeCallbacks(it) }
    }

    override fun shutdown() {
        frameHandler.removeCallbacksAndMessages(null)
        wrappers.clear()
        frameThread.quitSafely()
    }

    /** 供帧管线（未来的解码 / 合成 worker）直接投递到 stereo-frames 线程。 */
    fun postFrame(action: () -> Unit) {
        frameHandler.post(action)
    }

    private fun wrap(action: () -> Unit): Runnable =
        wrappers.getOrPut(action) { Runnable { action() } }
}

/**
 * 主线程桥：把 Android 框架契约调用（MovieAudio / 未来的主线程 UI 胶水）
 * 切到主 Looper。已在主线程时直接执行，避免无谓投递与锁。
 */
object AndroidMainBridge {
    private val mainHandler = Handler(Looper.getMainLooper())

    /** 投递到主线程异步执行（不等待）。 */
    fun postOnMain(action: () -> Unit) {
        mainHandler.post(action)
    }

    /**
     * 在主线程同步执行 [block] 并返回其结果；若当前已在主线程则直接执行。
     * 后台线程调用时用 [CountDownLatch] 等待主线程任务完成；[block] 抛出的
     * 异常原样抛回调用方。
     */
    fun <T> runBlockingOnMain(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return block()
        }
        val latch = CountDownLatch(1)
        var result: Any? = null
        var error: Throwable? = null
        mainHandler.post {
            try {
                result = block()
            } catch (t: Throwable) {
                error = t
            } finally {
                latch.countDown()
            }
        }
        latch.await()
        error?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }
}
