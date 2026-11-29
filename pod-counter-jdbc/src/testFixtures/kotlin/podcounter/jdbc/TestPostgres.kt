package podcounter.jdbc

import java.util.Properties
import java.util.UUID
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.testcontainers.postgresql.PostgreSQLContainer

class TestPostgres : AutoCloseable {
    private var container: PostgreSQLContainer? = null
    private var admin: JdbcTemplate? = null
    private val schemaName = "pod_counter_test_" + UUID.randomUUID().toString().replace("-", "")

    private lateinit var url: String
    private lateinit var username: String
    private lateinit var password: String

    fun start() {
        val external = System.getenv("POD_COUNTER_TEST_JDBC_URL")

        if (external == null) {
            val pg = PostgreSQLContainer(System.getProperty("podcounter.test.postgres.image"))
            container = pg
            pg.start()

            url = pg.jdbcUrl
            username = pg.username
            password = pg.password
        } else {
            url = external
            username = checkNotNull(System.getenv("POD_COUNTER_TEST_USER"))
            password = checkNotNull(System.getenv("POD_COUNTER_TEST_PASSWORD"))
        }

        admin = JdbcTemplate(DriverManagerDataSource(url, username, password)).also {
            it.execute("CREATE SCHEMA $schemaName")
        }

        val ddl = checkNotNull(javaClass.getResourceAsStream("/podcounter/jdbc/schema.sql"))
            .bufferedReader()
            .use { it.readText() }

        JdbcTemplate(dataSource()).execute(ddl)
    }

    fun dataSource() = DriverManagerDataSource(url, username, password).apply {
        connectionProperties = Properties().apply {
            setProperty("currentSchema", schemaName)
        }
    }

    override fun close() {
        try {
            admin?.execute("DROP SCHEMA $schemaName CASCADE")
        } finally {
            container?.stop()
        }
    }
}
