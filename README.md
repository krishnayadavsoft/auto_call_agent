# Auto Call Agent

Consent-based sequential voice notification dashboard. Demo mode places no calls. Live text-to-speech and hosted audio playback require a configured Twilio account and compliance with applicable telecom rules.

## Render
Runtime: Node. Build: `npm install`. Start: `npm start`. Health check: `/healthz`.

Set `ADMIN_PASSWORD`, `SESSION_SECRET`, and `DEMO_MODE=true`. For live calls only, configure `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_PHONE_NUMBER`, and `PUBLIC_BASE_URL`. Live calling may incur charges. Only contact recipients who explicitly consented; honor opt-outs and applicable TRAI/DLT and provider requirements.
