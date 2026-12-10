# Release gates

This file records evidence for gates that must be satisfied before any public
release. The machine-readable switch is `release-gates.properties`.

## Telegram on-device client approval — **NOT APPROVED**

- Flag: `telegram_tos_written_approval=false`
- Requirement: PRD §11 (D-11). Before any public release that includes
  `:provider:telegram`, Telegram must answer the written inquiry about API ToS
  clauses 1.3 (basic features of official apps) and 3.3 (sponsored messages in
  channel-content apps). A human sends the letter; the agent only drafts it.
- No answer = not approved. Sideloading, open source, a token chat screen or a
  store listing are **not** exemptions.
- The build must fail when `:provider:telegram` is on a release classpath and
  this flag is not `true`. The `verifyReleaseGates` task is wired in `/p0-10`;
  until then the gate is not yet enforced by Gradle.

### Evidence required to flip the flag

Add all of the following, then set `telegram_tos_written_approval=true`:

1. Date the inquiry was sent and the recipient/address.
2. Date and full text (or a link to a durable copy) of Telegram's written answer.
3. A one-line summary of what was approved: gallery-first client, Saved Messages
   only, no peer chat UI, and whether clause 3.3 applies.
4. Name of the human who recorded the approval.

Flipping the flag is a human action. CI must never modify it.

## Other gates

| Gate | Status |
|---|---|
| TDLib ToS / API approval (above) | Not approved |
| Final package id frozen before first Play upload (D-03) | Not decided |
| Final product name and trademark clearance (D-12) | Not decided |
| Store listing disclosure of Telegram API use (ToS 2.2) | Not prepared |
