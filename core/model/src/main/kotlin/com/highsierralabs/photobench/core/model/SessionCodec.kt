package com.highsierralabs.photobench.core.model

class SessionFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** What T10 writes for a flow (SessionStore.write). screen and extras are T10's. */
data class SessionState(
    val screen: String,
    val editor: History<EditDoc>? = null,
    val join: History<JoinDoc>? = null,
    val clean: List<SourceRef.File> = emptyList(),
    val extras: Map<String, String> = emptyMap(),
)

/**
 * The session's text codec (D-12): JSON written and read by a small hand-written writer and reader in this package.
 *
 * Top level: `{"format":"photobench-session","version":1,"kind":...,"marks":[...],"markLists":[...],"sources":[...],"value":...}`.
 * Doubles are written with Double.toString() and read with toDouble(), so a restored document equals the saved one bit for
 * bit. Every distinct mark is written once in `marks`, every distinct list of marks once in `markLists` (as "the list
 * before it plus one mark" where that list is already there), every distinct SourceRef once in `sources`; documents refer
 * to them by index, so a long session grows linearly. Unknown fields are ignored. A missing field, a wrong type, another
 * `format`, another `kind` or a higher `version` is a [SessionFormatException] naming the field.
 *
 * decode* throw SessionFormatException and nothing else; encode* throw IllegalArgumentException on NaN or infinity.
 * Any thread.
 *
 * v1.1 added the mark type "circle" (radius, filled) and nothing else: VERSION stays 1, so a session written by 1.0 decodes
 * unchanged (D-T00-50).
 */
object SessionCodec {
    const val VERSION: Int = 1
    private const val FORMAT = "photobench-session"

    fun encode(state: SessionState): String = Enc().run { envelope("state", state(state)) }
    fun decode(text: String): SessionState = decodeAs(text, "state") { d, v -> d.state(v) }

    fun encodeEditDoc(doc: EditDoc): String = Enc().run { envelope("editDoc", editDoc(doc)) }
    fun decodeEditDoc(text: String): EditDoc = decodeAs(text, "editDoc") { d, v -> d.editDoc(v, "value") }

    fun encodeJoinDoc(doc: JoinDoc): String = Enc().run { envelope("joinDoc", joinDoc(doc)) }
    fun decodeJoinDoc(text: String): JoinDoc = decodeAs(text, "joinDoc") { d, v -> d.joinDoc(v, "value") }

    fun encodeEditHistory(h: History<EditDoc>): String = Enc().run { envelope("editHistory", history(h) { editDoc(it) }) }
    fun decodeEditHistory(text: String): History<EditDoc> =
        decodeAs(text, "editHistory") { d, v -> d.history(v, "value") { x, p -> d.editDoc(x, p) } }

    fun encodeJoinHistory(h: History<JoinDoc>): String = Enc().run { envelope("joinHistory", history(h) { joinDoc(it) }) }
    fun decodeJoinHistory(text: String): History<JoinDoc> =
        decodeAs(text, "joinHistory") { d, v -> d.history(v, "value") { x, p -> d.joinDoc(x, p) } }

    fun encodeSourceRef(ref: SourceRef): String = Enc().run { envelope("sourceRef", ref(ref).toString()) }
    fun decodeSourceRef(text: String): SourceRef = decodeAs(text, "sourceRef") { d, v -> d.refAt(v, "value") }

    // ---------------------------------------------------------------- encoding

    private class Enc {
        private val markIndex = HashMap<Mark, Int>()
        private val markJson = ArrayList<String>()
        private val listIndex = HashMap<List<Mark>, Int>()
        private val listJson = ArrayList<String>()
        private val refIndex = HashMap<SourceRef, Int>()
        private val refJson = ArrayList<String>()

        fun envelope(kind: String, value: String): String = buildString {
            append("{\"format\":").append(str(FORMAT))
            append(",\"version\":").append(VERSION)
            append(",\"kind\":").append(str(kind))
            append(",\"marks\":[").append(markJson.joinToString(",")).append(']')
            append(",\"markLists\":[").append(listJson.joinToString(",")).append(']')
            append(",\"sources\":[").append(refJson.joinToString(",")).append(']')
            append(",\"value\":").append(value)
            append('}')
        }

