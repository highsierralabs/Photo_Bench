---
id: T08-save
title: The save sheet
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T04]
owns:
  - plans/T08-save.md
  - feature/save/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - imaging/**
updated: 2026-12-17
---

# T08: The save sheet

## 1. Purpose

A user can save the picture as JPEG with a quality or as PNG, with the choice remembered; ask for a maximum file size and see the size and quality before saving; be told when a target cannot be met and take the offered downscale; see when the pixel cap scaled the picture; and share the saved file (OUT-1 to OUT-3, OUT-6, PF-2).

## 3. Scope

Owns `feature/save/src/**`: the sheet and its state. Encoding, the size search and the MediaStore write are T04's, used through `contracts`.
