const express = require("express");
const session = require("express-session");
const twilio = require("twilio");
const path = require("path");

const app = express();
app.set("trust proxy", 1);
app.use(express.json({ limit: "100kb" }));
app.use(session({
  name: "callagent.sid",
  secret: process.env.SESSION_SECRET || "development-only-change-this-secret",
  resave: false,
  saveUninitialized: false,
  cookie: { httpOnly: true, sameSite: "strict", secure: process.env.NODE_ENV === "production", maxAge: 8 * 60 * 60 * 1000 }
}));
app.use(express.static(path.join(__dirname, "public")));

const PORT = process.env.PORT || 3000;
let activeJob = null;
let twilioClient = null;

function getClient() {
  const { TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN } = process.env;
  if (!TWILIO_ACCOUNT_SID || !TWILIO_AUTH_TOKEN || !process.env.TWILIO_PHONE_NUMBER) return null;
  if (!twilioClient) twilioClient = twilio(TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN);
  return twilioClient;
}
function auth(req, res, next) {
  if (req.session && req.session.loggedIn) return next();
  return res.status(401).json({ error: "Please sign in first." });
}
function makeTwiml(job) {
  const voice = new twilio.twiml.VoiceResponse();
  if (job.mode === "audio") voice.play(job.audioUrl);
  else voice.say({ voice: "alice", language: "en-IN" }, job.message);
  voice.hangup();
  return voice.toString();
}

async function launchNext(job) {
  if (activeJob !== job || job.status !== "running") return;
  const number = job.numbers[job.index];
  if (!number) {
    job.status = "completed";
    job.currentNumber = null;
    return;
  }
  job.currentNumber = number;
  if (job.mode === "demo" || process.env.DEMO_MODE === "true") {
    job.results.push({ number, status: "demo (no call placed)", at: new Date().toISOString() });
    job.index++;
    setTimeout(() => launchNext(job), 1000);
    return;
  }
  const c = getClient();
  if (!c) {
    job.status = "error";
    job.error = "Twilio credentials are missing. Add them in Render Environment.";
    return;
  }
  try {
    const callbackBase = (process.env.PUBLIC_BASE_URL || "").replace(/\/$/, "");
    if (!callbackBase.startsWith("https://")) throw new Error("Set PUBLIC_BASE_URL to your deployed HTTPS Render URL.");
    const call = await c.calls.create({
      to: number,
      from: process.env.TWILIO_PHONE_NUMBER,
      twiml: makeTwiml(job),
      statusCallback: callbackBase + "/api/calls/status",
      statusCallbackMethod: "POST",
      statusCallbackEvent: ["completed"]
    });
    job.lastCallSid = call.sid;
    job.results.push({ number, status: "call initiated", sid: call.sid, at: new Date().toISOString() });
  } catch (err) {
    job.results.push({ number, status: "failed", error: err.message, at: new Date().toISOString() });
    job.index++;
    job.currentNumber = null;
    setTimeout(() => launchNext(job), 1200);
  }
}

app.post("/api/login", (req, res) => {
  if (!process.env.ADMIN_PASSWORD) return res.status(503).json({ error: "Set ADMIN_PASSWORD in Render Environment first." });
  if (!req.body || req.body.password !== process.env.ADMIN_PASSWORD) return res.status(401).json({ error: "Incorrect password." });
  req.session.loggedIn = true;
  res.json({ ok: true });
});
app.post("/api/logout", (req, res) => req.session.destroy(() => res.json({ ok: true })));
app.get("/api/me", (req, res) => res.json({ loggedIn: !!(req.session && req.session.loggedIn), configured: !!process.env.ADMIN_PASSWORD }));
app.get("/api/status", auth, (req, res) => res.json({ job: activeJob }));
app.post("/api/calls/start", auth, (req, res) => {
  if (activeJob && activeJob.status === "running") return res.status(409).json({ error: "A call queue is already running." });
  const body = req.body || {};
  if (body.consent !== true) return res.status(400).json({ error: "Confirm recipient consent before starting." });
  const numbers = [...new Set(String(body.numbers || "").split(/[\s,;]+/).map(v => v.trim()).filter(Boolean))];
  if (!numbers.length || numbers.length > 50) return res.status(400).json({ error: "Enter between 1 and 50 phone numbers." });
  if (numbers.some(n => !/^\+[1-9]\d{7,14}$/.test(n))) return res.status(400).json({ error: "Use international number format, e.g. +919876543210." });
  const mode = ["text", "audio"].includes(body.mode) ? body.mode : "demo";
  const message = String(body.message || "").trim();
  const audioUrl = String(body.audioUrl || "").trim();
  if (mode === "text" && (!message || message.length > 500)) return res.status(400).json({ error: "Enter a spoken message up to 500 characters." });
  if (mode === "audio" && !/^https:\/\//i.test(audioUrl)) return res.status(400).json({ error: "Audio must be hosted at a public HTTPS URL." });
  if (mode !== "demo" && process.env.DEMO_MODE !== "true" && !getClient()) return res.status(400).json({ error: "Twilio is not configured. Set its credentials in Render Environment." });
  activeJob = { id: Date.now().toString(), status: "running", mode, numbers, index: 0, currentNumber: null, results: [], message, audioUrl, createdAt: new Date().toISOString() };
  launchNext(activeJob);
  res.json({ ok: true, job: activeJob });
});
app.post("/api/calls/stop", auth, (req, res) => {
  if (activeJob && activeJob.status === "running") activeJob.status = "stopped";
  res.json({ ok: true, job: activeJob });
});
app.post("/api/calls/status", (req, res) => {
  if (activeJob && activeJob.status === "running" && req.body.CallSid === activeJob.lastCallSid) {
    activeJob.index++;
    activeJob.currentNumber = null;
    activeJob.lastCallSid = null;
    launchNext(activeJob);
  }
  res.sendStatus(200);
});
app.get("/healthz", (req, res) => res.json({ ok: true }));
app.listen(PORT, () => console.log("Auto Call Agent listening on " + PORT));
