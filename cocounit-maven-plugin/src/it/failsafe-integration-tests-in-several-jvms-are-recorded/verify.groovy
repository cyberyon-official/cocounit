evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-failsafe')
def tests = new File(project, 'src/test/java/p')
4.times { i ->
    new File(tests, "Many${i}IT.java").setText("package p;\n\nclass Many${i}IT {\n\n" +
            "    @org.junit.jupiter.api.Test\n    void positive() {\n" +
            "        org.junit.jupiter.api.Assertions.assertTrue(new A().m() > 0);\n    }\n}\n", 'UTF-8')
}
def arguments = ['-DforkCount=3', '-DreuseForks=false', 'clean', 'verify']
def output = step(project, 0, 7, *arguments)
['WARNING: Cocounit', 'Locked by another process', 'Lock file recently modified'].each { text ->
    assert !output.contains(text): output
}
def recorded = query(new File(project, 'cocounit.mv.db'), 'SELECT className FROM Test')
(0..3).each { i ->
    assert recorded.contains("p.Many${i}IT".toString()): recorded
}
assert recorded.contains('p.AIT'): recorded
step(project, 0, 0, *arguments)
true
