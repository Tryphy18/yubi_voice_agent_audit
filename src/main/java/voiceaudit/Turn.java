package voiceaudit;

/** One utterance. {@code tag} carries events emitted by the voice stack (e.g. "VERIFIED"), never by the agent's words. */
public record Turn(String speaker, String text, double t, String tag) {
    public boolean isAgent() { return "agent".equals(speaker); }
    public boolean isCustomer() { return "customer".equals(speaker); }
}
