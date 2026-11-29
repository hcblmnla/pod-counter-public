# pod-counter quickstart

Use Spring Boot 4, JDK 25, and one shared PostgreSQL table per group of replicas that share a rate limit.

## 1. Add the dependencies

Clone this repository next to your application. Add `includeBuild("../pod-counter")` to the application's `settings.gradle.kts`. In its `build.gradle.kts`, add:

```kotlin
dependencies {
    implementation("io.github.hcblmnla:pod-counter-spring-boot-starter:0.1.0")
    implementation("io.github.resilience4j:resilience4j-ratelimiter:2.3.0")
}
```

## 2. Configure PostgreSQL

Add [schema.sql](pod-counter-jdbc/schema.sql) to your application's migrations and apply it to the shared database. Set the same total RPS on every replica.

```yaml
spring:
  datasource:
    url: ${DB_URL}
    username: ${DB_USER}
    password: ${DB_PASSWORD}
rate-limiter:
  total-rps: 100
```

Set `DB_URL` to a JDBC URL such as `jdbc:postgresql://localhost:5432/app`. The starter creates a `PodQuota` bean when Spring configures a `JdbcTemplate`.

## 3. Enforce the quota

Put this class in a package scanned by your Spring Boot application.

```kotlin
import io.github.resilience4j.ratelimiter.RateLimiter
import io.github.resilience4j.ratelimiter.RateLimiterConfig
import java.time.Duration
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import podquota.PodQuota

@Configuration(proxyBeanMethods = false)
@EnableScheduling
class PodRateLimit(
    private val pods: PodQuota,
    @Value("\${rate-limiter.total-rps}") private val totalRps: Int,
) {
    private val limiter = RateLimiter.of(
        "outbound",
        RateLimiterConfig.custom()
            .limitForPeriod(1)
            .limitRefreshPeriod(Duration.ofSeconds(1))
            .timeoutDuration(Duration.ZERO)
            .build(),
    )

    @Volatile
    private var quota = 0

    @Scheduled(fixedDelayString = "\${pod-counter.heartbeat-interval:10s}")
    fun refresh() {
        pods.heartbeat()
        val next = pods.currentQuota(totalRps)
        if (next > 0 && next != quota) limiter.changeLimitForPeriod(next)
        quota = next
    }

    @Scheduled(fixedDelayString = "\${pod-counter.cleanup-interval:5m}")
    fun cleanup() {
        pods.cleanup()
    }

    fun acquirePermission(): Boolean = quota > 0 && limiter.acquirePermission()
}
```

Inject `PodRateLimit` where you call the downstream service. Proceed only when `acquirePermission()` returns `true`. For HTTP requests, return **429 Too Many Requests** otherwise.

Permission checks stay local. Each replica starts with zero quota and retains its last quota if a refresh fails. The combined traffic can briefly exceed the target while replicas adopt a new quota.
