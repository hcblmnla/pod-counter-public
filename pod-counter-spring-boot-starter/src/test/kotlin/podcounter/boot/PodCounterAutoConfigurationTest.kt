package podcounter.boot

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.FilteredClassLoader
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import podcounter.PodCounter
import podquota.PodQuota

class PodCounterAutoConfigurationTest : FunSpec({
    val context = ApplicationContextRunner().withConfiguration(
        AutoConfigurations.of(PodCounterAutoConfiguration::class.java),
    )

    val withJdbc = context.withBean(JdbcTemplate::class.java, {
        JdbcTemplate(DriverManagerDataSource("jdbc:missing:test"))
    })

    test("one quota bean serves both contracts without Micrometer") {
        withJdbc
            .withClassLoader(FilteredClassLoader("io.micrometer"))
            .withPropertyValues("pod-counter.metrics.enabled=true")
            .run {
                it.getBean(PodCounter::class.java) shouldBe it.getBean(PodQuota::class.java)
            }
    }

    test("no JDBC infrastructure means no counter") {
        context.run { it.getBeansOfType(PodCounter::class.java).size shouldBe 0 }
    }

    test("user counter takes precedence") {
        val custom = object : PodCounter {
            override val myPodId = "manual"
            override fun listLivePods() = emptyList<podcounter.Pod>()
            override fun heartbeat() {}
            override fun cleanup() {}
        }

        withJdbc.withBean(PodCounter::class.java, { custom }).run {
            it.getBean(PodCounter::class.java) shouldBe custom
        }
    }

    test("metrics record JDBC and refresh failures and preserve exceptions") {
        withJdbc.withBean(MeterRegistry::class.java, { SimpleMeterRegistry() })
            .withPropertyValues("pod-counter.metrics.enabled=true").run { ctx ->
                val quota = ctx.getBean(PodQuota::class.java)
                val metrics = ctx.getBean(MeterRegistry::class.java)

                shouldThrow<DataAccessException> {
                    quota.heartbeat()
                }

                shouldThrow<DataAccessException> {
                    quota.currentQuota(5)
                }

                for (name in listOf("podcounter.heartbeat", "podcounter.quota.refresh")) {
                    metrics.get(name).tag("result", "failure").counter().count() shouldBe 1.0
                    metrics.get("$name.duration").timer().count() shouldBe 1L
                }
            }
    }
})
