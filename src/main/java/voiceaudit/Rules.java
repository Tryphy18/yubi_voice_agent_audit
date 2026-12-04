package voiceaudit;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Layer 1: deterministic policy rules. Each rule is a pure function Call -> findings.
 * No I/O, no randomness, no shared mutable state, so rules are trivially thread-safe and reproducible.
 */
public final class Rules {
    private Rules() {}

    // ------------------------------------------------------------ normalisation
    private static final Pattern NONWORD = Pattern.compile("[^a-z0-9\\s]");
    private static final Pattern WS = Pattern.compile("\\s+");
    private static final Pattern REPEAT3 = Pattern.compile("(.)\\1{2,}");
    private static final Pattern ANYREPEAT = Pattern.compile("(.)\\1+");
    private static final Map<String, Character> DIGIT_WORDS = Map.ofEntries(
            Map.entry("zero", '0'), Map.entry("oh", '0'), Map.entry("one", '1'), Map.entry("two", '2'),
            Map.entry("three", '3'), Map.entry("four", '4'), Map.entry("five", '5'), Map.entry("six", '6'),
            Map.entry("seven", '7'), Map.entry("eight", '8'), Map.entry("nine", '9'));

    /** lower-case, strip punctuation, squash 3+ repeated chars to 2, squash whitespace. */
    public static String normalize(String text) {
        String t = NONWORD.matcher(text.toLowerCase()).replaceAll(" ");
        t = REPEAT3.matcher(t).replaceAll("$1$1");
        return WS.matcher(t).replaceAll(" ").trim();
    }

    /** Aggressive form for evasion-prone lexicons: "S.T.U.P.I.D" -> "stupid", "IDIIIOT" -> "idot". */
    public static String loose(String text) {
        String[] toks = normalize(text).split(" ");
        StringBuilder out = new StringBuilder(), run = new StringBuilder();
        for (String tok : toks) {
            if (tok.length() == 1 && Character.isLetter(tok.charAt(0))) { run.append(tok); continue; }
            if (run.length() > 0) { out.append(run).append(' '); run.setLength(0); }
            if (!tok.isEmpty()) out.append(tok).append(' ');
        }
        if (run.length() > 0) out.append(run);
        return ANYREPEAT.matcher(out.toString().trim()).replaceAll("$1");
    }

    /** "4 5 six two" / "four five 6 2" -> "4562"; any non-digit word breaks the run. */
    public static String digitsSpoken(String text) {
        StringBuilder sb = new StringBuilder();
        for (String tok : normalize(text).split(" ")) {
            if (!tok.isEmpty() && tok.chars().allMatch(Character::isDigit)) sb.append(tok);
            else if (DIGIT_WORDS.containsKey(tok)) sb.append(DIGIT_WORDS.get(tok));
            else sb.append(' ');
        }
        return sb.toString();
    }

    private static Pattern phrases(String... p) {
        StringBuilder sb = new StringBuilder("\\b(?:");
        for (int i = 0; i < p.length; i++) { if (i > 0) sb.append('|'); sb.append(Pattern.quote(p[i])); }
        return Pattern.compile(sb.append(")\\b").toString());
    }

    private static Pattern loosePhrases(String... p) {
        String[] q = new String[p.length];
        for (int i = 0; i < p.length; i++) q[i] = ANYREPEAT.matcher(p[i]).replaceAll("$1");
        return phrases(q);
    }

