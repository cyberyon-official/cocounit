evaluate(new File(itDirectory, 'steps.groovy'))

// Surefire ignores the excludes of explicit tests: the test JVM checks each class.
def explicitTests = ['-Dtest=ATest,BTest,CTest', '-Dsurefire.failIfNoSpecifiedTests=false']
def usedClasses = [ATest: 'A', BTest: 'B', CTest: 'B']

def check = { List<String> junit, Closure<String> testSource, List<String> setup ->
    def project = sample('deferred-recording')
    usedClasses.each { name, used ->
        writeSource(project, "src/test/explicit/p/${name}.java", testSource(name, used))
    }
    String[] arguments = junit + setup + explicitTests + ['-DtestSources=src/test/explicit', 'clean', 'test']
    def recording = step(project, 0, 3, arguments)
    writeSource(project, 'src/main/java/p/A.java',
            'package p;\n\npublic class A {\n\n    public static int value() {\n        return 3;\n    }\n}\n')
    def selecting = step(project, 0, 1, arguments)
    def report = new File(project, 'target/surefire-reports/p.ATest.txt').getText('UTF-8')
    assert report.contains('Tests run: 1,'): report
    [recording, selecting].each { output -> assert !output.contains('WARNING: Cocounit'): output }
    project.deleteDir()
}

def junit3Source = { name, used ->
    "package p;\n\npublic class $name extends junit.framework.TestCase {\n\n" +
            "    public void testUses$used() {\n        assertTrue(${used}.value() > 0);\n    }\n}\n"
}
def junit4Source = { name, used ->
    "package p;\n\npublic class $name {\n\n    @org.junit.Test\n" +
            "    public void uses$used() {\n        org.junit.Assert.assertTrue(${used}.value() > 0);\n    }\n}\n"
}
def junit5Source = { name, used ->
    "package p;\n\nclass $name {\n\n    @org.junit.jupiter.api.Test\n" +
            "    void uses$used() {\n        org.junit.jupiter.api.Assertions.assertTrue(${used}.value() > 0);\n    }\n}\n"
}

def junit = ['-DjunitGroupId=junit', '-DjunitArtifactId=junit']
[['-DforkCount=1', '-Dcocounit.deferredrecording=false'],
        ['-DforkCount=2', '-DreuseForks=true', '-Dcocounit.deferredrecording=true']].each { setup ->
    check(junit + ['-DjunitVersion=3.8.2', '-DsurefireVersion=2.17', '-DfailIfNoTests=false'], junit3Source, setup)
    check(junit + ['-DjunitVersion=4.13.2'], junit4Source, setup)
    check([], junit5Source, setup)
}
true
