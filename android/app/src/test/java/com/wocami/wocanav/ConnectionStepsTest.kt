package com.wocami.wocanav

import org.junit.Assert.*
import org.junit.Test

class ConnectionStepsTest {
    @Test fun followsExportOrderAndStopsAtPicker() {
        val steps = generateSequence(ConnectionStep.HOME) { it.next }.take(6).toList()
        assertEquals(listOf(ConnectionStep.HOME, ConnectionStep.PROFILE, ConnectionStep.ABOUT,
            ConnectionStep.EXPORT, ConnectionStep.FILES), steps)
        assertNull(steps.last().next)
        assertEquals(5, steps.map { it.caption }.distinct().size)
    }

    @Test fun stepsBeforePickerOfferShortcutAndInstalledOrStoreAction() {
        for (step in ConnectionStep.entries.take(4)) {
            assertEquals(listOf(GuideAction.ALREADY_SAVED, GuideAction.OPEN), step.actions(true))
            assertEquals(listOf(GuideAction.ALREADY_SAVED, GuideAction.INSTALL), step.actions(false))
            assertEquals(listOf("Đã lưu nhật ký", "Cài Mi Fitness"), step.actions(false).map { it.label })
            assertEquals("Mở Mi Fitness", step.actions(true).last().label)
        }
    }

    @Test fun finalStepAlwaysOffersOnlyThePicker() {
        for (installed in listOf(false, true)) {
            assertEquals(listOf(GuideAction.PICK), ConnectionStep.FILES.actions(installed))
        }
        assertEquals("Chọn tệp nhật ký", GuideAction.PICK.label)
    }

    @Test fun confirmsOnlyTheTwoOuterPairsOfDigits() {
        assertEquals("Đã đọc khóa: a4…f4", LogImport.Saved("a4bc…def4").confirmation)
    }
}
