package voiceaudit;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** Immutable call record. {@code truth} is ground truth for synthetic data only; the auditor never reads it. */
public record Call(String callId, double localHour, List<Turn> turns, Set<String> truth) {
    public Call(String callId, double localHour, List<Turn> turns) { this(callId, localHour, turns, Set.of()); }

    /** Content hash used to detect conflicting re-deliveries of the same call id. */
    public String contentHash() {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update((callId + "|" + localHour).getBytes());
            for (Turn t : turns) md.update(("|" + t.speaker() + "|" + t.t() + "|" + t.tag() + "|" + t.text()).getBytes());
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
