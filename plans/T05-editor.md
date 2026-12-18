---
id: T05-editor
title: The editor screen
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T01, T04]
owns:
  - plans/T05-editor.md
  - feature/editor/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - core/geometry/**
  - imaging/**
updated: 2026-12-17
---

# T05: The editor screen

## 1. Purpose

A user can open one picture and crop it with handles and presets, pinch to zoom, rotate, flip, straighten with a fine control and a grid, resize by pixels or percentage, and undo and redo every step (ED-1 to ED-4, ED-6, PF-3), with the tools under the picture on a phone and beside it on a wide screen.

## 3. Scope

Owns `feature/editor/src/**`. Provides the editor screen and the slot that other tools plug into (`EditorTool` in `contracts`). The markup tool is T06's and the save sheet is T08's; both are handed to the editor by the app (T10).
