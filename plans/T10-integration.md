---
id: T10-integration
title: The app: wiring, share targets, restore, release build
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T01, T02, T03, T04, T05, T06, T07, T08, T09]
owns:
  - plans/T10-integration.md
  - app/src/**
  - app/proguard-rules.pro
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - core/**
  - imaging/**
  - feature/**
updated: 2026-12-17
---

# T10: The app: wiring, share targets, restore, release build

## 1. Purpose

The parts become one app: a home screen, the Photo Picker for one and several, the two share targets, navigation between home, editor, join, save and clean, state that survives rotation and process death, the release build signed from a keystore outside the repository, and end-to-end device tests (IN-1 to IN-4, JN-5, PL-1 to PL-5).

## 3. Scope

Owns `app/src/**` and `app/proguard-rules.pro`. Changes no module but its own: a defect in a feature goes back to that feature's plan.
