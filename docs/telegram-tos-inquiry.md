# Telegram API ToS inquiry — draft for a human to send

**Status:** DRAFT, not sent. Tracked as **H-3** in `docs/HUMAN_TASKS.md`.

**Send via:** the official Telegram Support form at <https://telegram.org/support>
(use the closest category, keep the subject line below, and save a copy of the exact
text and the confirmation). If the owner already has a written API contact, use it and
record the address here instead. Do **not** send from the test-DC account and do not
include an `api_hash`, phone number, OTP, session data or private media.

**To:** Telegram Support  
**Subject:** API ToS 1.3 and 3.3 — gallery-first Android client using TDLib (written approval requested)  
**Date sent:** [YYYY-MM-DD]  
**Sent by:** [name]  
**Reply address:** [email address]

---

Dear Telegram Support,

We are building an unofficial Android gallery application that uses the official
TDLib library and the Telegram API. We are writing before any public release to ask
for written guidance under the Telegram API Terms of Service
(<https://core.telegram.org/api/terms>, reviewed 2026-12-09).

**What the app does**

- It is gallery-first. Local photos and videos remain on the device and the gallery
  works without Telegram.
- With the user's explicit consent, it backs up selected originals to that user's own
  Saved Messages. Nothing is uploaded before the user enables backup and confirms the
  disclosure.
- It uses the user's own Telegram account through TDLib. The user signs in with their
  phone number, the login code and, if set, their two-step verification password. Those
  credentials are handled by TDLib's locally encrypted session; we do not operate a
  login server.
- Originals are sent as documents with a compact metadata caption (content hash, size,
  timestamp, dimensions, media type and, when they fit, album and original filename).
  A JPEG thumbnail is attached where available.
- There is no peer-to-peer chat UI. The app does not list chats, send messages to other
  people or provide chat features. It only writes to the user's Saved Messages.
- Upload progress and failures are visible in the app and in notifications. The user can
  pause or cancel.
- There is no developer-operated backend. Media, metadata and credentials travel only
  between the user's device and Telegram; the developer receives nothing.
- No AI or machine-learning processing is applied to data obtained from Telegram. Any
  future on-device organization runs only on local media, consistent with clause 1.5.
- The Telegram logo is not used, and the word "Telegram" will not appear in the
  application title (clauses 2.3 and 2.4). The store listing will prominently disclose
  that the app uses the Telegram API (clause 2.2).

**Our two questions**

1. Does clause 1.3 of the API Terms of Service permit this client, given that it
   intentionally implements only gallery backup to the user's Saved Messages and does
   not reproduce the full set of basic Telegram app features, notably a chat UI?
2. Does clause 3.3 (official sponsored messages in channels) apply to an app that only
   reads and writes the user's Saved Messages? If we later offered an optional private
   archive channel owned by the same user, would clause 3.3 apply to that personal
   archive channel?

We are not asking for an exemption from any other clause. If clause 1.3 does not permit
this client, or if we do not receive a written answer, we will treat the client as **not
approved** and will not distribute it. If another review process or agreement is
required for a client like this, please point us to it.

Please reply in writing to [email address]. We can provide the package name, a test
build and our `api_id` on request. We will not send an `api_hash`, phone number, login
code, session data or private media.

Thank you for your time.

[Name]  
[Company or individual]  
[Reply address]
