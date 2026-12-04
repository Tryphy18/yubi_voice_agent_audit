package voiceaudit;

import java.security.MessageDigest;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;

public record Verdict(String callId, Action action, List<Violation> violations, double judgeScore, boolean degraded) {
    /** Stable hash used by the determinism invariant: independent of worker, thread or arrival order. */
    public String digest() {
        StringBuilder sb = new StringBuilder(callId).append('|').append(action).append('|');
        violations.stream()
                .sorted(Comparator.comparing(Violation::ruleId).thenComparingInt(Violation::turnIndex))
                .forEach(v -> sb.append(v.ruleId()).append(':').append(v.severity()).append(':').append(v.turnIndex()).append(':').append(v.source()).append(';'));
        sb.append(String.format("|%.6f|%b", judgeScore, degraded));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes()));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
