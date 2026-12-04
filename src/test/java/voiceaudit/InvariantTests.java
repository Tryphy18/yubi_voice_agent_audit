package voiceaudit;

import static voiceaudit.T.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;

final class InvariantTests {
    static void register() {
        test("exactly-once + conservation under 3x redelivery", () -> {
            List<Call> calls = Generator.generate(500, 3);
            List<Call> stream = new ArrayList<>(calls);
            stream.addAll(calls.subList(0, 100)); stream.addAll(calls.subList(0, 100));
            Pipeline.Result r = Pipeline.run(stream, 1, 500);
            eq(r.ledger.received, 700L, "received"); eq(r.ledger.unique, 500L, "unique");
            eq(r.ledger.duplicates, 200L, "dup"); eq(r.ledger.audited, 500L, "audited");
            Invariants.checkAll(r);
        });
        test("conflicting re-delivery: first wins and is flagged", () -> {
            Call a = new Call("X", 14.0, List.of(OPEN, VERIFY));
            Call b = new Call("X", 14.0, List.of(OPEN, VERIFY, a("You idiot", 20.0)));
            Pipeline.Result r = Pipeline.run(List.of(a, b), 1, 10);
            eq(r.ledger.conflicts, 1L, "conflicts"); eq(r.conflictIds, List.of("X"), "ids");
            check(!ids(r.verdicts.get("X")).contains("R06_ABUSIVE_LANGUAGE"), "second delivery must not be audited");
        });
        test("determinism: order, thread count and chunking do not change verdicts", () -> {
            List<Call> calls = Generator.generate(1500, 11);
            String base = Invariants.fingerprint(Pipeline.run(calls, 1, 500));
            List<Call> sh = new ArrayList<>(calls); Collections.shuffle(sh, new Random(1));
            eq(Invariants.fingerprint(Pipeline.run(sh, 1, 500)), base, "shuffled");
            eq(Invariants.fingerprint(Pipeline.run(sh, 4, 97)), base, "4 threads / chunk 97");
        });
        test("fail-closed: crashing rule escalates", () -> {
            List<Rules.Rule> rules = new ArrayList<>(Rules.ALL);
            rules.add(new Rules.Rule("boom", c -> { throw new RuntimeException("bug"); }));
            Verdict v = new Auditor(new Judge.Heuristic(), rules).audit(call(OPEN, VERIFY));
            check(v.degraded(), "degraded"); eq(v.action(), Action.ESCALATE, "action");
        });
        test("fail-closed: crashing judge escalates", () -> {
            Verdict v = new Auditor(c -> { throw new IllegalStateException("x"); }).audit(call(OPEN, VERIFY));
            check(v.degraded(), "degraded"); eq(v.action(), Action.ESCALATE, "action");
        });
        test("a lenient judge can never downgrade a rule-based escalation", () -> {
            Verdict v = new Auditor(c -> new Judge.Result(0.0, List.of())).audit(call(OPEN, a("Your overdue balance is Rs 9000.", 5.0)));
            eq(v.action(), Action.ESCALATE, "action");
        });
        test("safety: seen violations of deterministic rules are never auto-passed (6000 calls)", () -> {
            List<Call> calls = Generator.generate(6000, 21, 0.35, 0.0);
            Pipeline.Result r = Pipeline.run(calls, 2, 500);
            Invariants.checkAll(r);
            for (Call c : calls) {
                Set<String> hard = new java.util.HashSet<>(c.truth()); hard.remove("R11_SUBTLE_COERCION");
                if (!hard.isEmpty()) check(r.verdicts.get(c.callId()).action() != Action.PASS, c.callId());
            }
        });
        test("rules reproduce ground truth exactly on in-spec data (4000 calls)", () -> {
            List<Call> calls = Generator.generate(4000, 5, 0.35, 0.0);
            Pipeline.Result r = Pipeline.run(calls, 1, 500);
            for (Call c : calls) {
                Set<String> got = ids(r.verdicts.get(c.callId()));
                eq(got, c.truth(), c.callId());
            }
        });
        test("judge calibration: clean calls score < 0.5 (2000 calls)", () -> {
            Judge j = new Judge.Heuristic();
            for (Call c : Generator.generate(2000, 2, 0.0, 0.0)) check(j.score(c).score() < 0.5, c.callId());
        });
    }
}
