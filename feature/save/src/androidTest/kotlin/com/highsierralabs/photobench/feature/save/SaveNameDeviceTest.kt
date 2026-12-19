package com.highsierralabs.photobench.feature.save

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.testing.MediaStoreFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** OUT-7 (2 of 3, with T10's end-to-end case): the file name field (plans/T08-save.md M5). */
@RunWith(AndroidJUnit4::class)
class SaveNameDeviceTest : SaveCaseSupport() {

    /** The field's own text (its EditableText), not the label's or the placeholder's. */
    private fun fieldText(): String? =
        compose.onNodeWithTag(SaveTags.NAME).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

    /** The message under the field (its supporting text is merged into the field's node, so read the unmerged tree). */
    private fun message(): String? =
        compose.onAllNodesWithTag(SaveTags.NAME_MESSAGE, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
            ?.config?.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }

    private fun typeName(name: String) {
        val f = compose.onNodeWithTag(SaveTags.NAME)
        f.performTextClearance()
        f.performTextInput(name)
        compose.waitForIdle()
        assertEquals(name, fieldText())
    }

    @Test
    fun typedNameIsStoredAndATakenNameIsNumbered() {
        launch("pb.picture" to "small")
        // Prefilled with the default (D-32), the suffix beside it.
        assertEquals("${Limits.TEST_NAME_PREFIX}small_edited", fieldText())
        assertEquals(".jpg", text(SaveTags.NAME_SUFFIX))
        val typed = "${Limits.TEST_NAME_PREFIX}renamed Lake Tahoe"
        typeName(typed)
        // Done on the keyboard saves, as Save does (M6); the second save below goes by the Save button.
        compose.onNodeWithTag(SaveTags.NAME).performImeAction()
        val p = waitSaved()
        assertUnderSaveFolder(p)
        val (stored, _) = rowFacts(p.uri)
        assertEquals("the row is named as typed, plus the suffix", "$typed.jpg", stored)
        assertEquals("$typed.jpg", p.displayName)
        assertFalse("no taken line for a free name", has(SaveTags.RESULT_TAKEN))
        savedFile(p)
        report("renamed: typed \"$typed\", stored $stored")

        // The panel closed and opened again starts from the default (the typed name is not kept); the same name again.
        click(SaveTags.DONE)
        waitTag(DebugHostActivity.OPEN_TAG)
        click(DebugHostActivity.OPEN_TAG)
        waitTag(SaveTags.NAME)
        assertEquals("${Limits.TEST_NAME_PREFIX}small_edited", fieldText())
        typeName(typed)
        click(SaveTags.SAVE)
        val q = waitSaved(count = 2)
        assertUnderSaveFolder(q)
        val (stored2, _) = rowFacts(q.uri)
        assertEquals(q.displayName, stored2)
        assertNotEquals("a taken name is never overwritten", "$typed.jpg", stored2)
        assertTrue("the stored name keeps the typed one: $stored2", stored2.startsWith(typed) && stored2.endsWith(".jpg"))
        assertEquals("both rows exist", 2, MediaStoreFixtures.rowsWithPrefix(ctx).count { it.lastPathSegment in setOf(p.uri.lastPathSegment, q.uri.lastPathSegment) })
        assertTrue("the result names the stored name", text(SaveTags.RESULT_NAME)!!.endsWith(stored2))
        assertEquals("$typed.jpg was taken, so a number was added.", text(SaveTags.RESULT_TAKEN))
        report("taken: asked \"$typed.jpg\" again, stored $stored2, result says it was taken")
    }

    /**
     * OUT-7 v1.3 (M8): a cleared field shows nothing inside it, not the default greyed; only the line under it names the
     * default. It stays empty across a format change and a recreate, and Save stores the default name.
     */
    @Test
    fun clearedFieldStaysEmpty() {
        launch("pb.picture" to "small")
        val default = "${Limits.TEST_NAME_PREFIX}small_edited"
        assertEquals(default, fieldText())
        val f = compose.onNodeWithTag(SaveTags.NAME)
        f.performClick() // focused, as the operator's was (the keyboard up)
        f.performTextClearance()
        compose.waitForIdle()
        assertClearedShowsNoDefault(default, ".jpg", "focused, just cleared")

        click(SaveTags.FORMAT_PNG)
        compose.onNodeWithTag(SaveTags.FORMAT_PNG).assertIsSelected()
        assertClearedShowsNoDefault(default, ".png", "after PNG was chosen")

        // A configuration change: the ViewModel stays, the host makes a new document (a new session), the field stays empty.
        SaveHost.doc = null
        scenario!!.recreate()
        compose.waitUntil(60_000) { SaveHost.doc != null }
        waitTag(SaveTags.NAME)
        compose.onNodeWithTag(SaveTags.FORMAT_PNG).assertIsSelected()
        assertClearedShowsNoDefault(default, ".png", "after a recreate")

        click(SaveTags.SAVE)
        val p = waitSaved()
        assertUnderSaveFolder(p)
        assertEquals("an empty field saves under the default", "$default.png", p.displayName)
        report("cleared: field empty, no node in it shows $default, the line names it; kept over PNG and a recreate; stored ${p.displayName}")
    }

    private fun assertClearedShowsNoDefault(default: String, suffix: String, at: String) {
        compose.waitForIdle()
        assertEquals("the field's text is empty ($at)", "", fieldText())
        val inside = compose.onAllNodes(hasAnyAncestor(hasTestTag(SaveTags.NAME)) and hasText(default), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue("a node inside the field shows the default ($at): ${inside.size}", inside.isEmpty())
        val merged = compose.onNodeWithTag(SaveTags.NAME).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty()
        assertFalse("the field's merged text holds the default ($at): $merged", merged.any { it.text == default })
        assertEquals("the line under the field names the default ($at)", SaveWording.nameEmpty(default + suffix), message())
    }

    @Test
    fun refusedCharacterDisablesSave() {
        launch("pb.picture" to "small")
        compose.onNodeWithTag(SaveTags.SAVE).assertIsEnabled()
        typeName("${Limits.TEST_NAME_PREFIX}bad:name")
        compose.waitUntil(5_000) { message() != null }
        assertEquals("A file name cannot hold a colon (:).", message())
        compose.onNodeWithTag(SaveTags.SAVE).assertIsNotEnabled()
        // Done on a refused name only closes the keyboard (M6).
        compose.onNodeWithTag(SaveTags.NAME).performImeAction()
        Thread.sleep(1_000)
        compose.waitForIdle()
        assertTrue("nothing saved", SaveHost.saved.isEmpty())
        assertFalse("no saving state", has(SaveTags.PROGRESS))
        assertTrue("no row", MediaStoreFixtures.rowsWithPrefix(ctx).isEmpty())
        // Removing the colon enables Save again.
        typeName("${Limits.TEST_NAME_PREFIX}good name")
        compose.waitForIdle()
        assertEquals("the message is gone", null, message())
        compose.onNodeWithTag(SaveTags.SAVE).assertIsEnabled()
        report("refused: \"bad:name\" says a colon is refused, Save disabled, nothing saved; fixed, Save enabled")
    }
}
