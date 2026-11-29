package podquota

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.Instant
import podcounter.Pod

class QuotaAllocatorTest : FunSpec({
    test("stable ordering, exact sum and fair remainder across shuffled snapshots") {
        for (n in 1..20) {
            val pods = (1..n).map {
                Pod(
                    id = "pod-$it",
                    startedAt = Instant.ofEpochSecond((it % 3).toLong()),
                )
            }

            val sorted = pods.sortedWith(compareBy<Pod> { it.startedAt }.thenBy { it.id })

            for (limit in listOf(0, 1, 5, n, n * 2 + 1, Int.MAX_VALUE)) {
                val quotas = sorted.map {
                    QuotaAllocator(it.id).allocate(pods.shuffled(), limit)
                }

                quotas.sumOf { it.toLong() } shouldBe limit.toLong()
                quotas shouldBe List(n) { limit / n + if (it < limit % n) 1 else 0 }
            }
        }
    }

    test("unregistered pod receives zero and negative limits are rejected") {
        val allocator = QuotaAllocator("me")

        val other = Pod(
            id = "other",
            startedAt = Instant.EPOCH,
        )

        allocator.allocate(emptyList(), 20) shouldBe 0
        allocator.allocate(listOf(other), 20) shouldBe 0

        shouldThrow<IllegalArgumentException> {
            allocator.allocate(emptyList(), -1)
        }
    }
})
