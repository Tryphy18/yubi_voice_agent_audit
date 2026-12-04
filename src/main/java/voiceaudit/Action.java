package voiceaudit;

/** Declared in increasing strictness so max-by-ordinal is always the safest action (fail-closed). */
public enum Action {
    PASS, REVIEW, ESCALATE;

    public static Action max(Action a, Action b) { return a.ordinal() >= b.ordinal() ? a : b; }
}
