package io.github.boulea7.openstereo.depth

import io.github.boulea7.openstereo.app.DepthMode
import io.github.boulea7.openstereo.app.ports.DepthEngineFactory
import io.github.boulea7.openstereo.app.ports.DepthEnginePort
import io.github.boulea7.openstereo.app.ports.DepthResult
import io.github.boulea7.openstereo.app.ports.FramePixels
import java.util.concurrent.ExecutorService
import java.util.concurrent.FutureTask

/** All depth-port operations, including closing after the last submitted frame, are in FIFO order. */
internal class DepthWorker(private val factory: DepthEngineFactory, private val executor: ExecutorService?) {
    private var engine: DepthEnginePort? = null

    fun submit(frame: FramePixels, mode: DepthMode, map: String? = null): FutureTask<DepthResult> {
        val task = FutureTask {
            val port = engine ?: factory.create().also { engine = it }
            port.depthFor(frame, mode, map)
        }
        if (executor == null) task.run() else executor.execute(task)
        return task
    }

    fun close() {
        val finish = Runnable { engine?.close(); engine = null }
        if (executor == null) finish.run() else {
            executor.execute(finish)
            executor.shutdown()
        }
    }
}
