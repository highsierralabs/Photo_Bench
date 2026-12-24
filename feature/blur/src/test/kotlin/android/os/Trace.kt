package android.os

/** Stands in for the SDK stub, which throws in a JVM test: Compose marks its work with it (BlurProbeTest). */
object Trace {
    @JvmStatic fun beginSection(name: String) = Unit
    @JvmStatic fun endSection() = Unit
}
