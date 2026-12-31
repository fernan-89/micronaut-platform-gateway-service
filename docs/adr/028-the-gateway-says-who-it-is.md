# ADR-028: The Gateway Says Who It Is on Its Own Calls

## Status
Accepted. Extends [ADR-023](023-audit-recording-on-the-compliance-ledger.md) and [ADR-026](026-plan-based-feature-gating.md).

## Context
The gateway makes two calls that nobody outside asked for: it appends to the compliance ledger, and it asks billing whether a plan includes a
feature. Both went out without a token. With the token security on, the ledger and billing refuse them with a 401, and both calls fail open:
- no request was recorded on the ledger, and only the counter `gateway.audit.dropped` and a warning in the log showed it;
- every feature was let through, whatever the plan.

Found on 2026-12-30, when the e2e began to print the entries that the gateway drops.

## Decision
- The gateway asks the issuer for a `SERVICE` token of its own, as every service that calls another one does (kit ADR-010), and presents it on the
  clients `gateway-audit` and `gateway-billing`.
- The filter lives here and not in the kit: these two clients exist only in the gateway.
- **Never on `gateway-upstream`.** A service token acts for any organisation, so on a relayed call it would let every caller in.
- Both calls stay fail-open. A question to billing has 3 seconds for everything, the token included, so that an issuer that hangs holds no request
  for longer than billing itself could.

## Consequences
- With the security on, the gateway needs `THINKLAB_TOKEN_URL` and `THINKLAB_CLIENT_SECRET`, and the issuer has to know the client
  `thinklab-platform-gateway-service`. Without them it behaves as before: nothing recorded, no plan enforced, a warning for each.
- Negative: the one service that is open to the network now holds a secret that acts for any organisation. Before, it only verified tokens.
