evaluate(new File(itDirectory, 'steps.groovy'))

// Paths start at a symbolic root: two copies of a project give the same rows.
def rows = { File project ->
    query(new File(project, 'cocounit.mv.db'), "WITH RECURSIVE Path(id, name) AS (" +
            "SELECT id, name FROM Segment WHERE parentId IS NULL UNION ALL" +
            " SELECT Segment.id, Path.name || '/' || Segment.name" +
            " FROM Path JOIN Segment ON Segment.parentId = Path.id)" +
            " SELECT CONCAT_WS(' ', Test.className, Test.methodName, Test.failing, Path.name || '/' || File.name," +
            " Checksum.value) AS saved FROM Test LEFT JOIN Dependency ON Dependency.testId = Test.id" +
            " LEFT JOIN Checksum ON Checksum.id = Dependency.checksumId LEFT JOIN File ON File.id = Checksum.fileId" +
            " LEFT JOIN Path ON Path.id = File.segmentId ORDER BY saved")
}
def testsRun = { String output ->
    output.readLines().collect { TESTS_RUN_LINE.matcher(it) }.findAll { it.matches() }.collect { it.group(1) }
}

// Builds a copy, changes A, builds it again; returns what a user observes.
def observe = { boolean isOn, int exitStatus, List<String> recorded, List<String> options, List<String> again ->
    def project = sample('deferred-recording')
    def arguments = options + ["-Dcocounit.deferredrecording=$isOn".toString(), 'clean', 'test']
    def observed = []
    [[], again].each { more ->
        def output = step(project, exitStatus, null, *(more + arguments))
        assert !output.contains('WARNING: Cocounit'): output
        observed << testsRun(output) << rows(project)
        recorded.each { name ->
            assert observed.last().any { it.startsWith(name + ' ') && it.contains('/target/classes/p/') }: observed
        }
        def a = new File(project, 'src/main/java/p/A.java')
        a.setText(a.getText('UTF-8').replace('return 1;', 'return 3;'), 'UTF-8')
    }
    assert query(new File(project, 'cocounit.mv.db'), 'SELECT className FROM UnsavedRecord') == []
    project.deleteDir()
    observed
}
def check = { int exitStatus, List<String> recorded, List<String> options, List<String> again = [] ->
    def byDefault = observe(false, exitStatus, recorded, options, again)
    def deferred = observe(true, exitStatus, recorded, options, again)
    assert deferred == byDefault
}

// CExitTest calls System.exit once the two others ended.
check(1, ['p.ATest', 'p.BFailingTest'], ['-DtestSources=src/test/exit'],
        ['-Dtest=ATest,BFailingTest,CExitTest'])
// Safe mode, one class at a time in a fixed order: the rows cannot vary.
check(0, ['p.ATest', 'p.BTest'], ['-DtestSources=src/test/plain', '-Djunit.jupiter.execution.parallel.enabled=true',
        '-Djunit.jupiter.testclass.order.default=org.junit.jupiter.api.ClassOrderer$ClassName'])
check(0, ['p.MethodsTest', 'p.MethodsTest p.MethodsTest#usesA()', 'p.MethodsTest p.MethodsTest#usesB()'],
        ['-DtestSources=src/test/methods', '-Dcocounit.methodselection=true'])
true
