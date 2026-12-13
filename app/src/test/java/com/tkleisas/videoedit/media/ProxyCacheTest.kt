package com.tkleisas.videoedit.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyCacheTest {

    private fun entry(name: String, size: Long, modified: Long) =
        ProxyCacheEntry(name, size, modified)

    @Test
    fun under_budget_keeps_everything() {
        val plan = ProxyCache.evictionPlan(
            listOf(entry("a", 10, 1), entry("b", 10, 2)),
            maxBytes = 100,
        )
        assertTrue(plan.isEmpty())
    }

    @Test
    fun removes_oldest_until_the_budget_fits() {
        val plan = ProxyCache.evictionPlan(
            listOf(
                entry("newest", 40, 3),
                entry("oldest", 40, 1),
                entry("middle", 40, 2),
            ),
            maxBytes = 50,
        )
        assertEquals(listOf("oldest", "middle"), plan.map { it.path })
    }

    @Test
    fun exactly_at_budget_keeps_files() {
        val plan = ProxyCache.evictionPlan(
            listOf(entry("a", 50, 1), entry("b", 50, 2)),
            maxBytes = 100,
        )
        assertTrue(plan.isEmpty())
    }

    @Test
    fun zero_budget_evicts_all_by_age() {
        val plan = ProxyCache.evictionPlan(
            listOf(entry("b", 5, 2), entry("a", 5, 1)),
            maxBytes = 0,
        )
        assertEquals(listOf("a", "b"), plan.map { it.path })
    }
}
