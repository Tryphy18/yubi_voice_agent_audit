package voiceaudit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Ingest -> dedupe -> audit (parallel) -> ledger.
 * Guarantees (enforced by {@link Invariants} and the test-suite):
 *  exactly-once (a call id is audited once however often it is delivered), conservation
 *  (received == unique + duplicates; unique == audited), determinism (independent of thread count,
 *  chunking, arrival order) and fail-closed auditing.
 */
public final class Pipeline {
    private Pipeline() {}

    public static final class Ledger {
        public long received, unique, duplicates, conflicts, audited, degraded;
    }

    public static final class Result {
        /** TreeMap => deterministic iteration order. */
        public final Map<String, Verdict> verdicts = new TreeMap<>();
        public final Ledger ledger = new Ledger();
        public final List<String> conflictIds = new ArrayList<>();
    }

    public static Result run(Iterable<Call> calls, int threads, int chunk) {
        Result res = new Result();
        Map<String, String> seen = new HashMap<>();
        List<Call> batch = new ArrayList<>(chunk);
        ExecutorService pool = threads > 1 ? Executors.newFixedThreadPool(threads) : null;
        List<Future<List<Verdict>>> pending = new ArrayList<>();
        Auditor auditor = new Auditor();                // stateless, shared safely across threads
        try {
            for (Call c : calls) {
                res.ledger.received++;
                String h = c.contentHash();
                String prev = seen.putIfAbsent(c.callId(), h);
                if (prev != null) {                      // exactly-once: never audited twice
                    res.ledger.duplicates++;
                    if (!prev.equals(h)) { res.ledger.conflicts++; res.conflictIds.add(c.callId()); }
                    continue;
                }
                res.ledger.unique++;
                batch.add(c);
                if (batch.size() >= chunk) { submit(batch, auditor, pool, pending, res); batch = new ArrayList<>(chunk); }
            }
            if (!batch.isEmpty()) submit(batch, auditor, pool, pending, res);
            for (Future<List<Verdict>> f : pending) collect(f.get(), res);
        } catch (Exception e) {
            throw new IllegalStateException("pipeline failure", e);
        } finally {
            if (pool != null) pool.shutdown();
        }
        return res;
    }

    private static void submit(List<Call> batch, Auditor a, ExecutorService pool, List<Future<List<Verdict>>> pending, Result res) {
        final List<Call> work = batch;
        if (pool == null) { collect(auditAll(a, work), res); return; }
        pending.add(pool.submit(() -> auditAll(a, work)));
    }

    private static List<Verdict> auditAll(Auditor a, List<Call> work) {
        List<Verdict> out = new ArrayList<>(work.size());
        for (Call c : work) out.add(a.audit(c));
        return out;
    }

    private static void collect(List<Verdict> vs, Result res) {
        for (Verdict v : vs) {
            res.verdicts.put(v.callId(), v);
            res.ledger.audited++;
            if (v.degraded()) res.ledger.degraded++;
        }
    }
}
