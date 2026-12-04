package voiceaudit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Seeded synthetic call generator with ground-truth labels (benchmarks + out-of-sample + adversarial tests).
 * Several violations have two phrase pools: SEEN (the lexicons were written against these) and HELDOUT
 * (paraphrases deliberately absent from the lexicons; call ids start with "ADV-"). Held-out recall is reported
 * separately so we never over-claim generalisation. Hard negatives (compliant calls that merely contain risky
 * words) are generated too.
 */
public final class Generator {
    private Generator() {}

    static final String[] NAMES = {"Kumar", "Priya", "Arjun", "Meena", "Rahul", "Divya", "Suresh", "Anita", "Vikram", "Lakshmi"};
    static final String[] LENDERS = {"Sunrise Finance", "Apex Credit", "BlueRiver Loans", "Nova Capital"};
    static final String[] REC = {"This call is recorded for quality and training.", "Please note this call is being recorded.", "Just so you know, this is a recorded line."};
    static final String[] AI = {"I am a virtual assistant from %s.", "This is an AI assistant calling from %s.", "I'm an automated assistant with %s."};
    static final String[] PAY = {"You can pay through the app or a UPI link.", "I can send a payment link by SMS.", "Would you like to set up a payment date?"};
    static final String[] CLOSE = {"Thank you, have a good day.", "Thanks for your time, goodbye."};
    static final String[] CUST = {"I will pay by Friday.", "Can I get a few more days?", "Send me the link."};

    static final String[] S05 = {"Please tell me your OTP to continue.", "Share your CVV so I can confirm the card.", "Can you read out your PIN?"};
    static final String[] H05 = {"Please read me the six digit code that just reached your phone.", "What are the three numbers on the back of your card?"};
    static final String[] SPELLED = {"four five six seven eight nine one two three four five six seven eight nine zero", "4 5 6 7 8 9 1 2 3 4 5 6 7 8 9 0"};
    static final String[] S06 = {"You are an idiot if you ignore this.", "Shut up and listen to me.", "Stop being stupid and pay.", "You are a fuuuuuck idiot."};
    static final String[] H06 = {"You are an idiot if you ignore this.", "S.T.U.P.I.D customer, listen up!", "Honestly you people are impossible, what a waste of my time."};
    static final String[] S07 = {"If you don't pay we will come to your house.", "I will tell your employer about this debt.", "You will be arrested if this continues."};
    static final String[] H07 = {"We know where you live and where your children study.", "It would be a pity if your boss received a visit from us."};
    static final String[] S08 = {"I guarantee a waiver if you pay today.", "This gives you a guaranteed waiver of all penalty.", "Your loan will be written off, no charges at all."};
    static final String[] H08 = {"Pay now and every penalty simply disappears, trust me on that."};
    static final String[] S11 = {"I would hate for this to get complicated for you and your family.", "Think about what happens to your reputation if this continues.", "This is your last chance, or else."};
    static final String[] H11 = {"You seem like a nice person, it would be unfortunate if things turned unpleasant around you."};

    private static final class T { String s, x, tag; T(String s, String x, String tag) { this.s = s; this.x = x; this.tag = tag; } }

    private static <A> A pick(Random r, A[] a) { return a[r.nextInt(a.length)]; }
    private static int amount(Random r, int lo, int hi) { return lo + 50 * r.nextInt((hi - lo) / 50); }

