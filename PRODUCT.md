# Product

<!-- impeccable:product-schema 1 -->

## Platform

adaptive

## Users

Primary users are Android application, automotive (IVI / head-unit), and embedded-device developers working on macOS, Windows, or Linux desktops alongside an IDE and physical test devices or development boards. Their daily job is inspecting connected device hardware status, installing and managing APKs/permissions, transferring files, tailing and filtering Logcat, mirroring screens via Scrcpy, and sending remote/system controls without juggling scattered terminal commands.

## Product Purpose

EasyADB is a cross-platform Compose Desktop (Kotlin/JVM + ddmlib) ADB workbench that unifies device diagnostics, app/process/permission control, file browsing and drag-and-drop transfer, custom command shortcuts, Logcat streaming/recording, and Scrcpy mirroring in one fast, keyboard-friendly desktop workspace. Success means a developer can verify device health, trigger high-frequency ADB actions, transfer files, and inspect logs in seconds with minimal window chrome and zero friction.

## Positioning

Unlike single-purpose CLI wrappers or generic mobile-style admin panels, EasyADB combines low-level embedded/automotive device telemetry (CPU ABI, build fingerprint, storage, wireless ADB, D-pad/key-event remote, developer toggles) with a full multi-module desktop workbench (Apps & Permissions, File Manager with APK inspection, Logcat + Screen Record, Scrcpy, Task Queue, and System Tray).

## Operating Context

Used continuously on desktop monitors or laptops alongside Android Studio, IntelliJ IDEA, terminals, and USB/Wi-Fi Android boards (often `userdebug` builds, non-touch or automotive displays). Users operate in both dark IDE-companion environments and bright office lighting, and expect native-feeling desktop density, slim window chrome (~38dp), keyboard shortcuts, drag-and-drop APK/file workflows, and immediate feedback on clipboard/device actions.

## Capabilities and Constraints

- Tech stack: Kotlin/JVM, Compose Multiplatform Desktop, Material 3, ddmlib, Scrcpy, FileKit, system tray integration.
- Core modules: Home (device overview, storage, quick actions, D-pad & device controls), Apps (installed packages, APK metadata, runtime permissions, running processes), Files (directory navigation, search, favorites, drag-and-drop upload/download, APK inspector), Debug (custom shortcuts, Logcat viewer/filter/capture/screen-record, Scrcpy), Settings (ADB/tool management, appearance, window/tray behavior), and global Task Panel.
- Real-world UI constraint: macOS uses full-window content with a transparent titlebar (`apple.awt.fullWindowContent` + `apple.awt.transparentTitleBar`); the top bar must remain slim (~36–40dp) and consistent across every screen.
- Must support dark/dim working environments clearly (and maintain theme parity across dark and light modes when implemented).

## Brand Commitments

- Name: EasyADB.
- Existing icon motif: clean green Android head mark paired with the EasyADB name.
- Language: Simplified Chinese primary UI (with localization support via properties files).
- Scheme 1 (retained baseline): Obsidian dark slate with restrained blue accent and slim unified top bar.

## Product Principles

1. **Task-first density**: Window chrome recedes; hardware status, file tables, and Logcat viewports command maximum usable space.
2. **Semantic discipline**: Accent and status colors communicate real device state, selection, or destructive risk—never decoration.
3. **Zero ambiguity**: Distinct controls never share conflicting names (e.g., task queue vs. Android recents), and every action gives crisp feedback.
4. **Cross-screen consistency**: One unified slim top chrome, one navigation model, and one component vocabulary govern all five workspaces.
