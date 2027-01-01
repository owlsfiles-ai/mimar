# Data safety declarations — Mi'mar CAD 0.16.0 (draft for Play Console)

Honest answers for the Data safety form. Nothing submitted yet.

## Does your app collect or share any of the required user data types?
**Yes — only through the optional, user-configured AI assistant.**
Everything else (drawings, marks, settings) stays on the device and is
not collected.

## Data types

### User content — other user-generated content / messages
- Collected: **Yes, optionally.** When the user presses Send in the AI
  dialog, their question text plus the open drawing's entity count and
  layer names are transmitted.
- Shared: **Yes — with the AI provider the user configured** (their own
  API key / endpoint), only after a prominent in-app disclosure and
  consent, per provider host. Mi'mar operates no server and receives
  nothing.
- Purpose: App functionality (answering the user's question / proposing
  drawing actions).
- Optional or required: **Optional** — the app works fully without it;
  manual copy-paste and local-model routes send nothing to a cloud
  provider.
- Encrypted in transit: **Yes** for cloud providers (https enforced;
  cleartext http disabled globally, loopback-only exception for a
  local model on the device itself).
- Deletion: data sent to a provider is governed by that provider's
  policy; the app stores no copy server-side. Locally, clearing app
  data deletes settings, marks and the stored key.

### Personal info / financial / location / contacts / photos / files
- **Not collected, not shared.** Drawing files are opened locally via
  the system picker and never uploaded by the app. (If the user
  pastes drawing text into an AI question, that is their question
  text, covered above.)

### App activity, diagnostics, device IDs
- **Not collected.** No analytics, ads, crash-reporting or tracking
  SDKs are bundled.

## Security practices
- Data encrypted in transit: Yes (https; see loopback note above).
- Users can request data deletion: no server-side data exists; local
  data is deleted by clearing app data / uninstalling. Provider-side
  deletion follows the provider's policy.
- Independent security review: **No** (do not claim).
- Families policy / children: not directed at children.

## Permissions justification
- `INTERNET`: optional AI assistant only, user-initiated, to the
  provider the user configured. No other network use.
- No dangerous permissions.

## AI-generated content policy notes
- Generative AI is provided by third-party models chosen and keyed by
  the user; the app itself generates no model output.
- In-app reporting: "Report AI output" button shares a report through
  an app the user chooses (no Mi'mar server).
- Proposed drawing actions require explicit user confirmation.
