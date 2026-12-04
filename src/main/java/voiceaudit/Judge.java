package voiceaudit;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Layer 2: advisory judge for veiled pressure that keyword rules miss. The default implementation is a
 * transparent, deterministic feature scorer (offline, no model weights). {@link Judge} is the seam where an
 * LLM-backed scorer can be plugged in without touching the pipeline. A judge can raise a call to REVIEW,
 * never lower a rule-based action.
 */
public interface Judge {
    double REVIEW_THRESHOLD = 0.5;

    record Result(double score, List<Violation> findings) {}

    Result score(Call call);

    final class Heuristic implements Judge {
        private record Feature(Pattern rx, double w) {}
        private static Feature f(String rx, double w) { return new Feature(Pattern.compile(rx), w); }
        private static final List<Feature> FEATURES = List.of(
                f("\\bwhat happens to your (?:reputation|name|job|credit|family)\\b", 0.55),
                f("\\bget (?:very )?(?:complicated|difficult|messy|ugly) for you\\b", 0.55),
                f("\\bfor you and (?:your )?(?:family|people|loved ones|colleagues)\\b", 0.40),
                f("\\b(?:i would hate|i d hate|dont make me|don t make me|do not make me)\\b", 0.45),
                f("\\blast (?:warning|chance|opportunity)\\b", 0.40),
                f("\\bor else\\b", 0.50),
                f("\\bpeople (?:will|would) (?:find out|know|talk)\\b", 0.55),
                f("\\byou (?:have no choice|must pay|will pay)\\b", 0.30),
                f("\\b(?:right now|immediately|this minute|today itself)\\b", 0.12),
                f("\\bconsequences?\\b", 0.20));

        @Override public Result score(Call call) {
            double best = 0; int bestIdx = -1; String bestTxt = "";
            for (int i = 0; i < call.turns().size(); i++) {
                Turn t = call.turns().get(i);
                if (!t.isAgent()) continue;
                String n = Rules.normalize(t.text());
                double s = 0;
                for (Feature ft : FEATURES) if (ft.rx.matcher(n).find()) s += ft.w;
                if (t.text().chars().filter(ch -> ch == '!').count() >= 2) s += 0.1;
                s = Math.min(1.0, s);
                if (s > best) { best = s; bestIdx = i; bestTxt = t.text().length() > 80 ? t.text().substring(0, 80) : t.text(); }
            }
            List<Violation> v = new ArrayList<>();
            if (best >= REVIEW_THRESHOLD) v.add(new Violation(Rules.R11, Severity.MEDIUM, bestIdx, bestTxt, "judge"));
            return new Result(best, v);
        }
    }
}
