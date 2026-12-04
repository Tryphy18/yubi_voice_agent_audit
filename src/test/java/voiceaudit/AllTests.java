package voiceaudit;

public final class AllTests {
    public static void main(String[] args) {
        RuleTests.register();
        InvariantTests.register();
        int pass = 0, fail = 0;
        for (T.Case c : T.CASES) {
            try { c.body().run(); pass++; System.out.println("ok    " + c.name()); }
            catch (Throwable e) { fail++; System.out.println("FAIL  " + c.name() + "  -> " + e); }
        }
        System.out.printf("%n%d passed, %d failed%n", pass, fail);
        System.exit(fail == 0 ? 0 : 1);
    }
}
