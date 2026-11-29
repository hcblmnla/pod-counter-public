package podcounter

import java.time.Instant

data class Pod(
    val id: String,
    val startedAt: Instant,
)

interface PodCounter {
    val myPodId: String
    fun heartbeat()
    fun cleanup()

    /** Live members ordered by startedAt and then id. */
    fun listLivePods(): List<Pod>
}
