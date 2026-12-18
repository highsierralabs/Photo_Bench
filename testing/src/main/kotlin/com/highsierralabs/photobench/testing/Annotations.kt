package com.highsierralabs.photobench.testing

/** Only `node scripts/device-suite.mjs --phone` runs it; the gate and check-task --device exclude it. */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
annotation class PhoneSuite

/** The release smoke pass on the tablet and Android 10 emulators (`device-suite.mjs --avd ... --smoke`). */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
annotation class Smoke

/**
 * A class with test methods named phase1 and phase2. The scripts run phase1, then Home and `am kill` of the target
 * package, then phase2 (T10 A-2), each with `--no-restart`. Excluded from the plain device run.
 */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS)
annotation class TwoPhase