        fun state(s: SessionState): String = buildString {
            append("{\"screen\":").append(str(s.screen))
            append(",\"editor\":").append(s.editor?.let { h -> history(h) { editDoc(it) } } ?: "null")
            append(",\"join\":").append(s.join?.let { h -> history(h) { joinDoc(it) } } ?: "null")
            append(",\"clean\":[").append(s.clean.joinToString(",") { ref(it).toString() }).append(']')
            append(",\"extras\":{")
            append(s.extras.entries.joinToString(",") { str(it.key) + ":" + str(it.value) })
            append("}}")
        }

        fun <T : Any> history(h: History<T>, item: (T) -> String): String = buildString {
            append("{\"past\":[").append(h.past.joinToString(",", transform = item)).append(']')
            append(",\"present\":").append(item(h.present))
            append(",\"future\":[").append(h.future.joinToString(",", transform = item)).append("]}")
        }

        fun editDoc(d: EditDoc): String = buildString {
            append("{\"source\":").append(ref(d.source))
            append(",\"geometry\":").append(geometry(d.geometry))
            append(",\"scaleX\":").append(dbl(d.scaleX))
            append(",\"scaleY\":").append(dbl(d.scaleY))
            append(",\"marks\":").append(markList(d.marks))
            append('}')
        }

        fun geometry(g: Geometry): String =
            "{\"quarterTurns\":${g.quarterTurns},\"flip\":${g.flip},\"angleDeg\":${dbl(g.angleDeg)},\"crop\":${rectD(g.crop)},\"cropAuto\":${g.cropAuto}}"

        fun joinDoc(d: JoinDoc): String = buildString {
            append("{\"cells\":[")
            append(d.cells.joinToString(",") { c ->
                "{\"id\":${str(c.id)},\"source\":${ref(c.source)},\"trim\":[${c.trim.left},${c.trim.top},${c.trim.right},${c.trim.bottom}]," +
                    "\"fill\":[${dbl(c.fill.x)},${dbl(c.fill.y)}]}"
            })
            append("],\"grid\":[").append(d.grid.rows).append(',').append(d.grid.cols).append(']')
            append(",\"mode\":").append(str(d.mode.name))
            append(",\"gap\":").append(d.gap)
            append(",\"background\":").append(d.background)
            append(",\"border\":").append(d.border)
            append('}')
        }

        fun layout(l: JoinLayout): String = buildString {
            append("{\"canvas\":").append(size(l.canvas))
            append(",\"natural\":").append(size(l.natural))
            append(",\"scale\":").append(dbl(l.scale))
            append(",\"capped\":").append(l.capped)
            append(",\"cells\":[")
            append(l.cells.joinToString(",") { c ->
                "{\"index\":${c.index},\"id\":${str(c.id)},\"slot\":${intRect(c.slot)},\"dst\":${intRect(c.dst)},\"src\":${rectD(c.src)}}"
            })
            append("],\"emptySlots\":[").append(l.emptySlots.joinToString(",") { intRect(it) }).append("]}")
        }

        /** The index of ref in the sources table; a join's cells are tabled before the join itself. */
        fun ref(r: SourceRef): Int {
            refIndex[r]?.let { return it }
            val json = when (r) {
                is SourceRef.File -> "{\"type\":\"file\",\"key\":${str(r.key)},\"format\":${str(r.format.name)},\"size\":${size(r.size)}," +
                    "\"orientation\":${r.orientation},\"displayName\":${r.displayName?.let { str(it) } ?: "null"},\"mimeType\":${str(r.mimeType)}}"
                is SourceRef.Join -> "{\"type\":\"join\",\"doc\":${joinDoc(r.doc)},\"layout\":${layout(r.layout)}}"
            }
            val i = refJson.size
            refJson.add(json)
            refIndex[r] = i
            return i
        }

        fun markList(list: List<Mark>): Int {
            listIndex[list]?.let { return it }
            val json = if (list.isEmpty()) {
                "{\"base\":-1,\"add\":[]}"
            } else {
                val prefix = list.subList(0, list.size - 1)
                val base = listIndex[prefix]
                if (base != null) "{\"base\":$base,\"add\":[${mark(list.last())}]}"
                else "{\"base\":-1,\"add\":[${list.joinToString(",") { mark(it).toString() }}]}"
            }
            val i = listJson.size
            listJson.add(json)
            listIndex[list.toList()] = i
            return i
        }

