---
id: T04-imaging
title: Imaging: decode, paint, export, save
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00]
owns:
  - plans/T04-imaging.md
  - imaging/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
updated: 2026-12-17
---

# T04: Imaging: decode, paint, export, save

## 1. Purpose

Everything that touches pixels and files: open a picture with its orientation applied, load a preview, paint a document onto a canvas, export it at full resolution with sharp downscaling, encode JPEG or PNG, search for a quality under a byte target, save through MediaStore without changing the original, and keep the session on disk. Carries PF-1: a 50 MP photo goes through every one of these.

## 3. Scope

Owns `imaging/src/**` (main, test, androidTest and its debug host). Implements the service interfaces of `contracts`. No screens. Mark drawing is T06's, reached through `MarkPainter`; join rectangles are T03's, received as a `JoinLayout` value.
