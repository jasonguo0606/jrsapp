package com.jrsapp.update

import com.jrsapp.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateStateTest {
    private val current = BuildConfig.VERSION_NAME.substringBefore('-')
    private fun checked(version: String) = UpdateState(
        UpdateStage.CHECKED, Release(version, "", 1L, "", "", "")
    )

    @Test fun emptySameOrOlderReleaseMeansUpToDate() {
        assertTrue(UpdateState(UpdateStage.CHECKED).upToDate)
        assertTrue(checked(current).upToDate)
        assertTrue(checked("1.0.0").upToDate)
    }

    @Test fun failedOrPendingCheckNeverMeansUpToDate() {
        assertFalse(UpdateState().upToDate)
        assertFalse(UpdateState(UpdateStage.CHECKING).upToDate)
        assertFalse(UpdateState(UpdateStage.FAILED, error = "网络异常").upToDate)
    }

    @Test fun newerVersionIsVisibleEvenWhenInstallationIsDisabled() {
        val state = checked("99.0.0")
        assertTrue(state.hasNewerVersion)
        assertFalse(state.upToDate)
        assertEquals(BuildConfig.BUILD_TYPE == "release", state.available)
    }
}
