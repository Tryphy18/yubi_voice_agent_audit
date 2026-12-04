package voiceaudit;

/** @param source "rule" | "judge" | "system"; @param turnIndex -1 for call-level findings */
public record Violation(String ruleId, Severity severity, int turnIndex, String evidence, String source) {
    public Violation(String ruleId, Severity severity, int turnIndex, String evidence) {
        this(ruleId, severity, turnIndex, evidence, "rule");
    }
}
