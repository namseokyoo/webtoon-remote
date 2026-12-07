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

    @Test
    fun disabledRemoteHidesBeforeQueryingAndroid() {
        assertNull(TargetPolicy.visiblePackage(
            enabled = { false },
            screenAvailable = { throw AssertionError("Queried screen while disabled") },
            overlayAllowed = { throw AssertionError("Queried permission while disabled") },
            foregroundPackage = { throw AssertionError("Queried focus while disabled") },
            selected = { throw AssertionError("Read targets while disabled") },
        ))
    }

    @Test
    fun livePolicyOnlyReturnsConfirmedTargetWhenScreenIsAvailable() {
        fun resolve(app: String?, screen: Boolean = true, allowed: Boolean = true) =
            TargetPolicy.visiblePackage({ true }, { screen }, { allowed }, { app }, { targets })

        assertEquals("reader.example", resolve("reader.example"))
        assertNull(resolve("launcher.example"))
        assertNull(resolve("settings.example"))
        assertNull(resolve(null))
        assertNull(resolve("reader.example", screen = false))
        assertNull(resolve("reader.example", allowed = false))
    }

    @Test
    fun failedAndroidQueryHidesInsteadOfRetainingPreviousPackage() {
        val result = TargetPolicy.visiblePackage(
            { true }, { true }, { true },
            { throw IllegalStateException("Window inspection failed") }, { targets },
        )
        assertNull(result)
    }

    @Test
    fun registeredViewRemovalDoesNotDependOnAttachmentState() {
        var calls = 0
        assertTrue(OverlayRemoval.remove(
            immediately = { calls++ },
            suppress = { throw AssertionError("Should not suppress on success") },
            deferred = { throw AssertionError("Should not defer on success") },
        ))
        assertEquals(1, calls)
    }

    @Test
    fun alreadyUnregisteredIsIdempotent() {
        assertTrue(OverlayRemoval.remove(
            immediately = { throw IllegalArgumentException("View not attached to window manager") },
            suppress = { throw AssertionError("Already unregistered") },
            deferred = { throw AssertionError("Already unregistered") },
        ))
    }

    @Test
    fun unexpectedRemovalFailureHidesViewAndCanBeRetried() {
        val actions = mutableListOf<String>()
        fun remove(immediateFails: Boolean, deferredFails: Boolean) = OverlayRemoval.remove(
            immediately = {
                actions.add("immediate")
                if (immediateFails) throw IllegalStateException("Immediate removal failed")
            },
            suppress = { actions.add("invisible") },
            deferred = {
                actions.add("deferred")
                if (deferredFails) throw IllegalStateException("Deferred removal failed")
            },
        )
        assertFalse(remove(immediateFails = true, deferredFails = true))
        assertEquals(listOf("immediate", "invisible", "deferred"), actions)
        actions.clear()
        assertTrue(remove(immediateFails = true, deferredFails = false))
        assertEquals(listOf("immediate", "invisible", "deferred"), actions)
    }

    @Test
    fun backgroundMotionDoesNotMoveThePanelUntilTheTimerArms() {
        val drag = PanelDragGesture(8)
        drag.begin(200f, 300f, 100, 150)
        assertNull(drag.move(204f, 302f))
        assertTrue(drag.activate())
        assertEquals(DragPoint(245, 115), drag.move(345f, 265f))
        assertEquals(DragPoint(100, 150), drag.finish())
        assertFalse(drag.active)
        assertNull(drag.finish())
    }

    @Test
    fun aFastSwipeCancelsThePendingLongPress() {
        val drag = PanelDragGesture(8)
        drag.begin(50f, 50f, 10, 20)
        assertNull(drag.move(57f, 57f))
        assertFalse(drag.activate())
        assertNull(drag.move(70f, 70f))
        assertNull(drag.finish())
    }

    @Test
    fun tapOrCancellationNeverLeavesAStaleDrag() {
        val drag = PanelDragGesture(8)
        drag.begin(50f, 50f, 10, 20)
        assertNull(drag.finish())
        assertFalse(drag.activate())
        drag.begin(80f, 80f, 25, 30)
        assertTrue(drag.activate())
        assertFalse(drag.activate())
        assertEquals(DragPoint(25, 30), drag.finish())
        assertNull(drag.move(100f, 100f))
    }

    private val targets = setOf("reader.example")
}
