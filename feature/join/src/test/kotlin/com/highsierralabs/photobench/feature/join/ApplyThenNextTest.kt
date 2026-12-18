package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** R7 (JN-5, JN-7): Next while "Apply" is still measuring the margins does not hand the editor the untrimmed join. */
@OptIn(ExperimentalCoroutinesApi::class)
class ApplyThenNextTest {
    @Before
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun reset() = Dispatchers.resetMain()

    @Test
    fun nextWaitsForTheTrim() = runTest {
        val doc = JoinDoc(listOf(JoinCell("c1", TestDocs.ref(0, 400, 400)), JoinCell("c2", TestDocs.ref(1, 400, 400))), JoinGrid(1, 2))
        val barrier = CompletableDeferred<Unit>()
        val imaging = GridImaging(
            mapOf(
                doc.cells[0].source.key to TestPictures.noise(400, 400, whiteFrom = 300),
                doc.cells[1].source.key to TestPictures.noise(400, 400),
            ),
            barrier,
        )
        val vm = JoinViewModel(testServices(imaging), History.of(doc))
        vm.openPanel()
        advanceUntilIdle()
        assertNotNull(vm.panel)
        val panel = vm.panel!!
        assertTrue("precondition: the margin is found, ${panel.bands}", panel.bands.any { it.cell == 0 && it.edge == Edge.RIGHT })

        vm.applyBands(null)
        advanceUntilIdle()
        assertTrue("precondition: the refinement waits at the barrier", imaging.regionCalls > 0)

        val handed = ArrayList<JoinDoc>()
        vm.next { handed += it }
        assertTrue("Next handed over a join while Apply was measuring: trims ${handed.map { d -> d.cells.map { it.trim } }}", handed.isEmpty())

        barrier.complete(Unit)
        advanceUntilIdle()
        assertEquals(100, vm.committed.cells[0].trim.right)
        vm.next { handed += it }
        assertEquals(listOf(vm.committed), handed)
    }
}
