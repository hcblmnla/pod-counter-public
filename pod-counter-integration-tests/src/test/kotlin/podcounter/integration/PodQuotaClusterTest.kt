package podcounter.integration

import io.github.resilience4j.ratelimiter.RateLimiter
import io.github.resilience4j.ratelimiter.RateLimiterConfig
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.function.Supplier
import org.springframework.boot.test.util.TestPropertyValues
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.jdbc.core.JdbcTemplate
import podcounter.boot.PodCounterAutoConfiguration
import podcounter.jdbc.TestPostgres
import podquota.PodQuota

class PodQuotaClusterTest : FunSpec({
    val postgres = TestPostgres()

    beforeSpec { postgres.start() }
    afterSpec { postgres.close() }
    beforeTest { JdbcTemplate(postgres.dataSource()).execute("TRUNCATE pod_heartbeat") }

    test("four pods share 101 RPS under load and redistribute after one stops") {
        withFourPods(postgres) { traffic, pods ->
            val initial = pods.map { it.refresh(101) }
            initial shouldBe listOf(26, 25, 25, 25)
            verifyLoad(traffic, pods, initial)

            val stopped = pods.last()
            stopped.checkHeartbeat()
            stopped.close()

            val remaining = pods.dropLast(1)
            val registry = remaining.first().counter
            val stoppedId = stopped.counter.myPodId
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)

            val isStopped = {
                registry.listLivePods().any { it.id == stoppedId } && System.nanoTime() < deadline
            }

            while (isStopped()) {
                Thread.sleep(100)
            }

            val updated = remaining.map { it.refresh(101) }
            updated shouldBe listOf(34, 34, 33)
            verifyLoad(traffic, remaining, updated)
        }
    }

    test("at 3 RPS the fourth pod rejects all traffic across refills") {
        withFourPods(postgres) { traffic, pods ->
            val last = pods.last()
            last.acquirePermission() shouldBe false

            // Leave a positive limit in the underlying limiter before switching to zero.
            pods.map { it.refresh(4) } shouldBe listOf(1, 1, 1, 1)
            last.acquirePermission() shouldBe true

            val quotas = pods.map { it.refresh(3) }
            quotas shouldBe listOf(1, 1, 1, 0)
            last.acquirePermission() shouldBe false
            verifyLoad(traffic, pods, quotas)

            pods.first().counter.listLivePods().map { it.id } shouldBe pods.map {
                it.counter.myPodId
            }

            pods.map { it.refresh(3) } shouldBe quotas
            last.acquirePermission() shouldBe false
        }
    }
})

private class TestPod(private val context: AnnotationConfigApplicationContext) : AutoCloseable {
    val counter = context.getBean(PodQuota::class.java)

    private val limiter = RateLimiter.of(
        counter.myPodId,
        RateLimiterConfig.custom()
            .limitForPeriod(1)
            .limitRefreshPeriod(Duration.ofSeconds(1))
            .timeoutDuration(Duration.ZERO)
            .build(),
    )

    private var heartbeat: ScheduledFuture<*>? = null

    @Volatile
    private var quota = 0

    fun register(scheduler: ScheduledExecutorService) {
        counter.heartbeat()
        heartbeat = scheduler.scheduleWithFixedDelay(
            { counter.heartbeat() },
            250,
            250,
            TimeUnit.MILLISECONDS,
        )
    }

    fun refresh(totalRps: Int): Int {
        val newQuota = counter.currentQuota(totalRps)
        if (newQuota > 0 && newQuota != quota) limiter.changeLimitForPeriod(newQuota)

        quota = newQuota
        return newQuota
    }

    fun acquirePermission(): Boolean = quota > 0 && limiter.acquirePermission()

    fun checkHeartbeat() {
        heartbeat?.takeIf { it.isDone && !it.isCancelled }?.get()
    }

    override fun close() {
        heartbeat?.cancel(false)
        context.close()
    }
}

private fun withFourPods(postgres: TestPostgres, test: (ExecutorService, List<TestPod>) -> Unit) {
    val pods = mutableListOf<TestPod>()
    Executors.newScheduledThreadPool(4).use { scheduler ->
        Executors.newVirtualThreadPerTaskExecutor().use { traffic ->
            try {
                repeat(4) { pods += startPod(postgres) }
                val byId = pods.associateBy { it.counter.myPodId }
                byId.size shouldBe 4

                traffic.invokeAll(
                    pods.map { pod -> Callable { pod.register(scheduler) } },
                    10,
                    TimeUnit.SECONDS,
                ).forEach { it.get() }

                val live = pods.first().counter.listLivePods()
                live.map { it.id }.toSet() shouldBe byId.keys

                test(traffic, live.map { byId.getValue(it.id) })
                pods.forEach { it.checkHeartbeat() }
            } finally {
                pods.asReversed().forEach { it.close() }
            }
        }
    }
}

private fun startPod(postgres: TestPostgres): TestPod {
    val context = AnnotationConfigApplicationContext()
    try {
        TestPropertyValues.of(
            "pod-counter.heartbeat-interval=250ms",
            "pod-counter.ttl=2s",
        ).applyTo(context)

        context.registerBean(
            JdbcTemplate::class.java,
            Supplier { JdbcTemplate(postgres.dataSource()) },
        )

        context.register(PodCounterAutoConfiguration::class.java)
        context.refresh()

        return TestPod(context)
    } catch (ex: Exception) {
        context.close()
        throw ex
    }
}

private fun verifyLoad(traffic: ExecutorService, pods: List<TestPod>, quotas: List<Int>) {
    val jobs = pods.zip(quotas).map { (pod, quota) ->
        Callable {
            var attempts = 0
            var accepted = 0

            if (quota > 0) {
                // Drain the current window and align measurement to the next refill.
                while (pod.acquirePermission()) {
                    // Discard warm-up permits.
                }
                while (!pod.acquirePermission()) Thread.sleep(1)
                attempts++
                accepted++
            }

            val durationMillis = if (quota == 0) 3100L else 2850L
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(durationMillis)

            while (System.nanoTime() < deadline) {
                if (pod.acquirePermission()) accepted++
                attempts++
                Thread.sleep(2)
            }

            (attempts >= 100) shouldBe true
            accepted shouldBe quota * 3
            attempts to accepted
        }
    }

    val results = traffic.invokeAll(jobs, 15, TimeUnit.SECONDS).map { it.get() }
    val attempts = results.map { it.first }
    val expected = results.map { it.second }

    println("quotas=$quotas attempts=$attempts accepted=$expected")
}
