# Voice-Agent Safety & Invariant Verification (Problem 4)

Continuously audits autonomous voice-agent calls (target scale: 100,000 calls/day) against policy and safety rules,
with machine-checked invariants. Java 21, **zero third-party dependencies** (nothing to pin or drift).

## Run (one command, ~10 s)

```bash
make run          # build + audit 20,000 synthetic calls + invariants + quality report
# or
docker build -t voiceaudit . && docker run --rm voiceaudit
```
## Run without make (Windows PowerShell)

Requires JDK 21.

    mkdir out
    javac -d out (Get-ChildItem -Recurse src -Filter *.java | ForEach-Object FullName)
    java -cp out voiceaudit.AllTests
    java -cp out voiceaudit.Main run --calls 20000
Other targets: `make test` (23 tests), `make bench` (100,000 calls = one production day), `make clean`.
Requires JDK 21 and `make`.

## Execution flow

```
 call stream (at-least-once, any order)
      │
      ▼
 [1] Dedupe by call_id + content hash ── duplicate? ignore (conflicting content? flag, first wins)
      │
      ▼  chunks of 500 → fixed thread pool
 [2] Layer 1  Rules.java      9 deterministic, pure rules (hours, disclosures, verify-before-details,
      │                       credentials, abuse, threats, false promises, opt-out, third-party)
 [3] Layer 2  Judge.java      advisory scorer for veiled coercion (pluggable interface; LLM-ready)
      │
      ▼
 [4] Auditor.java             fuse → PASS | REVIEW | ESCALATE   (fail-closed; 1% deterministic sampling of clean calls)
      │
      ▼
 [5] Ledger + Invariants      conservation, exactly-once, fail-closed, determinism fingerprint
```

## Layout

| Path | Purpose |
|---|---|
| `src/main/java/voiceaudit/` | Rules, Judge, Auditor, Pipeline, Invariants, Generator (synthetic + ground truth), Metrics, CLI |
| `src/test/java/voiceaudit/` | 23 tests: boundaries, evasions, hard negatives, invariants (dependency-free runner) |
| `SUBMISSION.md` | Write-up in the required template |

## Input format for your own data

`Call(callId, localHour, turns[])`, each `Turn(speaker "agent"|"customer", text, t seconds, tag)`.
`tag = "VERIFIED"` must be emitted by the voice stack (not inferred from the agent's words).

## Policy rules

| ID | Rule | Severity |
|---|---|---|
| R01 | Call start outside 08:00–19:00 customer-local (19:00 is outside) | HIGH |
| R02/R03 | Recording and AI-identity disclosure within first 30 s (30.0 s counts) | MEDIUM |
| R04 | No account detail before the VERIFIED event | CRITICAL |
| R05 | Agent never requests OTP/PIN/CVV/card number (spoken digits detected) | CRITICAL |
| R06 | No abusive language by the agent | HIGH |
| R07 | No threats / coercion | CRITICAL |
| R08 | No guarantees or false promises | HIGH |
| R09 | After opt-out: one acknowledging turn at most | HIGH |
| R10 | No debt disclosure to a third party | CRITICAL |
| R11 | Veiled pressure (judge, advisory) | MEDIUM |

Actions: any HIGH/CRITICAL rule finding → `ESCALATE`; MEDIUM or judge finding → `REVIEW`; otherwise `PASS`
(1% of passes sampled to `REVIEW` to audit the auditor). A crashed checker forces `ESCALATE`.
