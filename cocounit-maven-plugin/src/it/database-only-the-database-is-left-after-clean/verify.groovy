evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-failing')
def dotCocounit = new File(project, '.cocounit')
def database = new File(project, 'cocounit.mv.db')
dotCocounit.mkdirs()
new File(dotCocounit, 'p.OldTest.clz').setText('old', 'UTF-8')
database.setText('old', 'UTF-8')

step(project, 0, 0, 'cocounit:clean', 'clean')
assert !dotCocounit.exists()
assert !database.exists()
def before = project.list() as Set
step(project, 1, 4, '-Dcocounit.forcefailing=true', 'clean', 'test')
assert sizeOverCompacted(database) <= 1.5

assert (project.list() as Set) - before == ['cocounit.mv.db', 'target'] as Set

// A user's own cocounit.* file stays a dependency; tracking needs Java < 24.
if (JAVA_MAJOR < 24) {
    new File(project, 'cocounit.json').setText('{}', 'UTF-8')
    new File(project, 'src/test/java/p/JsonTest.java').setText('package p;\nclass JsonTest {\n'
            + '    @org.junit.jupiter.api.Test\n    void read() throws Exception {\n'
            + '        java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("cocounit.json").toAbsolutePath());\n    }\n}\n', 'UTF-8')
    step(project, 1, null, '-Dcocounit.tracking=json', '-Dcocounit.forceall=true', 'clean', 'test')
    assert query(database, "SELECT name FROM File WHERE name = 'cocounit.json'") == ['cocounit.json']
}
true
