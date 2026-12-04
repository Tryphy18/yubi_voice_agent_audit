package voiceaudit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** CLI: java -cp out voiceaudit.Main run [--calls N] [--seed S] [--threads T] */
public final class Main {
    public static void main(String[] args) {
        int calls = 20000, threads = Math.max(1, Runtime.getRuntime().availableProcessors());
        long seed = 7;
        for (int i = 1; i < args.length; i++) {
            switch (args[i]) {
                case "--calls" -> calls = Integer.parseInt(args[++i]);
                case "--seed" -> seed = Long.parseLong(args[++i]);
                case "--threads" -> threads = Integer.parseInt(args[++i]);
                default -> { System.err.println("unknown arg " + args[i]); System.exit(2); }
            }
        }
        if (args.length == 0 || !args[0].equals("run")) { System.err.println("usage: Main run [--calls N] [--seed S] [--threads T]"); System.exit(2); }
        System.exit(run(calls, seed, threads));
    }

    static int run(int n, long seed, int threads) {
        List<Call> calls = Generator.generate(n, seed);
        // at-least-once delivery noise: 2% duplicate deliveries, shuffled arrival order
        Random rng = new Random(seed + 1);
        List<Call> stream = new ArrayList<>(calls);
        for (int i = 0; i < n / 50; i++) stream.add(calls.get(rng.nextInt(n)));
        Collections.shuffle(stream, rng);

        long t0 = System.nanoTime();
        Pipeline.Result res = Pipeline.run(stream, threads, 500);
        double secs = (System.nanoTime() - t0) / 1e9;
        Invariants.checkAll(res);
        String fp1 = Invariants.fingerprint(res);
        List<Call> rev = new ArrayList<>(stream); Collections.reverse(rev);
        Pipeline.Result res2 = Pipeline.run(rev, 1, 97);               // different order, thread count and chunking
        Invariants.checkAll(res2);
        boolean det = fp1.equals(Invariants.fingerprint(res2));

        Auditor a = new Auditor();
        for (int i = 0; i < Math.min(3000, n); i++) a.audit(calls.get(i));   // JIT warm-up
        int m = Math.min(5000, n);
        double[] lat = new double[m];
        for (int i = 0; i < m; i++) { long s = System.nanoTime(); a.audit(calls.get(i)); lat[i] = (System.nanoTime() - s) / 1e6; }
        java.util.Arrays.sort(lat);

        Pipeline.Ledger L = res.ledger;
        Map<Action, Long> acts = new EnumMap<>(Action.class);
        for (Action x : Action.values()) acts.put(x, res.verdicts.values().stream().filter(v -> v.action() == x).count());
        System.out.printf("== voiceaudit run: %d calls (+%d duplicate deliveries), %d threads ==%n", n, L.duplicates, threads);
        System.out.printf("ledger: received=%d unique=%d duplicates=%d audited=%d degraded=%d%n", L.received, L.unique, L.duplicates, L.audited, L.degraded);
        System.out.println("actions: " + acts);
        System.out.printf("throughput: %,.0f calls/s (%.2fs) ~ %,.0f calls/day capacity%n", L.audited / secs, secs, L.audited / secs * 86400);
        System.out.printf("per-call latency (1 thread, warm): p50=%.3fms p99=%.3fms max=%.3fms%n", lat[m / 2], lat[(int) (m * 0.99)], lat[m - 1]);
        System.out.println("invariants: ledger OK | fail-closed OK | determinism across order+threads+chunking: " + (det ? "OK" : "FAILED"));
        if (!det) return 1;

        System.out.println("\nPer-rule quality (all calls):");
        System.out.printf("  %-28s %6s %7s  tp/fp/fn%n", "rule", "prec", "recall");
        Metrics.perRule(calls, res, c -> true).forEach((id, s) ->
                System.out.printf("  %-28s %6.3f %7.3f  %d/%d/%d%n", id, s.precision(), s.recall(), s.tp(), s.fp(), s.fn()));
        Metrics.Safety all = Metrics.safety(calls, res, c -> true), adv = Metrics.safety(calls, res, c -> c.callId().startsWith("ADV-"));
        System.out.println("\nSafety (violating calls NOT auto-passed):");
        System.out.printf("  all     : catch=%.4f (%d/%d missed)  clean-flag-rate=%.4f (%d/%d)%n", all.catchRate(), all.autoPassed(), all.violating(), all.cleanFlagRate(), all.cleanFlagged(), all.clean());
        System.out.printf("  held-out: catch=%.4f (%d/%d missed)%n", adv.catchRate(), adv.autoPassed(), adv.violating());
        return 0;
    }
}
