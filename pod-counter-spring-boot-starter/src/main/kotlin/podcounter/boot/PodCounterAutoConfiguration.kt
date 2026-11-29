package podcounter.boot

import io.micrometer.core.instrument.MeterRegistry
import java.time.Duration
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.jdbc.core.JdbcTemplate
import podcounter.PodCounter
import podcounter.jdbc.JdbcPodCounter
import podcounter.jdbc.PodCounterProperties
import podquota.PodQuota

private const val METRICS_AUTO_CONFIG = "org.springframework.boot.micrometer.metrics.autoconfigure"

@ConfigurationProperties("pod-counter")
data class PodCounterSettings(
    val heartbeatInterval: Duration = Duration.ofSeconds(10),
    val ttl: Duration = Duration.ofSeconds(30),
    val cleanupInterval: Duration = Duration.ofMinutes(5),
)

fun interface PodQuotaFactory {
    fun create(counter: JdbcPodCounter): PodQuota
}

@AutoConfiguration(
    afterName = [
        "org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration",
        "$METRICS_AUTO_CONFIG.CompositeMeterRegistryAutoConfiguration",
        "$METRICS_AUTO_CONFIG.export.simple.SimpleMetricsExportAutoConfiguration",
    ],
)
@EnableConfigurationProperties(PodCounterSettings::class)
class PodCounterAutoConfiguration {
    @Bean
    @ConditionalOnBean(JdbcTemplate::class)
    @ConditionalOnMissingBean(PodCounter::class)
    fun podQuota(
        jdbc: JdbcTemplate,
        settings: PodCounterSettings,
        factories: ObjectProvider<PodQuotaFactory>,
    ): PodQuota {
        val properties = PodCounterProperties(
            heartbeatInterval = settings.heartbeatInterval,
            ttl = settings.ttl,
            cleanupInterval = settings.cleanupInterval,
        )

        val counter = JdbcPodCounter(
            jdbc = jdbc,
            properties = properties,
        )

        return factories.getIfAvailable()?.create(counter) ?: PodQuota(counter)
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = ["io.micrometer.core.instrument.MeterRegistry"])
    @ConditionalOnProperty(prefix = "pod-counter.metrics", name = ["enabled"], havingValue = "true")
    class MetricsConfiguration {
        @Bean
        fun meteredPodQuotaFactory(registries: ObjectProvider<MeterRegistry>) =
            PodQuotaFactory { counter ->
                registries.getIfAvailable()?.let { meteredQuota(counter, it) } ?: PodQuota(counter)
            }
    }
}
