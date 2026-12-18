---
id: T09-clean
title: Remove metadata
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T02, T04]
owns:
  - plans/T09-clean.md
  - feature/clean/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - core/meta/**
  - imaging/**
updated: 2026-12-17
---

# T09: Remove metadata

## 1. Purpose

A user can pick or share in one or several pictures, read in plain words what each carries, get cleaned copies named `_clean` in `Pictures/Photo Bench/` with the image data untouched, be offered a JPEG copy for HEIC, and share the copies on (OUT-5).

## 3. Scope

Owns `feature/clean/src/**`: the flow's screens and state. The report and the stripper are T02's; the MediaStore write is T04's.
