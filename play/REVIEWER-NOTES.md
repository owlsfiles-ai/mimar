# Reviewer notes — Mi'mar CAD 0.16.0 (for Play Console "App access" / review notes)

## Access
No login, no account, no paywall. All features are reachable immediately.
A sample DXF is bundled in the app (open from the library/sample entry);
any DXF/DWG file can be opened via the system file picker. DWG decoding
(GNU LibreDWG 0.15, arm64-v8a only) runs in a separate `:dwg` process with
size/entity caps and a declared-truncation notice; malformed files are
rejected with a classified error, never a crash of the main process
(adversarial JVM fuzz of the model/DXF parsers: every truncation, 3,000
seeded mutations, huge counts, NaN/Inf geometry — see
`DwgAdversarialTest.kt`; the native library itself needs a real arm64
device to fuzz, which is why DWG is labelled experimental in the listing).

## Optional AI assistant — bring your own key (BYOK)
- The AI assistant is OFF by default and has no bundled key, account, or
  server of ours. It only works if the user enters **their own API key**
  for a provider they choose (OpenAI, Anthropic, Google Gemini, DeepSeek,
  Groq, OpenRouter, Mistral, xAI, a custom OpenAI-compatible https
  endpoint, or a local model via Ollama/LM Studio on
  localhost/127.0.0.1/10.0.2.2), or uses manual copy-paste with any AI chat.
- Reviewers do NOT need a key to review the app: CAD viewing/editing,
  layers, measure, export and the sample drawing work fully without AI.
  If a key is wanted for testing, any provider key works; the flow is:
  AI button → choose provider → paste key → prominent disclosure naming
  exactly what is sent → consent per provider host → Send.
- What is sent on Send, and only then: the user's question text, the open
  drawing's entity count and layer names, and the user's API key in the
  provider's authentication header. The drawing file/geometry is never
  uploaded by the app.
- Key transfer statement: the key is stored encrypted (AES-256-GCM,
  Android Keystore key that never leaves the device), excluded from
  Android backup and device-to-device transfer, never sent anywhere
  except as the auth header to the provider host the user configured,
  never over cleartext http except loopback/emulator-host local models
  (cleartext is disabled globally; Network Security Config excepts only
  localhost/127.0.0.1/10.0.2.2; a LAN endpoint must be https). Consent is
  revocable in the AI dialog; clearing app data deletes the stored key.
- Generative-AI policy: output comes from the third-party model the user
  chose and keyed; proposed drawing actions are shown for review and
  applied only after explicit user confirmation; a "Report AI output"
  button shares a report via an app the user chooses (we run no server).

## Data safety summary
Collected/shared: only the optional AI question text + entity count +
layer names, shared with the user-configured provider, optional,
encrypted in transit (https). Everything else stays on-device.
No ads, no analytics, no tracking, no dangerous permissions
(INTERNET only, for the AI assistant above).

## Honest limits (also in listing)
Experimental arm64-only DWG; very large drawings capped by device memory
with on-screen notice; 20 interface languages, translations beyond
Arabic/English are machine-assisted and not all human-reviewed; not a
full CAD authoring suite and no parity claim with paid CAD.
Privacy policy: https://owlsfiles-ai.github.io/mimar/privacy.html
Contact: hamzaadsyi@gmail.com
