---
id: T02-meta
title: Metadata report and lossless stripper
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00]
owns:
  - plans/T02-meta.md
  - core/meta/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
updated: 2026-12-17
---

# T02: Metadata report and lossless stripper

## 1. Purpose

The engine of OUT-4 and OUT-5: say in plain kinds what a JPEG, PNG or WebP carries, and write a copy with the metadata gone and the image data byte for byte untouched. Pure Kotlin, proven by unit tests on generated files and read back with parsers it shares no code with.

## 3. Scope

Owns `core/meta/src/**` (main and test). No Android, no decoding of pixels. HEIC is out of scope here (T09 offers the JPEG copy).
