package io.github.boulea7.openstereo.app.support

import io.github.boulea7.openstereo.app.ports.CheckpointStore
import io.github.boulea7.openstereo.app.ports.Clock
import io.github.boulea7.openstereo.app.ports.FrameScheduler
import io.github.boulea7.openstereo.data.OpenResumeEntry
import java.util.PriorityQueue

/** 手动时钟：测试显式推进 elapsedRealtime / nowMillis。 */
class MutableClock(
    var elapsed: Long = 0L,
    var nowMillis: Long = 0L,
) : Clock {
    override fun elapsedRealtime(): Long = elapsed
    override fun nowMillis(): Long = nowMillis

    fun advance(ms: Long) {
        elapsed += ms
        nowMillis += ms
    }
}

/**
 * 确定性调度器：任务按虚拟时间排序；[post] 立即到期，[postDelayed] 排在未来。
 * [runDue] 执行所有当前时刻到期的任务（含执行中新投递的同刻任务），
 * [advance] 推进虚拟时间并执行到期任务。
 */
class ManualScheduler : FrameScheduler {
    private data class Task(val at: Long, val seq: Long, val action: () -> Unit)

    private val queue = PriorityQueue(compareBy<Task> { it.at }.thenBy { it.seq })
    private var seq = 0L
    var nowMs: Long = 0L
        private set
    var shutdown: Boolean = false
        private set

    override fun post(action: () -> Unit) {
        if (!shutdown) queue.add(Task(nowMs, seq++, action))
    }

    override fun postDelayed(delayMs: Long, action: () -> Unit) {
        if (!shutdown) queue.add(Task(nowMs + delayMs.coerceAtLeast(0L), seq++, action))
    }

    override fun removeCallbacks(action: () -> Unit) {
        queue.removeAll { it.action === action }
    }

    override fun shutdown() {
        shutdown = true
        queue.clear()
    }

    /** 执行所有 at <= nowMs 的任务，直到没有到期任务。 */
    fun runDue() {
        while (true) {
            val next = queue.peek() ?: return
            if (next.at > nowMs) return
            queue.poll().action()
        }
    }

    /** 推进虚拟时间 [ms] 并运行到期任务。 */
    fun advance(ms: Long) {
        nowMs += ms.coerceAtLeast(0L)
        runDue()
    }

    fun pendingCount(): Int = queue.size
}

/** 内存检查点存储：记录每次 save，并可配置授权校验结果。 */
class InMemoryCheckpointStore(
    var accessible: (String) -> Boolean = { true },
) : CheckpointStore {
    val entries = mutableListOf<OpenResumeEntry>()
    var loadCount = 0
        private set

    override fun load(): OpenResumeEntry? {
        loadCount++
        return entries.lastOrNull()
    }

    override fun save(entry: OpenResumeEntry) {
        entries.add(entry)
    }

    override fun clear() {
        entries.clear()
    }

    override fun isUriAccessible(uri: String): Boolean = accessible(uri)

    fun last(): OpenResumeEntry? = entries.lastOrNull()
    val saveCount: Int get() = entries.size
}
