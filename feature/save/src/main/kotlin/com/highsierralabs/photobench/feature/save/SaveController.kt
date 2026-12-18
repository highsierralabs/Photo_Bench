package com.highsierralabs.photobench.feature.save

import com.highsierralabs.photobench.contracts.EncodedFile
import com.highsierralabs.photobench.contracts.ExportPhase
import com.highsierralabs.photobench.contracts.ExportProgress
import com.highsierralabs.photobench.contracts.ExportRequest
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.MediaSaver
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.SavedPicture
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * The estimate and save state machine (plans/T08-save.md M1), free of Compose and of the ViewModel so the JVM tests drive it
 * with a test scope. Every public function is called on the main thread; export progress may arrive from any thread and is
 * applied only while its run is still the current one ([gen]).
 *
 * Invariants:
 * - At most one job (an estimate or a save) runs; any change that alters the output cancels it and deletes the held encode.
 * - A held encode (Fits, or Unreachable's offer) is saved as is, never encoded again (D-06), and deleted on change, on
 *   [release] and after it is saved.
 * - The remembered choice is written only when a save succeeds.
 */
internal class SaveController(
    private val scope: CoroutineScope,
    private val imaging: Imaging,
    private val saver: MediaSaver,
    private val store: SaveSettingsStore,
    /** The inputs to start from (restored state), or null to read the store. */
    restored: SaveInputs? = null,
    /** Told every change of the inputs, so they outlive the process (the ViewModel's SavedStateHandle). */
    private val onInputs: (SaveInputs) -> Unit = {},
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val debounceMs: Long = DEBOUNCE_MS,
) {
    private var doc: EditDoc? = null
    /**
     * The remembered choice, read when the panel opens (OUT-2): the format, the quality and the last target value. "Limit
     * file size" starts off every time the panel opens on a document, so a limit chosen for one picture never runs a size
     * search on the next one by itself (pre-review fix S-1); turning it on offers the last target again.
     */
    private fun remembered(): SaveInputs = SaveInputs.from(store.read()).copy(targetOn = false)

    private val _state = MutableStateFlow(SaveUiState(restored ?: remembered(), null, false, SavePhase.Editing()))
    val state: StateFlow<SaveUiState> = _state.asStateFlow()

    private val saved = Channel<SavedPicture>(Channel.BUFFERED)

    /** Each saved picture once, for onSaved. */
    val savedEvents = saved.receiveAsFlow()

    private var job: Job? = null

    /** Bumped by every cancel and every new run: late progress or results of an older run are dropped. */
    @Volatile private var gen = 0

    private var held: EncodedFile? = null

    /** The phase to return to when a save of a held encode is cancelled. */
    private var beforeSave: SavePhase? = null

    private val inputs: SaveInputs get() = _state.value.inputs
    private val phase: SavePhase get() = _state.value.phase

    // ------------------------------------------------------------------ inputs

    fun setDocument(d: EditDoc) {
        if (d == doc) return
        doc = d
        // The default's date stamp (a join, a nameless picture) is taken now, so the name shown is the name asked for.
        val defaultBase = saveBaseName((d.source as? SourceRef.File)?.displayName, d.source is SourceRef.Join, now())
        _state.update { it.copy(plan = imaging.plan(d), isJoin = d.source is SourceRef.Join, name = it.name.withDefault(defaultBase)) }
        restart(debounce = true)
    }

    /** The name field's text as typed (M5). Changes nothing else: no estimate depends on the name. */
    fun setName(text: String) {
        if (_state.value.controlsLocked) return
        _state.update { it.copy(name = it.name.edited(text)) }
    }

    fun setFormat(f: OutputFormat) = change { it.copy(format = f) }

    /** JPEG quality, quality mode only: no estimate depends on it. */
    fun setQuality(q: Int) {
        if (_state.value.controlsLocked) return
        val v = q.coerceIn(QUALITY_MIN, Limits.QUALITY_MAX)
        if (v == inputs.quality) return
        setInputs(inputs.copy(quality = v))
        if (phase is SavePhase.Failed) _state.update { it.copy(phase = SavePhase.Editing()) }
    }

    fun setTargetOn(on: Boolean) = change { it.copy(targetOn = on) }

    fun choosePreset(bytes: Long) = change { it.copy(preset = bytes) }

    /** "Other": the typed value becomes the target. */
    fun chooseOther() = change {
        if (it.preset == null) it
        else if (it.otherText.isEmpty()) {
            val (t, u) = TargetInput.textFor(it.preset)
            it.copy(preset = null, otherText = t, otherUnit = u)
        } else it.copy(preset = null)
    }

    /** A comma is taken as the decimal point (the decimal keyboard offers one in many locales); anything else not allowed is ignored. */
    fun setOtherText(raw: String) {
        val text = raw.replace(',', '.')
        if (!TargetInput.isAllowedText(text) || text.length > 12) return
        change { it.copy(preset = null, otherText = text) }
    }

    fun setOtherUnit(unit: SizeUnit) = change { it.copy(preset = null, otherUnit = unit) }

    private fun change(f: (SaveInputs) -> SaveInputs) {
        if (_state.value.controlsLocked) return
        val old = inputs
        val new = f(old)
        if (new == old) return
        setInputs(new)
        val affects = old.format != new.format || old.targetOn != new.targetOn ||
            (new.targetOn && old.targetBytes != new.targetBytes)
        if (affects || phase is SavePhase.Failed) restart(debounce = true)
    }

    private fun setInputs(i: SaveInputs) {
        _state.update { it.copy(inputs = i) }
        onInputs(i)
    }

    /** Cancels what runs, drops what is held, and in target mode schedules a new estimate. */
    private fun restart(debounce: Boolean) {
        cancelJob()
        dropHeld()
        val i = inputs
        val next: SavePhase = when {
            !i.targetOn -> SavePhase.Editing()
            i.format == OutputFormat.PNG -> SavePhase.PngTarget
            else -> SavePhase.Editing()
        }
        _state.update { it.copy(phase = next) }
        if (i.targetOn && i.format == OutputFormat.JPEG && i.targetBytes != null && doc != null) {
            startEstimate(if (debounce) debounceMs else 0L)
        }
    }

    // ------------------------------------------------------------------ estimates

    /** "Find size" after a Stop. */
    fun findSize() {
        if (phase !is SavePhase.Editing || !inputs.targetOn || inputs.format != OutputFormat.JPEG) return
        startEstimate(0L)
    }

    /** PNG with a target: "Save as JPEG under ...": the format becomes JPEG and the estimate starts at once. */
    fun pngAsJpeg() {
        if (phase != SavePhase.PngTarget) return
        setInputs(inputs.copy(format = OutputFormat.JPEG))
        restart(debounce = false)
    }

    /** PNG with a target: "Make it smaller and keep PNG". */
    fun pngSmaller() {
        val d = doc ?: return
        val target = inputs.targetBytes ?: return
        if (phase != SavePhase.PngTarget) return
        val g = newRun()
        set(g, SavePhase.Estimating(EstimateKind.PNG))
        job = scope.launch {
            val r = runCatchingExport(g) {
                imaging.export(d, ExportRequest.PngTarget(target)) { p -> pngProgress(g, p) }
            } ?: return@launch
            settle(g, r, OutputFormat.PNG)
        }
    }

    private fun startEstimate(delayMs: Long) {
        val d = doc ?: return
        val target = inputs.targetBytes ?: return
        val g = newRun()
        job = scope.launch {
            if (delayMs > 0) delay(delayMs)
            set(g, SavePhase.Estimating(EstimateKind.QUALITY))
            var lastStep = 0
            var downscale = false
            val r = runCatchingExport(g) {
                imaging.export(d, ExportRequest.JpegTarget(target)) { p ->
                    if (p.phase == ExportPhase.SEARCHING && p.step > 0) {
                        if (p.step <= lastStep) downscale = true // the second search (scale) counts from 1 again
                        lastStep = p.step
                        val kind = if (downscale) EstimateKind.DOWNSCALE else EstimateKind.QUALITY
                        set(g, SavePhase.Estimating(kind, p.step, p.of, p.lastQuality, p.lastBytes, fraction(p.step, p.of)))
                    }
                }
            } ?: return@launch
            settle(g, r, OutputFormat.JPEG)
        }
    }

    private fun pngProgress(g: Int, p: ExportProgress) {
        val e = when (p.phase) {
            ExportPhase.SEARCHING -> SavePhase.Estimating(EstimateKind.PNG, p.step, p.of, null, p.lastBytes, fraction(p.step, p.of))
            ExportPhase.ENCODING -> SavePhase.Estimating(EstimateKind.PNG, 0, 0, null, null, p.fraction.coerceIn(0f, 1f))
            else -> return
        }
        set(g, e)
    }

    private fun fraction(step: Int, of: Int): Float = if (of <= 0) 0f else (step.toFloat() / of).coerceIn(0f, 1f)

    /** An export's result, or null when it was cancelled (rethrown) or failed (the phase set to Failed). */
    private suspend fun runCatchingExport(g: Int, block: suspend () -> ExportResult): ExportResult? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            set(g, SavePhase.Failed(failureText(e)))
            null
        }

    private fun settle(g: Int, r: ExportResult, format: OutputFormat) {
        if (g != gen) {
            // Superseded after the result arrived: nothing may keep it.
            discard(r)
            return
        }
        when (r) {
            is ExportResult.Encoded -> {
                held = r.file
                set(g, SavePhase.Fits(r.file, r.file.bytes))
            }
            is ExportResult.Unreachable -> {
                val offer = r.offer?.file
                held = offer
                set(g, SavePhase.Unreachable(format, r.floorBytes, offer, offer?.bytes))
            }
            is ExportResult.Failed -> set(g, SavePhase.Failed(r.message))
        }
    }

    private fun discard(r: ExportResult) {
        when (r) {
            is ExportResult.Encoded -> r.file.delete()
            is ExportResult.Unreachable -> r.offer?.file?.delete()
            is ExportResult.Failed -> Unit
        }
    }

    /** Stop or Cancel: what runs is cancelled; an estimate leaves target mode on with "Find size". */
    fun stop() {
        when (val p = phase) {
            is SavePhase.Estimating -> {
                cancelJob()
                _state.update { it.copy(phase = if (p.kind == EstimateKind.PNG) SavePhase.PngTarget else SavePhase.Editing(stopped = true)) }
            }
            is SavePhase.Saving -> {
                cancelJob()
                val back = beforeSave
                beforeSave = null
                _state.update { it.copy(phase = if (back != null && held != null) back else SavePhase.Editing()) }
            }
            else -> Unit
        }
    }

    /** Back: true when it cancelled something (the panel stays); false when nothing ran (the caller closes). */
    fun back(): Boolean {
        if (!_state.value.running) return false
        stop()
        return true
    }

    // ------------------------------------------------------------------ saving

    /** Save: quality mode encodes once and saves; Fits saves the held encode. */
    fun save() {
        val d = doc ?: return
        val base = _state.value.name.base ?: return // a refused name: Save is disabled
        when (val p = phase) {
            is SavePhase.Editing -> if (!inputs.targetOn) saveFresh(d, base)
            is SavePhase.Fits -> saveHeld(p.encoded, p, base)
            else -> Unit
        }
    }

    /** "Save scaled": the offer's own encode. */
    fun saveScaled() {
        if (doc == null) return
        val base = _state.value.name.base ?: return
        val p = phase as? SavePhase.Unreachable ?: return
        val offer = p.offer ?: return
        saveHeld(offer, p, base)
    }

    private fun saveFresh(d: EditDoc, base: String) {
        val i = inputs
        val g = newRun()
        beforeSave = null
        set(g, SavePhase.Saving(SaveStep.DECODING, 0f))
        job = scope.launch {
            val r = runCatchingExport(g) {
                imaging.export(d, ExportRequest.Quality(i.format, i.quality)) { p -> saveProgress(g, p) }
            } ?: return@launch
            when (r) {
                is ExportResult.Encoded -> {
                    try {
                        write(g, r.file, i, base)
                    } finally {
                        r.file.delete()
                    }
                }
                is ExportResult.Unreachable -> {
                    discard(r)
                    set(g, SavePhase.Failed("The picture could not be encoded."))
                }
                is ExportResult.Failed -> set(g, SavePhase.Failed(r.message))
            }
        }
    }

    private fun saveHeld(file: EncodedFile, from: SavePhase, base: String) {
        val i = inputs
        val g = newRun(keepHeld = true)
        beforeSave = from
        set(g, SavePhase.Saving(SaveStep.WRITING, 0.9f))
        job = scope.launch {
            write(g, file, i, base)
        }
    }

    /** base: the name field's (M5), as it was when Save was pressed; the suffix is the file's format. */
    private suspend fun write(g: Int, file: EncodedFile, i: SaveInputs, base: String) {
        set(g, SavePhase.Saving(SaveStep.WRITING, 0.9f))
        val name = "$base.${file.format.extension}"
        val picture = try {
            saver.save(file, name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            set(g, SavePhase.Failed(failureText(e)))
            return
        }
        if (held === file) held = null
        file.delete()
        beforeSave = null
        store.write(SaveSettings(file.format, i.quality, i.targetOn, i.targetBytes ?: TargetInput.DEFAULT_BYTES))
        if (file.format != i.format) setInputs(i.copy(format = file.format))
        set(g, SavePhase.Saved(picture, name))
        saved.trySend(picture)
    }

    private fun saveProgress(g: Int, p: ExportProgress) {
        val f = p.fraction.coerceIn(0f, 1f)
        val s = when (p.phase) {
            ExportPhase.DECODING -> SavePhase.Saving(SaveStep.DECODING, 0.05f * f)
            ExportPhase.DRAWING -> SavePhase.Saving(SaveStep.DRAWING, 0.05f + 0.15f * f)
            ExportPhase.ENCODING -> SavePhase.Saving(SaveStep.ENCODING, 0.2f + 0.65f * f)
            ExportPhase.WRITING -> SavePhase.Saving(SaveStep.STRIPPING, 0.85f + 0.05f * f)
            ExportPhase.SEARCHING -> return
        }
        set(g, s)
    }

    /** Failed: "Try again" returns to the controls (and in target mode estimates again). */
    fun retry() {
        if (phase !is SavePhase.Failed) return
        restart(debounce = false)
    }

    /** The panel is gone (not a rotation): nothing runs, nothing is held, the next opening starts from the store. */
    fun release() {
        cancelJob()
        dropHeld()
        beforeSave = null
        doc = null
        _state.value = SaveUiState(remembered(), null, false, SavePhase.Editing()) // the name starts afresh too
        onInputs(_state.value.inputs)
    }

    // ------------------------------------------------------------------ plumbing

    private fun newRun(keepHeld: Boolean = false): Int {
        cancelJob()
        if (!keepHeld) dropHeld()
        return gen
    }

    private fun cancelJob() {
        gen++
        job?.cancel()
        job = null
    }

    private fun dropHeld() {
        held?.delete()
        held = null
    }

    /** Applies a phase only while run g is the current one. */
    private fun set(g: Int, p: SavePhase) {
        synchronized(this) {
            if (g != gen) return
            _state.update { it.copy(phase = p) }
        }
    }

    private fun failureText(e: Exception): String = e.message?.takeIf { it.isNotBlank() } ?: "Something went wrong (${e.javaClass.simpleName})."

    companion object {
        const val DEBOUNCE_MS: Long = 400
    }
}
