---
id: T01-geometry
title: Crop and straighten geometry
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00]
owns:
  - plans/T01-geometry.md
  - core/geometry/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
updated: 2026-12-17
---

# T01: Crop and straighten geometry

## 1. Purpose

The maths behind ED-1 to ED-4: a crop box that stays inside a turned picture under any preset, the largest upright rectangle when straightening, turning and flipping a crop, and resize arithmetic. Pure Kotlin, proven by unit tests; the editor (T05) is its user.

## 3. Scope

Owns `core/geometry/src/**` (main and test). No Android, no UI. The matrix from `Geometry` to pixels is T00's (`core/model`); this task builds the constraint solving on top of it.
