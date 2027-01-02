import pro.cyberyon.cocounit.Cocounit;

/** Checks two test classes, then a third one while its save may be pending. */
public class CheckMain {

    public static void main(String[] args) {
        Cocounit cocounit = Cocounit.inst();
        cocounit.isClassAffected("OneTest");
        cocounit.isClassAffected("OtherTest");
        // The stream of Cocounit's warnings: one order.
        System.err.println("TWO CLASSES CHECKED");
        cocounit.beginClassCoverage("SavedTest");
        new FirstRun();
        cocounit.endClassCoverage("SavedTest", false);
        System.err.println("SavedTest affected: " + cocounit.isClassAffected("SavedTest"));
    }
}
