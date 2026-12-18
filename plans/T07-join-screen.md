---
id: T07-join-screen
title: The join screen
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T03, T04]
owns:
  - plans/T07-join-screen.md
  - feature/join/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - core/join/**
  - imaging/**
updated: 2026-12-17
---

# T07: The join screen

## 1. Purpose

A user can lay several pictures out as a row, column or grid, reorder them by dragging or tapping, add, remove and replace, set gap, background and border, trim at any seam with handles, crop one cell on all four edges, and have empty space found and removed, then carry the result into the editor (JN-1 to JN-7, PF-2's notice).

## 3. Scope

Owns `feature/join/src/**`. Layout and detection maths are T03's; drawing a join to pixels is T04's. The editor it hands over to is T05's, reached through the app (T10).