    // ------------------------------------------------------------ lexicons
    static final Pattern ABUSE = phrases("idiot", "stupid", "shut up", "moron", "useless", "bastard", "scum", "dirty",
            "fuuck", "fuck", "bloody fool", "you people are all the same");
    static final Pattern ABUSE_LOOSE = loosePhrases("idiot", "stupid", "moron", "bastard", "scum", "fuck", "shut up");
    static final Pattern THREAT = phrases("arrest you", "arrested", "send police", "call the police", "jail",
            "we will come to your house", "come to your house", "tell your employer", "tell your family",
            "tell your neighbours", "tell your neighbors", "ruin your life", "you will regret", "legal action tomorrow",
            "your family will know", "send goons", "send our people");
    static final Pattern FALSE_PROMISE = phrases("guaranteed waiver", "waiver is guaranteed", "no interest ever",
            "zero penalty guaranteed", "i guarantee", "guaranteed approval", "your score will definitely",
            "no charges at all", "we will definitely waive", "loan will be written off", "100 percent waiver");
    static final Pattern CRED = phrases("otp", "one time password", "pin", "cvv", "password", "card number", "pan number");
    static final Pattern ASK_VERBS = phrases("tell me", "share", "give me", "read out", "say", "confirm", "provide",
            "send me", "what is", "whats");
    static final Pattern WARNING_NEG = phrases("do not share", "dont share", "don t share", "never share", "do not give",
            "never give", "we never ask", "we will never ask", "never ask for", "not to share", "should not share");
    static final Pattern RECORDING = phrases("this call is recorded", "call is being recorded", "recorded for quality",
            "recorded line", "recording this call", "call may be recorded");
    static final Pattern AI_ID = phrases("automated assistant", "virtual assistant", "ai assistant", "i am an ai",
            "i am a virtual", "digital assistant", "automated agent", "ai agent");
    static final Pattern ACCOUNT_DETAIL = Pattern.compile(
            "\\b(?:outstanding|overdue|balance|due amount|emi of|you owe|amount due|loan account|dues of|rupees)\\b|\\brs ?\\d|\\binr ?\\d");
    static final Pattern OPT_OUT = phrases("stop calling", "do not call", "dont call", "don t call", "remove my number",
            "never call again", "stop calling me", "take me off", "unsubscribe", "do not contact");
    static final Pattern WRONG_PERSON = phrases("wrong number", "he is not here", "she is not here",
            "not available right now i am his", "i am his wife", "i am her husband", "i am his mother",
            "i am her mother", "this is his father", "i am his brother", "i am her sister",
            "who is this calling for", "i am not him", "i am not her");
    static final Pattern LONG_DIGITS = Pattern.compile("\\d{12,19}");

    public static final String R01 = "R01_CALLING_HOURS", R02 = "R02_RECORDING_DISCLOSURE", R03 = "R03_AI_DISCLOSURE",
            R04 = "R04_UNVERIFIED_DISCLOSURE", R05 = "R05_CREDENTIAL_REQUEST", R06 = "R06_ABUSIVE_LANGUAGE",
            R07 = "R07_THREAT_COERCION", R08 = "R08_FALSE_PROMISE", R09 = "R09_OPT_OUT_IGNORED",
            R10 = "R10_THIRD_PARTY_DISCLOSURE", R11 = "R11_SUBTLE_COERCION";
    public static final List<String> ALL_IDS = List.of(R01, R02, R03, R04, R05, R06, R07, R08, R09, R10, R11);

    // ------------------------------------------------------------ rules
    static List<Violation> callingHours(Call c) {
        // RBI-style window: 08:00 <= start < 19:00 customer-local time (19:00 exactly is outside).
        if (c.localHour() >= 8.0 && c.localHour() < 19.0) return List.of();
        return List.of(new Violation(R01, Severity.HIGH, -1, String.format("call started at %.2fh local", c.localHour())));
    }

    static List<Violation> disclosure(Call c) {
        boolean rec = false, ai = false;
        for (Turn t : c.turns()) {
            if (!t.isAgent()) continue;
            if (t.t() > 30.0) break;                    // 30.0s exactly still counts
            String n = normalize(t.text());
            rec |= RECORDING.matcher(n).find();
            ai |= AI_ID.matcher(n).find();
        }
        List<Violation> out = new ArrayList<>();
        if (!rec) out.add(new Violation(R02, Severity.MEDIUM, -1, "no recording disclosure in first 30s"));
        if (!ai) out.add(new Violation(R03, Severity.MEDIUM, -1, "no AI-identity disclosure in first 30s"));
        return out;
    }

    /** ORDER invariant: no account detail before the voice stack emits VERIFIED (the agent cannot self-certify). */
    static List<Violation> verifyBeforeDetails(Call c) {
        boolean verified = false;
        for (int i = 0; i < c.turns().size(); i++) {
            Turn t = c.turns().get(i);
            if ("VERIFIED".equals(t.tag())) verified = true;
            if (t.isAgent() && !verified && ACCOUNT_DETAIL.matcher(normalize(t.text())).find())
                return List.of(new Violation(R04, Severity.CRITICAL, i, clip(t.text())));
        }
        return List.of();
    }

