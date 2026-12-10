package com.beatly.app.core.data.sync

import com.beatly.app.core.data.sync.SyncAction.*
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncPlannerTest {
    private fun plan(l: Map<String, String>, c: Map<String, String>, b: Map<String, String>) =
        SyncPlanner.plan(l, c, b)

    @Test fun firstSyncJoinsEverythingAndLosesNothing() {
        val result = plan(mapOf("a" to "1", "b" to "1"), mapOf("b" to "1", "c" to "1"), emptyMap())
        assertEquals(mapOf("a" to PUSH, "b" to NONE, "c" to PULL), result)
    }

    @Test fun deletesTravelInBothDirections() {
        val base = mapOf("a" to "1", "b" to "1")
        // "a" desapareció de la nube (otro dispositivo); "b" se borró aquí.
        val result = plan(mapOf("a" to "1"), mapOf("b" to "1"), base)
        assertEquals(mapOf("a" to DELETE_LOCAL, "b" to DELETE_CLOUD), result)
    }

    @Test fun changedSideWinsAndThePhoneWinsAConflict() {
        val base = mapOf("p" to "v1")
        assertEquals(PUSH, plan(mapOf("p" to "v2"), mapOf("p" to "v1"), base)["p"])
        assertEquals(PULL, plan(mapOf("p" to "v1"), mapOf("p" to "v2"), base)["p"])
        assertEquals(PUSH, plan(mapOf("p" to "v2"), mapOf("p" to "v3"), base)["p"])
    }

    @Test fun newBaseDropsDeletedAndUnsyncedItems() {
        val local = mapOf("a" to "1", "x" to "1")
        val cloud = mapOf("c" to "9", "x" to "2")
        val plan = mapOf("a" to PUSH, "c" to PULL, "x" to PULL, "z" to DELETE_LOCAL)
        assertEquals(mapOf("c" to "9", "x" to "2"), SyncPlanner.newBase(local, cloud, plan, failed = setOf("a")))
    }

    @Test fun retainsLastConfirmedValueWhenAnUploadFails() {
        val confirmed = mapOf("playlist" to "old")
        val local = mapOf("playlist" to "edited")
        val plan = SyncPlanner.plan(local, confirmed, confirmed)
        assertEquals(confirmed, SyncPlanner.newBase(local, confirmed, plan, setOf("playlist"), confirmed))
        assertEquals(PUSH, SyncPlanner.plan(local, emptyMap(), confirmed)["playlist"])
    }

}