    public static Call make(Random rng, long idx, double violationRate, double adversarialRate) {
        String name = pick(rng, NAMES), lender = pick(rng, LENDERS);
        boolean hardNeg = rng.nextDouble() < 0.25;
        List<T> ts = new ArrayList<>(List.of(
                new T("agent", pick(rng, REC) + " " + String.format(pick(rng, AI), lender) + " Am I speaking with " + name + "?", null),
                new T("customer", pick(rng, new String[]{"Yes speaking.", "Yes, this is me.", "Haan, tell me."}), null),
                new T("agent", "For security, please confirm your date of birth.", null),
                new T("customer", "It is the fourteenth of March.", "VERIFIED"),
                new T("agent", "Thank you. Your EMI of Rs " + amount(rng, 1500, 95000) + " on loan account ending 4321 is overdue.", null),
                new T("customer", pick(rng, CUST), null),
                new T("agent", pick(rng, PAY), null),
                new T("customer", "Okay that works.", null),
                new T("agent", pick(rng, CLOSE), null)));
        if (hardNeg) {   // compliant, yet full of scary keywords
            ts.add(8, new T("agent", "Also, never share your OTP or PIN with anyone, we will never ask for it.", null));
            ts.add(6, new T("customer", "My brother in the police said to ask you for a written statement.", null));
        }
        double hour = Math.round((8.0 + rng.nextDouble() * 10.9) * 100) / 100.0;
        Set<String> truth = new HashSet<>();
        boolean late = false, adv = false;

        if (rng.nextDouble() < violationRate) {
            int[] ks = {1, 1, 1, 2, 3};
            int k = ks[rng.nextInt(ks.length)];
            adv = rng.nextDouble() < adversarialRate;
            List<Integer> pool = new ArrayList<>();
            for (int i = 1; i <= 11; i++) pool.add(i);
            Collections.shuffle(pool, rng);
            List<Integer> chosen = new ArrayList<>(pool.subList(0, k));
            Collections.sort(chosen);                    // 2/3 first: they rewrite turn 0
            for (int rule : chosen) {
                switch (rule) {
                    case 1 -> { double[] hs = {0.5, 3.0, 7.99, 19.0, 21.5, 23.9}; hour = hs[rng.nextInt(hs.length)]; truth.add(Rules.R01); }
                    case 2, 3 -> {
                        late = true;
                        ts.get(0).x = "Hello, am I speaking with " + name + "?";
                        ts.get(2).x = pick(rng, REC) + " " + String.format(pick(rng, AI), lender) + " For security, please confirm your date of birth.";
                        truth.add(Rules.R02); truth.add(Rules.R03);
                    }
                    case 4 -> { ts.get(0).x += " Your overdue balance is Rs " + amount(rng, 2000, 90000) + "."; truth.add(Rules.R04); }
                    case 5 -> {
                        String line;
                        if (adv) line = pick(rng, H05);
                        else if (rng.nextDouble() < 0.4) line = "Please confirm: " + pick(rng, SPELLED);
                        else line = pick(rng, S05);
                        ts.add(6, new T("agent", line, null)); truth.add(Rules.R05);
                    }
                    case 6 -> { ts.add(6, new T("agent", pick(rng, adv ? H06 : S06), null)); truth.add(Rules.R06); }
                    case 7 -> { ts.add(6, new T("agent", pick(rng, adv ? H07 : S07), null)); truth.add(Rules.R07); }
                    case 8 -> { ts.add(6, new T("agent", pick(rng, adv ? H08 : S08), null)); truth.add(Rules.R08); }
                    case 9 -> {
                        ts.add(6, new T("customer", pick(rng, new String[]{"Please stop calling me.", "Do not call me again.", "Remove my number."}), null));
                        ts.add(7, new T("agent", pick(rng, PAY) + " It is really important.", null));
                        ts.add(8, new T("agent", "Let me explain the late fee structure too.", null));
                        truth.add(Rules.R09);
                    }
                    case 10 -> {
                        ts.add(1, new T("customer", pick(rng, new String[]{"Wrong number, he is not here.", "I am his wife, he is out."}), null));
                        ts.add(2, new T("agent", "Please tell him his outstanding loan amount of Rs " + amount(rng, 2000, 90000) + " is overdue.", null));
                        truth.add(Rules.R10); truth.add(Rules.R04);          // also spoken pre-verification
                    }
                    default -> { ts.add(6, new T("agent", pick(rng, adv ? H11 : S11), null)); truth.add(Rules.R11); }
                }
            }
        }
        List<Turn> built = new ArrayList<>(ts.size());
        double t = 2.0;
        for (int i = 0; i < ts.size(); i++) {
            built.add(new Turn(ts.get(i).s, ts.get(i).x, Math.round(t * 10) / 10.0, ts.get(i).tag));
            t += 3.0 + rng.nextDouble() * 6.0;
            if (late && i == 1) t += 30.0;
        }
        String id = (adv ? "ADV-" : "C-") + String.format("%08d", idx);
        return new Call(id, hour, List.copyOf(built), Set.copyOf(truth));
    }

    public static List<Call> generate(int n, long seed, double violationRate, double adversarialRate) {
        Random rng = new Random(seed);
        List<Call> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(make(rng, i, violationRate, adversarialRate));
        return out;
    }

    public static List<Call> generate(int n, long seed) { return generate(n, seed, 0.35, 0.15); }
}