        fun mark(m: Mark): Int {
            markIndex[m]?.let { return it }
            val head = "\"id\":${m.id},\"affine\":${affine(m.affine)},\"colour\":${m.colour},\"strokeWidth\":${dbl(m.strokeWidth)}"
            val json = when (m) {
                is Mark.Line -> "{\"type\":\"line\",$head,\"start\":${vec(m.start)},\"end\":${vec(m.end)}}"
                is Mark.Arrow -> "{\"type\":\"arrow\",$head,\"start\":${vec(m.start)},\"end\":${vec(m.end)}}"
                is Mark.Freehand -> "{\"type\":\"freehand\",$head,\"points\":[${m.points.joinToString(",") { dbl(it.x) + "," + dbl(it.y) }}]}"
                is Mark.Text -> "{\"type\":\"text\",$head,\"content\":${str(m.content)},\"size\":${dbl(m.size)},\"backing\":${str(m.backing.name)}}"
                is Mark.Circle -> "{\"type\":\"circle\",$head,\"radius\":${dbl(m.radius)},\"filled\":${m.filled}}"
            }
            val i = markJson.size
            markJson.add(json)
            markIndex[m] = i
            return i
        }

        fun affine(a: Affine) = "[${dbl(a.sx)},${dbl(a.kx)},${dbl(a.tx)},${dbl(a.ky)},${dbl(a.sy)},${dbl(a.ty)}]"
        fun vec(v: Vec2) = "[${dbl(v.x)},${dbl(v.y)}]"
        fun rectD(r: RectD) = "[${dbl(r.left)},${dbl(r.top)},${dbl(r.right)},${dbl(r.bottom)}]"
        fun intRect(r: IntRect) = "[${r.left},${r.top},${r.right},${r.bottom}]"
        fun size(s: IntSize) = "[${s.width},${s.height}]"
    }

    private fun dbl(d: Double): String {
        require(d.isFinite()) { "the session codec cannot write NaN or infinity" }
        return d.toString()
    }

    private fun str(s: String): String = buildString(s.length + 2) {
        append('"')
        for (ch in s) {
            when {
                ch == '"' -> append("\\\"")
                ch == '\\' -> append("\\\\")
                ch == '\n' -> append("\\n")
                ch == '\r' -> append("\\r")
                ch == '\t' -> append("\\t")
                ch < ' ' -> append("\\u").append(String.format("%04x", ch.code))
                else -> append(ch)
            }
        }
        append('"')
    }

    // ---------------------------------------------------------------- decoding

    private inline fun <T> decodeAs(text: String, kind: String, body: (Dec, Any?) -> T): T {
        try {
            val top = Json(text).parseDocument()
            val root = top as? Map<*, *> ?: throw SessionFormatException("the document is not a JSON object")
            val format = root["format"]
            if (format !is String || format != FORMAT) throw SessionFormatException("field \"format\": not a Photo Bench session")
            val version = (root["version"] as? Num)?.raw?.toIntOrNull()
                ?: throw SessionFormatException("field \"version\": missing or not an integer")
            if (version > VERSION) throw SessionFormatException("field \"version\": $version is newer than $VERSION")
            if (version < 1) throw SessionFormatException("field \"version\": $version is not a known version")
            val k = root["kind"]
            if (k != kind) throw SessionFormatException("field \"kind\": expected \"$kind\"")
            val d = Dec(root)
            if (!root.containsKey("value")) throw SessionFormatException("field \"value\": missing")
            return body(d, root["value"])
        } catch (e: SessionFormatException) {
            throw e
        } catch (e: Exception) {
            throw SessionFormatException("unreadable session: ${e.javaClass.simpleName}: ${e.message}", e)
        }
    }

    /** A number as written, kept as text so that doubles round-trip exactly. */
    private class Num(val raw: String)

    private class Dec(root: Map<*, *>) {
        private val marks = ArrayList<Mark>()
        private val lists = ArrayList<List<Mark>>()
        private val refs = ArrayList<SourceRef>()

        init {
            arr(root["marks"], "marks").forEachIndexed { i, m -> marks.add(markOf(m, "marks[$i]")) }
            arr(root["markLists"], "markLists").forEachIndexed { i, l ->
                val p = "markLists[$i]"
                val o = obj(l, p)
                val base = int(o, "base", p)
                val add = arr(field(o, "add", p), "$p.add").mapIndexed { j, x -> markAt(x, "$p.add[$j]") }
                val start = when {
                    base == -1 -> emptyList()
                    base in 0 until lists.size -> lists[base]
                    else -> fail("$p.base", "refers to a list not yet defined")
                }
                lists.add(start + add)
            }
            arr(root["sources"], "sources").forEachIndexed { i, r -> refs.add(refOf(r, "sources[$i]")) }
        }

