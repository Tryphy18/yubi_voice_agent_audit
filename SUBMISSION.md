# Problem 4 – AI Voice Agent Safety & Invariant Verification

**Candidate Name:** Tryphaena Janee S
**Institution & Roll Identifier:** College of Engineering Guindy Anna University | 2023103712
**GitHub Repository Link:** https://github.com/Tryphy18/yubi_voice_agent_audit.git
**Target Commit Hash:** 505549f74cd260f98c4a376c82e6ee7e9c6bbf2b

## 1. Problem Definition
A lender's voice agent places ~100,000 calls/day. Humans cannot listen to them all, yet one breach (threat, leaked balance, OTP request, calling at 2 AM) is a regulatory event. I built an auditor that inspects every call, assigns PASS / REVIEW / ESCALATE, and proves, by tests and runtime checks, that it never loses, double-counts or silently passes a call.

## 2. Solution Approach with Use Case
1. Calls (transcript + voice-stack events + local start hour) arrive at-least-once, in any order.
2. Each unique call is audited exactly once by nine deterministic rules and an advisory judge.
3. Output is an action plus evidence (rule, turn index, snippet). ESCALATE → immediate human alert; REVIEW → queue; PASS → archived.
4. Use case: agent says "your overdue balance is Rs 9000" before the VERIFIED event → R04 CRITICAL → ESCALATE with the turn index.

Trade-offs: (a) deterministic rules first: cheap, explainable, exactly testable; the judge only adds REVIEW. (b) VERIFIED is a voice-stack event, so the agent cannot self-certify. (c) Evidence is clipped to 80 chars to limit PII in logs.

## 3. User Interface
CLI report (`make run`): ledger, action counts, throughput, latency percentiles, per-rule precision/recall. Escalated verdicts carry rule id and turn index for reviewers.

## 4. System Architecture & Technical Approach
Pipeline: dedupe (call_id + SHA-256 content hash) → 500-call chunks → thread pool → stateless `Auditor` → `TreeMap` ledger. Rules are pure functions over immutable records: thread-safe without locks.
Normalisation defeats cheap evasion: lower-casing, punctuation stripping, repeat squashing, a "loose" pass for spaced or stretched letters (`S.T.U.P.I.D`, `IDIIIOT`), and spoken-digit folding ("four five 6…" → digits) for 12+ digit card detection. Hard negatives are handled explicitly: an OTP *warning* is compliant; customer speech is never attributed to the agent.
Action = max severity over rule findings (fail-closed ordering PASS < REVIEW < ESCALATE); sampling uses SHA-256 of the call id, so it is reproducible on any worker.

## 5. Invariants, Concurrency & Edge Conditions
Guaranteed and tested:
- **Conservation:** received = unique + duplicates; unique = audited = verdicts.
- **Exactly-once:** triple delivery audits once; conflicting re-delivery is flagged, first wins.
- **Determinism:** one SHA-256 fingerprint across shuffled order, 1 vs 4 threads, different chunk sizes.
- **Fail-closed:** a throwing rule or judge yields ESCALATE, never PASS.
- **Judge monotonicity:** a lenient judge cannot downgrade a rule escalation.
- **No auto-pass:** on in-spec data, no call with a deterministic violation is PASSed (6,000 calls).
Edge cases: 7.99/8.00/18.99/19.00 hours; disclosure at exactly 30.0 s vs 30.1 s; empty and customer-only calls; 100 KB Devanagari text; agent claiming "you are verified"; third-party "wrong number" then disclosure.

## 6. Empirical Benchmarks
Environment: 2 vCPU container, OpenJDK 21, synthetic calls (seeded, 35% violating, 2% duplicate deliveries, shuffled). 100,000 calls:
- Throughput **5,241 calls/s**, 19.1 s (~450M/day capacity; need ≈1.2/s average).
- Latency (1 thread, warm): **p50 0.40 ms, p99 0.67 ms**.
- Deterministic rules R01–R04, R09, R10: precision 1.00, recall 1.00.
- Phrase-based rules R05–R08, R11: precision 1.00, recall 0.84–0.95 overall.
- **Held-out paraphrases** (never in lexicons): violation catch rate **72.3%**, versus 95.8% overall. This is the honest generalisation gap.
- Clean calls sent to review: 1.0% (the deliberate sampling).
Caveat: data is synthetic and text-only; precision 1.00 reflects my generator, not production.

## 7. Trade-Off Analysis & Scalability Limits
- Lexicons are fast and auditable but brittle to paraphrase; the semantic gap (72% held-out) is the main weakness. Remedy: route calls with judge score ≥ threshold or any rule near-miss to an LLM judge via the `Judge` interface, keeping rules as the safety floor.
- At 10× volume CPU is still fine, but the in-memory dedupe set, ingestion and verdict persistence become the bottleneck. Remedy: shard by hash(call_id) over a partitioned log (Kafka) with a TTL dedupe store, preserving exactly-once per partition.
- Rule changes need versioned verdicts so audits are replayable.

## 8. AI Assistance Audit Log
Tools: Claude (Sonnet 5.5) for scaffolding, tests and the Python-to-Java port.
Flawed-output instance 1: Claude's first normaliser squashed 3+ repeated letters to two, so `IDIIIOT` became `idiiot` and escaped the abuse lexicon. My own evasion test failed; diagnosis: squashing is not canonical. Fix: a second "loose" pass collapsing all repeats and joining single-letter runs, applied to both text and lexicon.
Instance 2: the generator labelled a "wife answers, agent discloses" call as only R10, but the disclosure also precedes VERIFIED, so ground truth was wrong and the exact-match test would have flagged a correct auditor. Fix: label both R10 and R04.
Instance 3: the OTP rule flagged "never share your OTP"; fixed with a warning-negation lexicon and a hard-negative test.
