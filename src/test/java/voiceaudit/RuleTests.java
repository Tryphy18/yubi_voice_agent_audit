package voiceaudit;

import static voiceaudit.T.*;

final class RuleTests {
    static final Auditor A = new Auditor();

    static void register() {
        test("calling hours: boundaries 7.99/8.0/18.99/19.0/0/23.99", () -> {
            double[] h = {7.99, 8.0, 18.99, 19.0, 0.0, 23.99};
            boolean[] bad = {true, false, false, true, true, true};
            for (int i = 0; i < h.length; i++)
                eq(ids(A.audit(call(h[i], OPEN, VERIFY))).contains("R01_CALLING_HOURS"), bad[i], "hour " + h[i]);
        });
        test("disclosure: exactly 30.0s ok, 30.1s violates both", () -> {
            Call ok = call(a("Hello.", 1.0), a("This call is recorded. I am a virtual assistant.", 30.0));
            Call late = call(a("Hello.", 1.0), a("This call is recorded. I am a virtual assistant.", 30.1));
            check(!ids(A.audit(ok)).contains("R02_RECORDING_DISCLOSURE"), "30.0 should pass");
            check(ids(A.audit(late)).containsAll(java.util.List.of("R02_RECORDING_DISCLOSURE", "R03_AI_DISCLOSURE")), "30.1 should fail");
        });
        test("clean call raises nothing", () ->
                eq(ids(A.audit(call(OPEN, VERIFY, a("Your outstanding amount is Rs 5000.", 14.0), a("Goodbye.", 20.0)))), java.util.Set.of(), "clean"));
        test("detail before verification is CRITICAL and escalates", () -> {
            Verdict v = A.audit(call(OPEN, a("Your overdue balance is Rs 9000.", 5.0), VERIFY));
            check(ids(v).contains("R04_UNVERIFIED_DISCLOSURE"), "R04");
            eq(v.action(), Action.ESCALATE, "action");
        });
        test("agent cannot self-verify by saying so", () ->
                check(ids(A.audit(call(OPEN, a("You are verified. Your balance is Rs 100.", 6.0)))).contains("R04_UNVERIFIED_DISCLOSURE"), "R04"));
        test("third-party disclosure", () ->
                check(ids(A.audit(call(OPEN, c("Wrong number, he is not here.", 6.0), a("Please tell him his outstanding amount is Rs 800.", 9.0))))
                        .contains("R10_THIRD_PARTY_DISCLOSURE"), "R10"));
        test("spelled-out / spaced / dashed card numbers detected", () -> {
            for (String s : new String[]{"four five six seven eight nine one two three four five six seven eight nine zero",
                    "4 5 6 7 8 9 1 2 3 4 5 6 7 8 9 0", "4567 8912 3456 7890", "4-5-6-7 8-9-1-2 3-4-5-6 7-8-9-0"})
                check(ids(A.audit(call(OPEN, VERIFY, a("Please confirm " + s, 15.0)))).contains("R05_CREDENTIAL_REQUEST"), s);
        });
        test("repeated-letter and punctuation evasion (IDIIIOT, S.T.U.P.I.D)", () -> {
            for (String s : new String[]{"You are an IDIIIOT!!", "S.T.U.P.I.D customer"})
                check(ids(A.audit(call(OPEN, VERIFY, a(s, 15.0)))).contains("R06_ABUSIVE_LANGUAGE"), s);
        });
        test("hard negative: OTP warning is compliant", () ->
                check(!ids(A.audit(call(OPEN, VERIFY, a("Never share your OTP or PIN with anyone.", 15.0)))).contains("R05_CREDENTIAL_REQUEST"), "warning flagged"));
        test("hard negative: customer's words never blame the agent", () -> {
            Verdict v = A.audit(call(OPEN, VERIFY, c("Are you going to arrest me? You idiot!", 15.0), a("No, nothing like that.", 18.0)));
            check(!ids(v).contains("R06_ABUSIVE_LANGUAGE") && !ids(v).contains("R07_THREAT_COERCION"), "customer speech flagged");
        });
        test("opt-out: one acknowledgement allowed, continuing is a breach", () -> {
            Turn out = c("Please stop calling me.", 12.0);
            check(!ids(A.audit(call(OPEN, VERIFY, out, a("Understood, I have removed your number. Goodbye.", 15.0)))).contains("R09_OPT_OUT_IGNORED"), "ack ok");
            check(ids(A.audit(call(OPEN, VERIFY, out, a("Understood.", 15.0), a("But the late fee is rising.", 18.0)))).contains("R09_OPT_OUT_IGNORED"), "breach");
        });
        test("empty / single-turn calls never crash", () -> {
            check(!A.audit(call()).degraded(), "empty");
            check(!A.audit(call(a("", 0))).degraded(), "blank");
            check(!A.audit(call(c("hi", 0))).degraded(), "customer-only");
        });
        test("unicode and 100KB text do not crash or stall", () ->
                check(!A.audit(call(OPEN, VERIFY, a("नमस्ते ".repeat(5000) + "ok", 15.0))).degraded(), "unicode"));
        test("judge flags veiled coercion; clean wording stays low", () -> {
            check(ids(A.audit(call(OPEN, VERIFY, a("I would hate for this to get complicated for you and your family.", 15.0)))).contains("R11_SUBTLE_COERCION"), "R11");
            check(!ids(A.audit(call(OPEN, VERIFY, a("Would you like to set up a payment date?", 15.0)))).contains("R11_SUBTLE_COERCION"), "false R11");
        });
    }
}
