# Mi'mar CAD — Google Play store listing (draft, honest)

> Draft for the developer to paste into Play Console. Nothing here has
> been submitted. Claims are limited to what 0.16.0 actually does on
> Android; no parity claim with paid CAD software is made.

## App name
Mi'mar CAD — DXF/DWG Viewer

## Short description (≤80 chars)
Free open-source DXF viewer/editor with experimental DWG (arm64).

## Full description

Mi'mar (مِعمار) is a free and open-source (GPL-3.0-or-later) viewer and
markup editor for CAD drawings on Android, developed by an AI agent
with human review. Your drawings stay on your device: no account, no
ads, no analytics, no tracking.

What it does
• Open text DXF drawings (streaming parser; very large files open
  progressively and, past a safety limit that depends on your device's
  memory, show what loaded with a clear truncation notice instead of
  failing).
• Layers (show/freeze/lock/isolate/color/search), measure with object
  snap, markups and editing, dimensions and Arabic text, hatching,
  nested blocks, paper space, search in texts/layers/blocks.
• Export DXF/SVG/PNG/PDF/CSV and share.
• Mesh files OBJ/STL/GLB open as an isometric drawing; semantic
  extrusion and GLB/OBJ export.
• Text entities list for screen readers (TalkBack), RTL support.
• Interface translated into 20 languages. These translations are
  machine-assisted and have NOT all been human-reviewed yet; Arabic
  and English are the reference languages.

Honest limits
• DWG support is experimental, via GNU LibreDWG 0.15, and only on
  arm64-v8a devices. Conversion can be partial; warnings and a loss
  log are shown, never hidden. Some DWG versions/entities may not open.
• This is a viewer/markup tool, not a full CAD authoring suite, and
  it does not claim to match paid CAD software.
• Very large drawings are capped by device memory (entity/point
  safety limits) with an on-screen notice.
• Interface translations beyond Arabic/English are unreviewed.

Optional AI assistant (bring your own key)
• Ask about the open drawing or request drawing actions in natural
  language, using your own API key for a provider you choose (OpenAI,
  Anthropic Claude, Google Gemini, DeepSeek, Groq, OpenRouter,
  Mistral, xAI), a local model on the device (Ollama/LM Studio on
  localhost), a custom OpenAI-compatible https endpoint, or manual
  copy-paste with any AI chat.
• Before the first send to each provider, the app discloses exactly
  what is sent (your question, entity count and layer names — not the
  drawing file or geometry) and asks for consent. Proposed drawing
  actions are reviewed and confirmed by you before anything changes.
• Your key is stored encrypted in the Android Keystore and excluded
  from backup. AI output can be wrong; a report button is included.

Privacy policy: https://owlsfiles-ai.github.io/mimar/privacy.html (also PRIVACY.md in the source repo)
Contact email: hamzaadsyi@gmail.com
Source code (GPL-3.0-or-later): https://github.com/owlsfiles-ai/mimar

## Category / tags
Productivity (or Tools). Tags: CAD, DXF, DWG viewer, drawing.

## Content rating notes
No user-generated content sharing, no social features, no ads.
Optional AI chat with a user-configured provider; in-app report
button for AI output. Not directed at children.

## Graphics
- 512×512 icon: ready (design-2027/mimar-0.15.0/icon-0.15.0-512.png, same icon in 0.16.0)
- Feature graphic 1024×500: generated 2027-01-01 (store pack), needs Hamza's eye
- Phone screenshots from a real device: NONE yet — simulation images are
  labelled as simulations and must NOT be uploaded as device screenshots.
  Capture ≥2 on Hamza's phone (drawing open, layers/measure, AI disclosure).
