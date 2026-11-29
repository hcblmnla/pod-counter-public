package podquota

import podcounter.Pod
import podcounter.PodCounter

class QuotaAllocator(private val myPodId: String) {
    fun allocate(livePods: List<Pod>, totalRps: Int): Int {
        require(totalRps >= 0) { "totalRps must be non-negative" }

        if (livePods.isEmpty()) return 0

        val ordered = livePods.sortedWith(compareBy<Pod> { it.startedAt }.thenBy { it.id })
        val index = ordered.indexOfFirst { it.id == myPodId }

        if (index < 0) return 0

        val n = ordered.size
        return totalRps / n + if (index < totalRps % n) 1 else 0
    }
}

open class PodQuota(
    private val delegate: PodCounter,
    private val allocator: QuotaAllocator = QuotaAllocator(delegate.myPodId),
) : PodCounter by delegate {
    open fun currentQuota(totalRps: Int): Int {
        return allocator.allocate(delegate.listLivePods(), totalRps)
    }
}
