---
id: T12-release
title: Release
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T11]
owns:
  - plans/T12-release.md
  - README.md
  - docs/BUILD.md
  - docs/screenshots/**
  - docs/release/**
  - THIRD_PARTY_NOTICES.md
  - tools/**
reads:
  - architecture.md
  - AGENTS.md
  - docs/RUN_LOG.md
updated: 2026-12-17
---

# T12: Release

## 1. Purpose

The signed release APK at `docs/release/photo-bench-1.0.0.apk`, a README that shows the app to someone who has never seen it, `docs/BUILD.md` with how it was built, what was checked and what was not, every known limit and the build cost, screenshots from the emulators, third-party notices, and the release check.

## 3. Scope

Owns `README.md`, `docs/BUILD.md`, `docs/screenshots/**`, `docs/release/**`, `THIRD_PARTY_NOTICES.md` and `tools/**` (the release check). No licence file. Screenshots use generated or public-domain pictures only, never the operator's test photos.
