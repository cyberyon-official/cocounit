evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def tests = new File(project, 'application/src/test/java/p')
// A chunk per open and test class would pass 1.5x.
50.times { i ->
    new File(tests, "Many${i}Test.java").setText("package p;\n\nclass Many${i}Test {\n\n" +
            "    @org.junit.jupiter.api.Test\n    void positive() {\n" +
            "        org.junit.jupiter.api.Assertions.assertTrue(Shared.value() > 0);\n    }\n}\n", 'UTF-8')
}
step(project, 0, 53, 'clean', 'test')
3.times {
    step(project, 0, 0, 'clean', 'test')
}

def ratio = sizeOverCompacted(new File(project, 'application/cocounit.mv.db'))
assert ratio <= 1.5
