package com.wocami.wocanav

import android.Manifest.permission.*
import com.wocami.wocanav.protocol.BandApp
import com.wocami.wocanav.protocol.BandSession.State
import org.junit.Assert.*
import org.junit.Test

class GuideStatusTest {
    private val all = PhoneItem.entries.associateWith { true }
    private fun app(version: Long?, id: String = BAND_APP_ID) = BandApp(id, byteArrayOf(), version)
    private fun status(permissions: Map<PhoneItem, Boolean> = all, key: Boolean = true,
                       state: State = State.Authenticated, apps: List<BandApp>? = listOf(app(3)),
                       bundled: Long? = 3L, xiaomi: Boolean = true) =
        guideStatus(permissions, key, state, apps, bundled, xiaomi)

    @Test fun firstMissingFollowsGuideOrder() {
        assertEquals(GuideStep.KEY, status(emptyMap(), false, State.Idle, null).firstMissing)
        for (state in State.entries - State.Authenticated) {
            val disconnected = status(emptyMap(), state = state)
            assertEquals(GuideStep.BAND, disconnected.firstMissing)
            assertFalse(disconnected.steps.getValue(GuideStep.APP))
            assertEquals(AppState.WAITING, disconnected.app)
        }
        assertEquals(GuideStep.APP, status(emptyMap(), apps = null).firstMissing)
        assertEquals(GuideStep.APP, status(emptyMap(), apps = listOf(app(2))).firstMissing)
        assertEquals(GuideStep.PHONE, status(emptyMap()).firstMissing)
        assertNull(status().firstMissing)
        assertEquals(GuideStep.entries.associateWith { true }, status().steps)
    }

    @Test fun eachPhoneItemIsCheckedAndAdviceNeverBlocksCompletion() {
        for (item in PhoneItem.entries) {
            val partial = status(all + (item to false))
            assertEquals(GuideStep.PHONE, partial.firstMissing)
            assertTrue(partial.steps.getValue(GuideStep.TIPS))
            assertFalse(partial.steps.getValue(GuideStep.DONE))
            assertEquals(item.manual, status(all - item, xiaomi = false).firstMissing == null)
        }
    }

    @Test fun versionComparisonUsesTheRightPackageAndNeverPromptsForDowngrade() {
        assertEquals(AppState.NO_BUNDLE, compareRpk(null, listOf(app(1))))
        assertEquals(AppState.WAITING, compareRpk(3, null))
        assertEquals(AppState.MISSING, compareRpk(3, emptyList()))
        assertEquals(AppState.MISSING, compareRpk(3, listOf(app(4, "other"))))
        assertEquals(AppState.UNKNOWN_VERSION, compareRpk(3, listOf(app(null))))
        assertEquals(AppState.OUTDATED, compareRpk(10, listOf(app(12, "other"), app(9))))
        assertEquals(AppState.CURRENT, compareRpk(3, listOf(app(3))))
        assertEquals(AppState.CURRENT, compareRpk(3, listOf(app(0xffff_ffffL))))
        assertEquals(GuideStep.APP, status(bundled = null).firstMissing)
    }

    @Test fun batchOnlyRequestsRuntimePermissionsAndPairsPreciseWithApproximate() {
        val runtime = runtimePermissions(33)
        val allRuntime = runtime.values.flatten()
        assertEquals(setOf(BLUETOOTH_CONNECT, BLUETOOTH_SCAN, ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION,
            POST_NOTIFICATIONS, READ_PHONE_STATE, READ_CONTACTS, READ_CALL_LOG, ANSWER_PHONE_CALLS), allRuntime.toSet())
        assertFalse(POST_NOTIFICATIONS in runtimePermissions(32).values.flatten())
        val partial = allRuntime.toSet() - setOf(BLUETOOTH_SCAN, ACCESS_FINE_LOCATION, READ_CONTACTS)
        assertEquals(listOf(BLUETOOTH_SCAN, ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION, READ_CONTACTS),
            missingPermissions(allRuntime, partial))
        assertTrue(missingPermissions(allRuntime, allRuntime.toSet()).isEmpty())
    }
}
