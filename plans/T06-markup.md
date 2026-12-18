---
id: T06-markup
title: Markup
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T04]
owns:
  - plans/T06-markup.md
  - feature/markup/src/**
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

# T06: Markup

## 1. Purpose

A user can put text (with an outline or a backing box), arrows, lines and freehand strokes on a picture, choose colour and width, and select, move, restyle, edit and delete any mark until the save; the saved file shows them exactly as the screen did (ED-5, and its share of ED-7).

## 3. Scope

Owns `feature/markup/src/**`: the markup `EditorTool` and the `MarkPainter` implementation that both the screen and the export use. Seen alone through its own debug host over a generated picture; the real editor shell is T05's.
