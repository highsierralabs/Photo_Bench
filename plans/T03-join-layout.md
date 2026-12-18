---
id: T03-join-layout
title: Join layout and empty-space detection
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00]
owns:
  - plans/T03-join-layout.md
  - core/join/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
updated: 2026-12-17
---

# T03: Join layout and empty-space detection

## 1. Purpose

The maths behind JN-1, JN-3, JN-4, JN-6, JN-7 and PF-2: from a `JoinDoc` to the canvas size and each cell's rectangles for every layout and grid mode, with trims, gap, border and the pixel cap; and finding near-uniform bands along edges that face a seam. Pure Kotlin, proven by unit tests; the join screen (T07) and the export (T04) are its users.

## 3. Scope

Owns `core/join/src/**` (main and test). No Android, no UI, no decoding: detection works on a pixel-grid interface.
