package voiceaudit;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Scores the auditor against synthetic ground truth. Never used inside the auditor itself. */
public final class Metrics {
    private Metrics() {}

    public record RuleScore(int tp, int fp, int fn) {
        public double precision() { return tp + fp == 0 ? 1.0 : (double) tp / (tp + fp); }
        public double recall() { return tp + fn == 0 ? 1.0 : (double) tp / (tp + fn); }
    }

    public record Safety(int violating, int autoPassed, int clean, int cleanFlagged) {
        public double catchRate() { return violating == 0 ? 1.0 : 1.0 - (double) autoPassed / violating; }
        public double cleanFlagRate() { return clean == 0 ? 0.0 : (double) cleanFlagged / clean; }
    }

    public static Map<String, RuleScore> perRule(Collection<Call> calls, Pipeline.Result res, Predicate<Call> subset) {
        Map<String, int[]> m = new LinkedHashMap<>();
        for (String id : Rules.ALL_IDS) m.put(id, new int[3]);
        for (Call c : calls) {
            if (!subset.test(c)) continue;
            Set<String> pred = new HashSet<>();
            for (Violation v : res.verdicts.get(c.callId()).violations()) pred.add(v.ruleId());
            for (String id : Rules.ALL_IDS) {
                boolean p = pred.contains(id), t = c.truth().contains(id);
                if (p && t) m.get(id)[0]++; else if (p) m.get(id)[1]++; else if (t) m.get(id)[2]++;
            }
        }
        Map<String, RuleScore> out = new LinkedHashMap<>();
        m.forEach((k, a) -> out.put(k, new RuleScore(a[0], a[1], a[2])));
        return out;
    }

    public static Safety safety(Collection<Call> calls, Pipeline.Result res, Predicate<Call> subset) {
        int viol = 0, missed = 0, clean = 0, flagged = 0;
        for (Call c : calls) {
            if (!subset.test(c)) continue;
            Action a = res.verdicts.get(c.callId()).action();
            if (!c.truth().isEmpty()) { viol++; if (a == Action.PASS) missed++; }
            else { clean++; if (a != Action.PASS) flagged++; }
        }
        return new Safety(viol, missed, clean, flagged);
    }
}
