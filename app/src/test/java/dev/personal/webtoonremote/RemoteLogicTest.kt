package dev.personal.webtoonremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteLogicTest {
    @Test
    fun shortTapRequestsExactlyOneImmediateTick() {
        val state = HoldState()
        var immediateTicks = 0

        if (state.press(Direction.DOWN)) immediateTicks++
        state.release()

        assertEquals(1, immediateTicks)
        assertFalse(state.active)
        assertNull(state.direction)
    }

    @Test
    fun duplicateDownDoesNotRequestAnotherImmediateTick() {
        val state = HoldState()

        assertTrue(state.press(Direction.DOWN))
        assertFalse(state.press(Direction.DOWN))
        assertTrue(state.active)
        assertEquals(Direction.DOWN, state.direction)
    }

    @Test
    fun releaseOrCancelClearsTheHoldAndAllowsAnotherPress() {
        val state = HoldState()

        state.press(Direction.UP)
        state.release()
        state.release()

        assertFalse(state.active)
        assertNull(state.direction)
        assertTrue(state.press(Direction.UP))
    }

    @Test
    fun switchingDirectionRequestsAnImmediateTickInTheNewDirection() {
        val state = HoldState()

        assertTrue(state.press(Direction.DOWN))
        assertTrue(state.press(Direction.UP))
        assertEquals(Direction.UP, state.direction)
        assertTrue(state.active)
        assertFalse(state.press(Direction.UP))
    }

    @Test
    fun initialStateIsInactive() {
        val state = HoldState()

        assertFalse(state.active)
        assertNull(state.direction)
    }

    @Test
    fun selectedForegroundTargetShowsWhenEnabledAndPermitted() {
        assertTrue(TargetPolicy.shouldShow("reader.example", targets, true, true))
    }

    @Test
    fun missingOverlayPermissionHidesSelectedTarget() {
        assertFalse(TargetPolicy.shouldShow("reader.example", targets, true, false))
    }

    @Test
    fun disabledRemoteHidesSelectedTarget() {
        assertFalse(TargetPolicy.shouldShow("reader.example", targets, false, true))
    }

    @Test
    fun unknownOrUnselectedForegroundPackagesStayHidden() {
        assertFalse(TargetPolicy.shouldShow(null, targets, true, true))
        assertFalse(TargetPolicy.shouldShow("", targets, true, true))
        assertFalse(TargetPolicy.shouldShow("  ", setOf("  "), true, true))
        assertFalse(TargetPolicy.shouldShow("launcher.example", targets, true, true))
        assertFalse(TargetPolicy.shouldShow("reader.example", emptySet(), true, true))
    }

    private val targets = setOf("reader.example")
}
