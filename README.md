# Sudo Sleep — Android Timetable & Academic Planner

Subjects, weighted gradebook, weekly timetable with week-aware conflict detection, exams & deadlines, local reminders, and PNG/PDF timetable export.

```
SudoSleep/
├── android/   Android client (Kotlin, Jetpack Compose, Material 3)
└── docs/      Database design (Mermaid ER diagram, constraints)
```

The backend REST API lives on its own branch (`sudo-sleep-backend`) and is deployed at:
- **API Base URL:** `https://oem-yoga-slim-6-14apu8.tail534c9f.ts.net:8443/`
- **Swagger UI:** `https://oem-yoga-slim-6-14apu8.tail534c9f.ts.net:8443/swagger-ui/index.html`

## Getting Started

1. Open `android/` in **Android Studio**.
2. Sync Gradle and build/run `:app` (the deployed HTTPS `API_BASE_URL` is configured by default and can optionally be overridden in `android/local.properties`).
3. See [android/README.md](android/README.md) for app features and configuration details.
