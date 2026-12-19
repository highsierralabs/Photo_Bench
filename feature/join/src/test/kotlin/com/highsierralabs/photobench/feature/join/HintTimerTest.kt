package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The move hint (v1.3 review, finding 4): its timer is the view model's, so it ends after [MOVE_HINT_MS] with no screen
 * composed at all (the screen left meanwhile); a cut clears it at once, and it is not shown while a cut holds the screen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HintTimerTest {
    private val scheduler = TestCoroutineScheduler()

    @Before
    fun main() = Dispatchers.setMain(StandardTestDispatcher(scheduler))

    @After
    fun reset() = Dispatchers.resetMain()

    private class NoPreviews : Imaging by GridImaging(emptyMap()) {
        override suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview = throw IllegalStateException("none in a JVM test")
    }

    private fun vm() = JoinViewModel(testServices(NoPreviews()), History.of(TestDocs.doc(2, JoinGrid(1, 2))))

    @Test
    fun theHintEndsOnItsOwnTimerWithNoScreen() {
        val vm = vm()
        scheduler.advanceUntilIdle()
        vm.flashMoveHint()
        assertTrue(vm.showHint)
        scheduler.advanceTimeBy(MOVE_HINT_MS - 1)
        scheduler.runCurrent()
        assertTrue("still shown just before its time", vm.showHint)
        scheduler.advanceTimeBy(2)
        scheduler.runCurrent()
        assertFalse("gone after its time", vm.showHint)
        vm.flashMoveHint()
        assertFalse("once per screen", vm.showHint)
    }

    @Test
    fun aCutClearsTheHint() {
        val vm = vm()
        scheduler.advanceUntilIdle()
        vm.flashMoveHint()
        assertTrue(vm.showHint)
        val h = HandlePlacement.place(vm.committed, vm.layoutOf(vm.committed), Affine.IDENTITY, 2f, null)
            .first { it.kind == HandleKind.SEAM && it.cell == 0 && it.edge == Edge.RIGHT }
        assertTrue(vm.beginCut(h, h.centre, 0.0, 2f))
        assertFalse("a cut clears the hint", vm.showHint)
        vm.dragCut(-80.0)
        vm.endCut()
        assertTrue(vm.cutWaiting)
        vm.hintShown = false
        vm.flashMoveHint()
        assertFalse("no hint while a cut waits", vm.showHint)
    }
}
