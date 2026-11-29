package podcounter.boot

import io.micrometer.core.instrument.MeterRegistry
import java.util.concurrent.atomic.AtomicInteger
import podcounter.Pod
import podcounter.PodCounter
import podcounter.jdbc.JdbcPodCounter
import podquota.PodQuota

private class Operation(registry: MeterRegistry, name: String) {
    private val success = registry.counter(name, "result", "success")
    private val failure = registry.counter(name, "result", "failure")
    private val duration = registry.timer("$name.duration")

    fun <T : Any> record(action: () -> T): T = duration.recordCallable {
        try {
            action().also { success.increment() }
        } catch (ex: Exception) {
            failure.increment()
            throw ex
        }
    }!!
}

internal fun meteredQuota(counter: JdbcPodCounter, registry: MeterRegistry): PodQuota {
    val pods = AtomicInteger()
    val quota = AtomicInteger()

    registry.gauge("podcounter.pods", pods)
    registry.gauge("podcounter.quota.current", quota)

    val heartbeat = Operation(registry, "podcounter.heartbeat")
    val refresh = Operation(registry, "podcounter.quota.refresh")
    val deleted = registry.counter("podcounter.cleanup.deleted")

    val measured = object : PodCounter by counter {
        override fun heartbeat() = heartbeat.record { counter.heartbeat() }
        override fun listLivePods(): List<Pod> = counter.listLivePods().also { pods.set(it.size) }
        override fun cleanup() = deleted.increment(counter.deleteExpired().toDouble())
    }

    return object : PodQuota(measured) {
        override fun currentQuota(totalRps: Int) = refresh.record {
            super.currentQuota(totalRps).also { quota.set(it) }
        }
    }
}
