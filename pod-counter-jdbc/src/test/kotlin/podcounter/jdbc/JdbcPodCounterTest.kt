package podcounter.jdbc

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.assertions.throwables.shouldThrow
import org.springframework.jdbc.core.JdbcTemplate

class JdbcPodCounterTest : FunSpec({
    val postgres = TestPostgres()
    lateinit var jdbc: JdbcTemplate

    beforeSpec {
        postgres.start()
        jdbc = JdbcTemplate(postgres.dataSource())
    }

    afterSpec {
        postgres.close()
    }

    beforeTest {
        jdbc.execute("TRUNCATE pod_heartbeat")
    }

    test("generated IDs fit the six-character database column") {
        val format = Regex("[a-zA-Z]{6}")
        repeat(64) {
            JdbcPodCounter(jdbc).myPodId.matches(format) shouldBe true
        }
    }

    test("heartbeat preserves start time, updates liveness and orders ties by ID") {
        val a = JdbcPodCounter(jdbc)
        val b = JdbcPodCounter(jdbc)

        a.heartbeat()
        val first = a.listLivePods().single()

        jdbc.update("UPDATE pod_heartbeat SET last_seen_at = NOW() - INTERVAL '40 seconds'")
        a.listLivePods() shouldBe emptyList()

        a.heartbeat()
        a.listLivePods().single() shouldBe first

        b.heartbeat()
        jdbc.update("UPDATE pod_heartbeat SET started_at = NOW()")
        a.listLivePods().map { it.id } shouldBe listOf(a.myPodId, b.myPodId).sorted()
    }

    test("cleanup retains rows between ttl and five ttl") {
        val a = JdbcPodCounter(jdbc)
        val b = JdbcPodCounter(jdbc)

        a.heartbeat()
        b.heartbeat()

        jdbc.update("UPDATE pod_heartbeat SET last_seen_at = NOW() - INTERVAL '40 seconds'")
        jdbc.update(
            """
                UPDATE pod_heartbeat
                SET last_seen_at = NOW() - INTERVAL '151 seconds'
                WHERE pod_id = ?
            """.trimIndent(), b.myPodId
        )

        a.cleanup()

        val listPods = jdbc.queryForList("SELECT pod_id FROM pod_heartbeat", String::class.java)
        listPods shouldBe listOf(a.myPodId)
    }

    test("collision cannot renew another instance or claim its quota") {
        val a = JdbcPodCounter(jdbc)
        a.heartbeat()

        jdbc.update("UPDATE pod_heartbeat SET owner_id = gen_random_uuid()")

        shouldThrow<IllegalStateException> { a.heartbeat() }
        shouldThrow<IllegalStateException> { a.listLivePods() }
    }
})
