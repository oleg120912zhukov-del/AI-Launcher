# Claude review — AI Launcher 0.2.0-dev

Please review the latest `main` branch of:
https://github.com/oleg120912zhukov-del/AI-Launcher

This is a Kotlin + Jetpack Compose Android HOME launcher.

## Scope of this review
Review commits after the 0.1.0 baseline, especially:
- `app/src/main/java/app/ailauncher/MainActivity.kt`
- `app/src/main/java/app/ailauncher/AgentCommand.kt`
- `app/src/main/AndroidManifest.xml`
- `app/build.gradle.kts`
- `.github/workflows/android.yml`

## Product intent
The app is intended to become a deeply integrated, customizable Android launcher with a personal AI agent. The star is the assistant's visual identity. The current milestone is only a UI and deterministic local-command foundation; it is NOT yet an LLM-powered agent.

## Please check
1. Kotlin/Compose compile errors and API compatibility with the current Compose BOM.
2. Runtime issues in navigation, app discovery, icon loading, and launching.
3. Whether assistant commands are parsed safely and do only the action described.
4. Whether theme selection is currently transient (in-memory) and how to persist it with DataStore in a later patch.
5. Accessibility, UI state, and Material 3 layout issues.
6. Android 11+ package visibility and HOME intent-filter behavior.
7. Whether any permissions are missing or unnecessarily broad.

## Safety and product constraints
- Never silently send messages, delete data, make purchases, or perform other consequential actions. Require explicit user confirmation.
- Do not use AccessibilityService as a shortcut or enable it silently. If needed later, explain the capability, limitations, and explicit opt-in.
- Prefer official Android APIs and least privilege.
- Do not add paid API requirements. Keep model providers replaceable.

## Output
First report only confirmed issues, with file paths and line references. Separate compile blockers from recommendations. Then propose the smallest safe patch. Do not rewrite the whole project and do not claim a build passed unless you actually ran it.
