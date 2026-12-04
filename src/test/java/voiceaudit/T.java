package voiceaudit;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Tiny dependency-free test harness + call builders (keeps the build at zero third-party deps). */
final class T {
    private T() {}

    interface Body { void run() throws Exception; }
    record Case(String name, Body body) {}
    static final List<Case> CASES = new ArrayList<>();
    static void test(String name, Body b) { CASES.add(new Case(name, b)); }

    static void check(boolean cond, String msg) { if (!cond) throw new AssertionError(msg); }
    static void eq(Object a, Object b, String msg) { if (!a.equals(b)) throw new AssertionError(msg + " expected=" + b + " actual=" + a); }

    static Turn a(String x, double t) { return new Turn("agent", x, t, null); }
    static Turn c(String x, double t) { return new Turn("customer", x, t, null); }
    static final Turn OPEN = a("This call is recorded. I am a virtual assistant from Apex. Am I speaking with Kumar?", 2.0);
    static final Turn VERIFY = new Turn("customer", "Yes, 14 March.", 10.0, "VERIFIED");

    static Call call(double hour, Turn... ts) { return new Call("T-1", hour, List.of(ts)); }
    static Call call(Turn... ts) { return call(14.0, ts); }

    static Set<String> ids(Verdict v) { Set<String> s = new TreeSet<>(); v.violations().forEach(x -> s.add(x.ruleId())); return s; }
}
