# Chatly Guardian Control

Android control panel for the Chatly Guardian Minecraft bot.

## Build
GitHub Actions builds a debug APK on every push to `main`. Download it from the workflow run's Artifacts section.

## Connection
The app expects the Guardian service to expose authenticated HTTPS endpoints:
- `GET /api/control/status`
- `POST /api/control/monitoring` with `{"enabled":true|false}`

Authenticate with `Authorization: Bearer <GUARDIAN_CONTROL_TOKEN>`.

The control API must be enabled on the Guardian Railway service and the token must be configured as a Railway secret. Never commit the token to this repository.

## Important
Movement alerts are only review signals. They are not proof of cheating and must not trigger automatic punishment.


## Windows
A Windows desktop control panel is available. GitHub Actions builds `Chatly-Guardian-Control.exe` on pushes affecting `desktop/` or the Windows workflow. Download it from the workflow run's Artifacts section. It uses the same HTTPS control API and bearer token as the Android app. The token is entered at runtime and is not embedded in the executable or repository.
