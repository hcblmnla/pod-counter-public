package podcounter.jdbc

import java.time.Duration
import java.util.UUID
import org.springframework.jdbc.core.JdbcTemplate
import podcounter.Pod
import podcounter.PodCounter

data class PodCounterProperties(
    val heartbeatInterval: Duration = Duration.ofSeconds(10),
    val ttl: Duration = Duration.ofSeconds(30),
    val cleanupInterval: Duration = Duration.ofMinutes(5),
) {
    init {
        require(heartbeatInterval.toMillis() > 0 && heartbeatInterval < ttl) {
            "heartbeatInterval must be at least 1 ms and shorter than ttl"
        }

        require(cleanupInterval.toMillis() > 0) {
            "cleanupInterval must be at least 1 ms"
        }
    }
}

class JdbcPodCounter(
    private val jdbc: JdbcTemplate,
    properties: PodCounterProperties = PodCounterProperties(),
) : PodCounter {
    private val ttlMillis = properties.ttl.toMillis()
    private val owner = UUID.randomUUID()

    override val myPodId = buildString {
        val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
        repeat(6) { append(letters.random()) }
    }

    override fun heartbeat() {
        val changed = jdbc.update(
            """
            INSERT INTO pod_heartbeat (pod_id, owner_id, last_seen_at, started_at)
            VALUES (?, ?, NOW(), NOW())
            ON CONFLICT (pod_id) DO UPDATE SET last_seen_at = NOW()
            WHERE pod_heartbeat.owner_id = EXCLUDED.owner_id
            """.trimIndent(),
            myPodId, owner,
        )

        check(changed == 1) {
            "Pod ID collision for $myPodId. Restart this instance."
        }
    }

    override fun listLivePods(): List<Pod> = jdbc.query(
        """
        SELECT pod_id, owner_id, started_at FROM pod_heartbeat
        WHERE last_seen_at > NOW() - (? * INTERVAL '1 millisecond')
        ORDER BY started_at, pod_id
        """.trimIndent(),
        { rs, _ ->
            val id = rs.getString("pod_id")

            check(id != myPodId || rs.getObject("owner_id", UUID::class.java) == owner) {
                "Pod ID collision for $myPodId. Restart this instance."
            }

            Pod(
                id = id,
                startedAt = rs.getTimestamp("started_at").toInstant(),
            )
        },
        ttlMillis,
    )

    fun deleteExpired(): Int = jdbc.update(
        "DELETE FROM pod_heartbeat WHERE last_seen_at < NOW() - (? * INTERVAL '5 milliseconds')",
        ttlMillis,
    )

    override fun cleanup() {
        deleteExpired()
    }
}
