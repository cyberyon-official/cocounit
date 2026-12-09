evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def shared = new File(project, 'library/src/main/java/p/Shared.java')
def tests = new File(project, 'application/src/test/java/p')
new File(tests, 'CTest.java').setText(new File(tests, 'ATest.java').getText('UTF-8').replace('ATest', 'CTest'), 'UTF-8')
step(project, 0, 4, 'test')
git(project, 'init', '-q', '-b', 'main')
commit(project, 'application')
git(project, 'config', 'log.showRoot', 'false')
new File(project, 'application/Shared.java').setText(shared.getText('UTF-8'), 'UTF-8')
git(project, 'add', 'application/Shared.java')
3.times {
    shared.setText(shared.getText('UTF-8') + '\n', 'UTF-8')
    commit(project, 'library/src/main/java/p/Shared.java')
}
def database = new File(project, 'application/cocounit.mv.db')
def columns = [Segment: 'id, parentId, name, kind', File: 'id, segmentId, name, kind', Checksum: 'id, fileId, value',
        Test: 'id, className, methodName, failing', Dependency: 'testId, checksumId']
def dump = {
    columns.collect { table, names -> query(database, "SELECT CONCAT_WS('|', $names) FROM $table ORDER BY $names".toString()) }
}
def recorded = dump()
def classes = statistics(project, '-Dcocounit.commit=main~3')
def expected = ['3 p.Shared', '1 p.ATest', '1 p.BTest', '1 p.CTest', '1 p.DriverTest']
assert classes.subList(0, 5) == expected
assert classes.subList(5, 10) == expected
assert classes.contains('p.CTest: p.CTest'): classes
assert dump() == recorded
assert database.parentFile.list().findAll { it.startsWith('cocounit') } == ['cocounit.mv.db']
shared.setText(shared.getText('UTF-8').replace('return 1;', 'return 2;'), 'UTF-8')
step(project, 0, 3, 'test')
true
