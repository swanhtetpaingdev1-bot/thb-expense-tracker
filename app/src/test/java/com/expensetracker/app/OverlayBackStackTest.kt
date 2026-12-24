package com.expensetracker.app

import com.expensetracker.app.ui.navigation.OverlayBackStack
import com.expensetracker.app.ui.navigation.OverlayRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayBackStackTest {

    @Test
    fun openingAutoLogSettingsFromSettings_popsStraightBackToRoot() {
        var stack = OverlayBackStack.clear()
        stack = OverlayBackStack.push(stack, OverlayRoute.AUTO_LOG_SETTINGS)
        assertEquals(OverlayRoute.AUTO_LOG_SETTINGS, OverlayBackStack.current(stack))

        stack = OverlayBackStack.pop(stack)
        assertNull(OverlayBackStack.current(stack))
        assertTrue(stack.isEmpty())
    }

    @Test
    fun openingAutoLogSettingsFromCapture_popsBackToCaptureThenRoot() {
        var stack = OverlayBackStack.clear()
        stack = OverlayBackStack.push(stack, OverlayRoute.CAPTURE)
        stack = OverlayBackStack.push(stack, OverlayRoute.AUTO_LOG_SETTINGS)
        assertEquals(listOf(OverlayRoute.CAPTURE, OverlayRoute.AUTO_LOG_SETTINGS), stack)

        stack = OverlayBackStack.pop(stack)
        assertEquals(OverlayRoute.CAPTURE, OverlayBackStack.current(stack))

        stack = OverlayBackStack.pop(stack)
        assertNull(OverlayBackStack.current(stack))
    }

    @Test
    fun nestedOverlays_popStepByStepAvoidDuplicateTopAndClearOnTabSwitch() {
        var stack = OverlayBackStack.clear()
        stack = OverlayBackStack.push(stack, OverlayRoute.POWER_SCORE)
        stack = OverlayBackStack.push(stack, OverlayRoute.CATCH_UP_WEEK)
        stack = OverlayBackStack.push(stack, OverlayRoute.ADD_EDIT)
        // Duplicate push of same top route is a no-op
        stack = OverlayBackStack.push(stack, OverlayRoute.ADD_EDIT)
        assertEquals(3, stack.size)

        stack = OverlayBackStack.pop(stack)
        assertEquals(OverlayRoute.CATCH_UP_WEEK, OverlayBackStack.current(stack))

        // Tab switch clears entire stack cleanly
        stack = OverlayBackStack.clear()
        assertTrue(stack.isEmpty())
        assertTrue(OverlayBackStack.pop(stack).isEmpty())
    }

    @Test
    fun encodeDecode_preservesStackOrderAndIgnoresUnknownEntries() {
        val original = listOf(OverlayRoute.FI_NET_WORTH, OverlayRoute.FX_RATES)
        val encoded = OverlayBackStack.encode(original) + "UNKNOWN_FUTURE_ROUTE"
        assertEquals(original, OverlayBackStack.decode(encoded))
    }
}
