# Auto Call Agent Web + Auto Call Agent App

This repository contains two editions:

- **Auto Call Agent Web** — Node.js dashboard deployed on Render. Demo mode places no calls. Live provider calling requires Twilio credentials and compliance with telecom rules.
- **Auto Call Agent App** — Android application source in `android/`. It is intended to place calls using the phone's SIM after the user grants Android permissions.

## Web deployment (Render)
Runtime: Node. Build: `npm install`. Start: `npm start`. Health check: `/healthz`.

Set `ADMIN_PASSWORD`, `SESSION_SECRET`, and `DEMO_MODE=true`. For live web calls only, configure `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_PHONE_NUMBER`, and `PUBLIC_BASE_URL`. Live calling may incur charges.

## Android APK
Open the `android/` folder as a Gradle project, or run the GitHub Actions workflow **Build Android APK**. The debug APK is uploaded as a workflow artifact.

Android cellular calling and in-call audio behavior depend on the device, Android version, carrier, and system dialer. A normal third-party app cannot guarantee TTS audio injection into a cellular call. Test with your own number first. Use only with recipients' explicit consent and follow applicable Indian telecom requirements.
