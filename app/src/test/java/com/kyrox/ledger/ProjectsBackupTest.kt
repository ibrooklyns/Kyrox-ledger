package com.kyrox.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test

class ProjectsBackupTest {
    @Test fun backupIncludesProjectsWhenChipIsOn() {
        assertEquals("[project]", projectsPayloadForBackup("[project]", includeProjects = true, demoMode = false))
    }

    @Test fun backupExcludesProjectsWhenChipIsOff() {
        assertNull(projectsPayloadForBackup("[project]", includeProjects = false, demoMode = false))
    }

    @Test fun oldBackupWithoutProjectsKeepsCurrentProjects() {
        assertEquals("[current]", projectsAfterRestore("[current]", null))
    }

    @Test fun backupWithProjectsReplacesCurrentProjects() {
        assertEquals("[restored]", projectsAfterRestore("[current]", "[restored]"))
    }

    @Test fun danglingAccountReferencesAreDroppedWithoutDroppingTask() {
        val valid = setOf(1L, 2L)
        val sanitized = sanitizeTaskAssignment(ProjectTaskAssignment("Still here", 99L), valid)
        assertNull(sanitized.accountId)
        assertEquals("Still here", sanitized.task)
        assertEquals(listOf(1L), retainedProjectAccountIds(listOf(1L, 99L), valid))
    }

    @Test fun taskPromptLinkRoundTrips() {
        val original = ProjectTask("t1", "Draft brief", status = 1, accountId = 7L, promptId = 42L)
        val restored = readTask(taskJson(original))
        assertEquals(42L, restored.promptId)
        assertEquals("Draft brief", restored.title)
    }

    @Test fun olderTaskJsonDefaultsPromptLinkToNull() {
        val restored = readTask(JSONObject().put("id", "old").put("title", "Legacy task").put("status", 0).put("account", JSONObject.NULL))
        assertNull(restored.promptId)
        assertEquals("Legacy task", restored.title)
    }

    @Test fun demoProjectsAreNeverIncludedInRealBackupPayload() {
        assertNull(projectsPayloadForBackup("[demo]", includeProjects = true, demoMode = true))
        assertTrue(projectsPayloadForBackup("[real]", includeProjects = true, demoMode = false) != null)
    }
}
