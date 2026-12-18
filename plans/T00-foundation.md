---
id: T00-foundation
title: Foundation: the build, the contracts, the tooling
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: []
owns:
  - plans/T00-foundation.md
  - settings.gradle.kts
  - build.gradle.kts
  - gradle.properties
  - gradlew
  - gradlew.bat
  - gradle/**
  - app/build.gradle.kts
  - imaging/build.gradle.kts
  - contracts/**
  - testing/**
  - core/model/**
  - ui/common/**
  - core/geometry/build.gradle.kts
  - core/meta/build.gradle.kts
  - core/join/build.gradle.kts
  - feature/editor/build.gradle.kts
  - feature/markup/build.gradle.kts
  - feature/join/build.gradle.kts
  - feature/save/build.gradle.kts
  - feature/clean/build.gradle.kts
  - scripts/**
reads:
  - architecture.md
  - AGENTS.md
  - docs/BRIEF.md
updated: 2026-12-17
---

# T00: Foundation: the build, the contracts, the tooling

## 1. Purpose

Nothing a user sees yet. After this task every other task has a module to build in, frozen contracts to build against, generated test pictures, a debug host to see its screen alone on an emulator, a per-task check, and the gate.

## 3. Scope

Owns the whole Gradle build (root files, the version catalog, every module's `build.gradle.kts`), the contract modules `core/model` and `contracts`, the shared UI in `ui/common`, the test support in `testing`, and `scripts/`. Does not write any feature, the imaging implementation, or anything under another module's `src/`. Runs alone, before every other task.