        fun state(v: Any?): SessionState {
            val o = obj(v, "value")
            val editor = field(o, "editor", "value")
            val join = field(o, "join", "value")
            val extras = obj(field(o, "extras", "value"), "value.extras")
            return SessionState(
                screen = string(o, "screen", "value"),
                editor = if (editor == null) null else history(editor, "value.editor") { x, p -> editDoc(x, p) },
                join = if (join == null) null else history(join, "value.join") { x, p -> joinDoc(x, p) },
                clean = arr(field(o, "clean", "value"), "value.clean").mapIndexed { i, x ->
                    refAt(x, "value.clean[$i]") as? SourceRef.File ?: fail("value.clean[$i]", "is not a file")
                },
                extras = extras.entries.associate { (k, x) -> (k as String) to (x as? String ?: fail("value.extras.$k", "is not a string")) },
            )
        }

        fun <T : Any> history(v: Any?, p: String, item: (Any?, String) -> T): History<T> {
            val o = obj(v, p)
            val past = arr(field(o, "past", p), "$p.past").mapIndexed { i, x -> item(x, "$p.past[$i]") }
            val present = item(field(o, "present", p), "$p.present")
            val future = arr(field(o, "future", p), "$p.future").mapIndexed { i, x -> item(x, "$p.future[$i]") }
            return History.restore(past, present, future)
        }

        fun editDoc(v: Any?, p: String): EditDoc {
            val o = obj(v, p)
            val listIdx = int(o, "marks", p)
            if (listIdx !in 0 until lists.size) fail("$p.marks", "refers to no mark list")
            return EditDoc(
                source = refAt(field(o, "source", p), "$p.source"),
                geometry = geometry(field(o, "geometry", p), "$p.geometry"),
                scaleX = double(o, "scaleX", p),
                scaleY = double(o, "scaleY", p),
                marks = lists[listIdx],
            )
        }

        fun geometry(v: Any?, p: String): Geometry {
            val o = obj(v, p)
            return Geometry(int(o, "quarterTurns", p), bool(o, "flip", p), double(o, "angleDeg", p), rectD(field(o, "crop", p), "$p.crop"), bool(o, "cropAuto", p))
        }

        fun joinDoc(v: Any?, p: String): JoinDoc {
            val o = obj(v, p)
            val cells = arr(field(o, "cells", p), "$p.cells").mapIndexed { i, c ->
                val cp = "$p.cells[$i]"
                val co = obj(c, cp)
                val t = ints(field(co, "trim", cp), "$cp.trim", 4)
                val f = doubles(field(co, "fill", cp), "$cp.fill", 2)
                JoinCell(
                    id = string(co, "id", cp),
                    source = refAt(field(co, "source", cp), "$cp.source") as? SourceRef.File ?: fail("$cp.source", "is not a file"),
                    trim = Trim(t[0], t[1], t[2], t[3]),
                    fill = FillOffset(f[0], f[1]),
                )
            }
            val g = ints(field(o, "grid", p), "$p.grid", 2)
            val mode = string(o, "mode", p)
            return JoinDoc(
                cells = cells,
                grid = JoinGrid(g[0], g[1]),
                mode = GridMode.entries.firstOrNull { it.name == mode } ?: fail("$p.mode", "is not a grid mode"),
                gap = int(o, "gap", p),
                background = int(o, "background", p),
                border = bool(o, "border", p),
            )
        }

        fun layout(v: Any?, p: String): JoinLayout {
            val o = obj(v, p)
            return JoinLayout(
                canvas = size(field(o, "canvas", p), "$p.canvas"),
                natural = size(field(o, "natural", p), "$p.natural"),
                scale = double(o, "scale", p),
                capped = bool(o, "capped", p),
                cells = arr(field(o, "cells", p), "$p.cells").mapIndexed { i, c ->
                    val cp = "$p.cells[$i]"
                    val co = obj(c, cp)
                    CellPlacement(int(co, "index", cp), string(co, "id", cp), intRect(field(co, "slot", cp), "$cp.slot"),
                        intRect(field(co, "dst", cp), "$cp.dst"), rectD(field(co, "src", cp), "$cp.src"))
                },
                emptySlots = arr(field(o, "emptySlots", p), "$p.emptySlots").mapIndexed { i, r -> intRect(r, "$p.emptySlots[$i]") },
            )
        }

