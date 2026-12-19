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
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * ED-13 on the join screen (v1.3): Home calls the app's onHome, and only when nothing holds the screen: not while a cut is
 * dragged or waits (JN-9), as Next. It changes nothing in the join or its history itself (the question is the app's).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class JoinHomeTest {
    @Before
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun reset() = Dispatchers.resetMain()

    private class NoPreviews : Imaging by GridImaging(emptyMap()) {
        override suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview = throw IllegalStateException("none in a JVM test")
    }

    @Test
    fun homeIsOffWhileACutHoldsTheScreen() {
        val vm = JoinViewModel(testServices(NoPreviews()), History.of(TestDocs.doc(2, JoinGrid(1, 2))))
        var homes = 0
        assertTrue("on at the start", vm.canHome)
        vm.home { homes++ }
        assertEquals(1, homes)
        val committed = vm.committed
        val history = vm.historyState
        val h = HandlePlacement.place(vm.committed, vm.layoutOf(vm.committed), Affine.IDENTITY, 2f, null)
            .first { it.kind == HandleKind.SEAM && it.cell == 0 && it.edge == Edge.RIGHT }
        assertTrue(vm.beginCut(h, h.centre, 0.0, 2f))
        vm.dragCut(-80.0)
        assertFalse("off during the drag", vm.canHome)
        vm.home { homes++ }
        vm.endCut()
        assertTrue(vm.cutWaiting)
        assertFalse("off while the cut waits", vm.canHome)
        vm.home { homes++ }
        assertEquals("not called while a cut holds the screen", 1, homes)
        vm.dropCut()
        assertTrue("on again after the X", vm.canHome)
        vm.home { homes++ }
        assertEquals(2, homes)
        assertEquals("Home changed the join", committed, vm.committed)
        assertEquals("Home changed the history", history, vm.historyState)
    }
}