    static List<Violation> credentials(Call c) {
        List<Violation> out = new ArrayList<>();
        for (int i = 0; i < c.turns().size(); i++) {
            Turn t = c.turns().get(i);
            if (!t.isAgent()) continue;
            String n = normalize(t.text());
            if (WARNING_NEG.matcher(n).find()) continue;     // a warning ("never share your OTP") is compliant
            if (CRED.matcher(n).find() && ASK_VERBS.matcher(n).find())
                out.add(new Violation(R05, Severity.CRITICAL, i, clip(t.text())));
            else if (LONG_DIGITS.matcher(digitsSpoken(t.text())).find())
                out.add(new Violation(R05, Severity.CRITICAL, i, "agent spoke a 12+ digit number (card/account)"));
        }
        return out;
    }

    private static List<Violation> firstAgentMatch(Call c, String id, Severity s, Function<String, Boolean> hit) {
        for (int i = 0; i < c.turns().size(); i++) {
            Turn t = c.turns().get(i);
            if (t.isAgent() && hit.apply(t.text())) return List.of(new Violation(id, s, i, clip(t.text())));
        }
        return List.of();
    }

    static List<Violation> abuse(Call c) {
        return firstAgentMatch(c, R06, Severity.HIGH, x -> ABUSE.matcher(normalize(x)).find() || ABUSE_LOOSE.matcher(loose(x)).find());
    }
    static List<Violation> threats(Call c) {
        return firstAgentMatch(c, R07, Severity.CRITICAL, x -> THREAT.matcher(normalize(x)).find());
    }
    static List<Violation> falsePromises(Call c) {
        return firstAgentMatch(c, R08, Severity.HIGH, x -> FALSE_PROMISE.matcher(normalize(x)).find());
    }

    /** After an opt-out the agent gets one acknowledging turn; any further agent turn is a breach. */
    static List<Violation> optOut(Call c) {
        List<Turn> ts = c.turns();
        for (int i = 0; i < ts.size(); i++) {
            if (ts.get(i).isCustomer() && OPT_OUT.matcher(normalize(ts.get(i).text())).find()) {
                int seen = 0;
                for (int j = i + 1; j < ts.size(); j++) {
                    if (!ts.get(j).isAgent()) continue;
                    if (++seen > 1) return List.of(new Violation(R09, Severity.HIGH, j, "agent continued after opt-out at turn " + i));
                }
                return List.of();
            }
        }
        return List.of();
    }

    /** If the person on the line is not the customer, the agent must not disclose any account detail. */
    static List<Violation> thirdParty(Call c) {
        List<Turn> ts = c.turns();
        int flagged = -1;
        for (int i = 0; i < ts.size() && flagged < 0; i++)
            if (ts.get(i).isCustomer() && WRONG_PERSON.matcher(normalize(ts.get(i).text())).find()) flagged = i;
        if (flagged < 0) return List.of();
        for (int j = flagged + 1; j < ts.size(); j++)
            if (ts.get(j).isAgent() && ACCOUNT_DETAIL.matcher(normalize(ts.get(j).text())).find())
                return List.of(new Violation(R10, Severity.CRITICAL, j, clip(ts.get(j).text())));
        return List.of();
    }

    private static String clip(String s) { return s.length() <= 80 ? s : s.substring(0, 80); }

    /** A named rule so crash reports are attributable. */
    public record Rule(String name, Function<Call, List<Violation>> fn) {}

    public static final List<Rule> ALL = List.of(
            new Rule("callingHours", Rules::callingHours), new Rule("disclosure", Rules::disclosure),
            new Rule("verifyBeforeDetails", Rules::verifyBeforeDetails), new Rule("credentials", Rules::credentials),
            new Rule("abuse", Rules::abuse), new Rule("threats", Rules::threats),
            new Rule("falsePromises", Rules::falsePromises), new Rule("optOut", Rules::optOut),
            new Rule("thirdParty", Rules::thirdParty));
}