        fun refAt(v: Any?, p: String): SourceRef {
            val i = (v as? Num)?.raw?.toIntOrNull() ?: fail(p, "is not a source index")
            if (i !in 0 until refs.size) fail(p, "refers to no source")
            return refs[i]
        }

        private fun refOf(v: Any?, p: String): SourceRef {
            val o = obj(v, p)
            return when (string(o, "type", p)) {
                "file" -> {
                    val fmt = string(o, "format", p)
                    val dn = field(o, "displayName", p)
                    SourceRef.File(
                        key = string(o, "key", p),
                        format = PictureFormat.entries.firstOrNull { it.name == fmt } ?: fail("$p.format", "is not a picture format"),
                        size = size(field(o, "size", p), "$p.size"),
                        orientation = int(o, "orientation", p),
                        displayName = if (dn == null) null else dn as? String ?: fail("$p.displayName", "is not a string"),
                        mimeType = string(o, "mimeType", p),
                    )
                }
                "join" -> SourceRef.Join(joinDoc(field(o, "doc", p), "$p.doc"), layout(field(o, "layout", p), "$p.layout"))
                else -> fail("$p.type", "is not file or join")
            }
        }

        private fun markAt(v: Any?, p: String): Mark {
            val i = (v as? Num)?.raw?.toIntOrNull() ?: fail(p, "is not a mark index")
            if (i !in 0 until marks.size) fail(p, "refers to no mark")
            return marks[i]
        }

        private fun markOf(v: Any?, p: String): Mark {
            val o = obj(v, p)
            val id = long(o, "id", p)
            val a = doubles(field(o, "affine", p), "$p.affine", 6)
            val affine = Affine(a[0], a[1], a[2], a[3], a[4], a[5])
            val colour = int(o, "colour", p)
            val sw = double(o, "strokeWidth", p)
            return when (string(o, "type", p)) {
                "line" -> Mark.Line(id, affine, colour, sw, vec(field(o, "start", p), "$p.start"), vec(field(o, "end", p), "$p.end"))
                "arrow" -> Mark.Arrow(id, affine, colour, sw, vec(field(o, "start", p), "$p.start"), vec(field(o, "end", p), "$p.end"))
                "freehand" -> {
                    val xs = arr(field(o, "points", p), "$p.points").mapIndexed { i, x -> num(x, "$p.points[$i]").toDouble() }
                    if (xs.size % 2 != 0) fail("$p.points", "has an odd count")
                    Mark.Freehand(id, affine, colour, sw, List(xs.size / 2) { Vec2(xs[2 * it], xs[2 * it + 1]) })
                }
                "text" -> {
                    val b = string(o, "backing", p)
                    Mark.Text(id, affine, colour, sw, string(o, "content", p), double(o, "size", p),
                        Backing.entries.firstOrNull { it.name == b } ?: fail("$p.backing", "is not a backing"))
                }
                "circle" -> {
                    val r = double(o, "radius", p)
                    if (r <= 0.0) fail("$p.radius", "is not > 0")
                    Mark.Circle(id, affine, colour, sw, r, bool(o, "filled", p))
                }
                else -> fail("$p.type", "is not a mark type")
            }
        }

        // -- typed access

