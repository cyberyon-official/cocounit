evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def application = new File(project, 'application')
def tests = new File(application, 'src/test/java/p')
16.times { i ->
    new File(tests, "Many${i}Test.java").setText("package p;\n\nclass Many${i}Test {\n\n" +
            "    @org.junit.jupiter.api.Test\n    void positive() {\n" +
            "        org.junit.jupiter.api.Assertions.assertTrue(Shared.value() > 0);\n    }\n}\n", 'UTF-8')
}
def database = new File(application, 'cocounit.mv.db')
def forks = ['-DforkCount=8', '-DreuseForks=false']
step(project, 0, 19, 'clean', 'test')
def lengths = []
4.times {
    def output = step(project, 0, 19, *forks, '-Dcocounit.forceall=true', 'clean', 'test')
    ['WARNING: Cocounit', 'Locked by another process', 'Lock file recently modified'].each { text ->
        assert !output.contains(text): output
    }
    lengths << database.length()
}
// Measured: at most 2.06 times with compaction, 3.12 without.
assert lengths.max() < 2.5 * lengths[0]: lengths

def output = step(project, 0, 0, *forks, 'clean', 'test')
['WARNING: Cocounit', 'Locked by another process', 'Lock file recently modified'].each { text ->
    assert !output.contains(text): output
}
assert sizeOverCompacted(database) <= 1.5
