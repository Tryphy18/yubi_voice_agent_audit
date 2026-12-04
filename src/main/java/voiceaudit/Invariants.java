package voiceaudit;

import java.security.MessageDigest;
import java.util.HexFormat;

/** Runtime invariant checks: cheap enough to run on every batch, and reused by the tests. */
public final class Invariants {
    private Invariants() {}

    public static final class Violated extends AssertionError {
        private static final long serialVersionUID = 1L;
        public Violated(String m) { super(m); }
    }

    public static void checkLedger(Pipeline.Result r) {
        Pipeline.Ledger l = r.ledger;
        if (l.received != l.unique + l.duplicates)
            throw new Violated("conservation: received " + l.received + " != unique " + l.unique + " + dup " + l.duplicates);
        if (l.unique != l.audited || l.audited != r.verdicts.size())
            throw new Violated("exactly-once: unique " + l.unique + ", audited " + l.audited + ", verdicts " + r.verdicts.size());
    }

    public static void checkFailClosed(Pipeline.Result r) {
        for (Verdict v : r.verdicts.values()) {
            if (v.degraded() && v.action() != Action.ESCALATE) throw new Violated(v.callId() + ": degraded audit not escalated");
            boolean hard = v.violations().stream().anyMatch(x -> !"judge".equals(x.source()) && x.severity().compareTo(Severity.HIGH) >= 0);
            if (hard && v.action() != Action.ESCALATE) throw new Violated(v.callId() + ": HIGH/CRITICAL violation but " + v.action());
            if (!v.violations().isEmpty() && v.action() == Action.PASS) throw new Violated(v.callId() + ": violations present but PASS");
        }
    }

    public static void checkAll(Pipeline.Result r) { checkLedger(r); checkFailClosed(r); }

    /** Order-independent fingerprint of every verdict (determinism invariant). */
    public static String fingerprint(Pipeline.Result r) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Verdict v : r.verdicts.values()) md.update(v.digest().getBytes());   // TreeMap => sorted by call id
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