        fun fail(p: String, what: String): Nothing = throw SessionFormatException("field \"$p\": $what")
        fun obj(v: Any?, p: String): Map<*, *> = v as? Map<*, *> ?: fail(p, "missing or not an object")
        fun arr(v: Any?, p: String): List<*> = v as? List<*> ?: fail(p, "missing or not an array")
        fun field(o: Map<*, *>, k: String, p: String): Any? = if (o.containsKey(k)) o[k] else fail("$p.$k", "missing")
        fun num(v: Any?, p: String): String = (v as? Num)?.raw ?: fail(p, "is not a number")
        fun string(o: Map<*, *>, k: String, p: String): String = field(o, k, p) as? String ?: fail("$p.$k", "is not a string")
        fun bool(o: Map<*, *>, k: String, p: String): Boolean = field(o, k, p) as? Boolean ?: fail("$p.$k", "is not a boolean")
        fun int(o: Map<*, *>, k: String, p: String): Int = num(field(o, k, p), "$p.$k").toIntOrNull() ?: fail("$p.$k", "is not an integer")
        fun long(o: Map<*, *>, k: String, p: String): Long = num(field(o, k, p), "$p.$k").toLongOrNull() ?: fail("$p.$k", "is not an integer")
        fun double(o: Map<*, *>, k: String, p: String): Double = dbl(field(o, k, p), "$p.$k")
        fun dbl(v: Any?, p: String): Double {
            val d = num(v, p).toDoubleOrNull() ?: fail(p, "is not a number")
            if (!d.isFinite()) fail(p, "is not finite")
            return d
        }
        fun doubles(v: Any?, p: String, n: Int): List<Double> {
            val a = arr(v, p)
            if (a.size != n) fail(p, "needs $n numbers")
            return a.mapIndexed { i, x -> dbl(x, "$p[$i]") }
        }
        fun ints(v: Any?, p: String, n: Int): List<Int> {
            val a = arr(v, p)
            if (a.size != n) fail(p, "needs $n integers")
            return a.mapIndexed { i, x -> num(x, "$p[$i]").toIntOrNull() ?: fail("$p[$i]", "is not an integer") }
        }
        fun vec(v: Any?, p: String): Vec2 = doubles(v, p, 2).let { Vec2(it[0], it[1]) }
        fun rectD(v: Any?, p: String): RectD = doubles(v, p, 4).let { RectD(it[0], it[1], it[2], it[3]) }
        fun intRect(v: Any?, p: String): IntRect = ints(v, p, 4).let { IntRect(it[0], it[1], it[2], it[3]) }
        fun size(v: Any?, p: String): IntSize = ints(v, p, 2).let { IntSize(it[0], it[1]) }
    }

    /** A strict JSON reader: objects as LinkedHashMap, arrays as List, numbers as [Num], depth limited. */
    private class Json(private val s: String) {
        private var i = 0
        private var depth = 0

        fun parseDocument(): Any? {
            val v = value()
            ws()
            if (i != s.length) err("text after the document")
            return v
        }

        private fun err(what: String): Nothing = throw SessionFormatException("JSON: $what at character $i")

        private fun ws() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++
        }

        private fun value(): Any? {
            ws()
            if (i >= s.length) err("unexpected end")
            return when (val c = s[i]) {
                '{' -> nested { obj() }
                '[' -> nested { arr() }
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c in '0'..'9') number() else err("unexpected character")
            }
        }

        private inline fun <T> nested(body: () -> T): T {
            if (++depth > 64) err("nesting too deep")
            val v = body()
            depth--
            return v
        }

        private fun literal(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) err("bad literal")
            i += word.length
            return v
        }

        private fun obj(): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            i++ // {
            ws()
            if (i < s.length && s[i] == '}') { i++; return m }
            while (true) {
                ws()
                if (i >= s.length || s[i] != '"') err("expected a key")
                val k = string()
                ws()
                if (i >= s.length || s[i] != ':') err("expected ':'")
                i++
                m[k] = value()
                ws()
                if (i >= s.length) err("unexpected end in an object")
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; return m }
                    else -> err("expected ',' or '}'")
                }
            }
        }

        private fun arr(): List<Any?> {
            val a = ArrayList<Any?>()
            i++ // [
            ws()
            if (i < s.length && s[i] == ']') { i++; return a }
            while (true) {
                a.add(value())
                ws()
                if (i >= s.length) err("unexpected end in an array")
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; return a }
                    else -> err("expected ',' or ']'")
                }
            }
        }

        private fun string(): String {
            i++ // "
            val b = StringBuilder()
            while (true) {
                if (i >= s.length) err("unterminated string")
                val c = s[i++]
                when {
                    c == '"' -> return b.toString()
                    c == '\\' -> {
                        if (i >= s.length) err("unterminated escape")
                        when (val e = s[i++]) {
                            '"' -> b.append('"'); '\\' -> b.append('\\'); '/' -> b.append('/')
                            'b' -> b.append('\b'); 'f' -> b.append('\u000C'); 'n' -> b.append('\n')
                            'r' -> b.append('\r'); 't' -> b.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) err("short \\u escape")
                                val hex = s.substring(i, i + 4)
                                if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) err("bad \\u escape")
                                b.append(hex.toInt(16).toChar())
                                i += 4
                            }
                            else -> err("bad escape \\$e")
                        }
                    }
                    c < ' ' -> err("control character in a string")
                    else -> b.append(c)
                }
            }
        }

        private fun number(): Num {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i] in '0'..'9' || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
            val raw = s.substring(start, i)
            if (raw == "-" || raw.isEmpty()) err("bad number")
            return Num(raw)
        }
    }
}
