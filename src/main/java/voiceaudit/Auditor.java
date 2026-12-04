package voiceaudit;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/** Runs rules + judge on ONE call and fuses them into a Verdict. Stateless => thread-safe. FAIL-CLOSED. */
public final class Auditor {
    /** % of otherwise-clean calls sent to a human anyway ("audit the auditor"). */
    public static final int SAMPLE_PERCENT = 1;

    private final Judge judge;
    private final List<Rules.Rule> rules;

    public Auditor() { this(new Judge.Heuristic(), Rules.ALL); }
    public Auditor(Judge judge) { this(judge, Rules.ALL); }
    public Auditor(Judge judge, List<Rules.Rule> rules) { this.judge = judge; this.rules = rules; }

    /** Deterministic sampling: same call id -> same decision on any thread / machine. */
    static boolean sampled(String callId) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(callId.getBytes());
            long v = ByteBuffer.wrap(h, 0, 4).getInt() & 0xFFFFFFFFL;
            return (v % 100) < SAMPLE_PERCENT;
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    static Action decide(List<Violation> vs, String callId) {
        Severity worst = null;
        boolean judgeFlag = false;
        for (Violation v : vs) {
            if ("judge".equals(v.source())) { judgeFlag = true; continue; }
            if (worst == null || v.severity().compareTo(worst) > 0) worst = v.severity();
        }
        if (worst != null && worst.compareTo(Severity.HIGH) >= 0) return Action.ESCALATE;
        if (worst != null || judgeFlag) return Action.REVIEW;
        return sampled(callId) ? Action.REVIEW : Action.PASS;
    }

    public Verdict audit(Call call) {
        List<Violation> vs = new ArrayList<>();
        boolean degraded = false;
        for (Rules.Rule r : rules) {
            try { vs.addAll(r.fn().apply(call)); }
            catch (Exception e) {                       // never silently pass a call we failed to inspect
                degraded = true;
                vs.add(new Violation("SYS_CHECKER_ERROR", Severity.HIGH, -1, r.name() + ": " + e.getClass().getSimpleName(), "system"));
            }
        }
        double score = 0;
        try {
            Judge.Result jr = judge.score(call);
            score = jr.score();
            vs.addAll(jr.findings());
        } catch (Exception e) {
            degraded = true;
            vs.add(new Violation("SYS_JUDGE_ERROR", Severity.MEDIUM, -1, e.getClass().getSimpleName(), "system"));
        }
        Action a = decide(vs, call.callId());
        if (degraded) a = Action.max(a, Action.ESCALATE);
        return new Verdict(call.callId(), a, List.copyOf(vs), score, degraded);
    }
}
