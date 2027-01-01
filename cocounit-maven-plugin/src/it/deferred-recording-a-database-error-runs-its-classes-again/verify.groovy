evaluate(new File(itDirectory, 'steps.groovy'))

def warnings = { String output -> output.split('WARNING: Cocounit', -1).length - 1 }

// A failed save: AFirstTest makes H2 refuse its own.
def refused = sample('deferred-recording')
String[] arguments = ['-DtestSources=src/test/refused', '-Dcocounit.deferredrecording=true', 'clean', 'test']
step(refused, 0, 3, arguments)
def output = step(refused, 0, 3, '-Drefuse=true', '-Dcocounit.forceall=true', *arguments)
assert warnings(output) == 1: output
connect(new File(refused, 'cocounit.mv.db'), '').withCloseable { connection ->
    connection.createStatement().execute('ALTER TABLE Test DROP CONSTRAINT Refused')
}
output = step(refused, 0, 3, arguments)
assert warnings(output) == 0: output
step(refused, 0, 0, arguments)
refused.deleteDir()

// A failed read: a dependency of usesB has no checksum.
def unread = sample('deferred-recording')
def database = new File(unread, 'cocounit.mv.db')
arguments = ['-DtestSources=src/test/methods', '-Dcocounit.methodselection=true',
        '-Dcocounit.deferredrecording=true', 'clean', 'test']
step(unread, 0, 2, arguments)
connect(database, '').withCloseable { connection ->
    assert connection.createStatement().executeUpdate('INSERT INTO Dependency(testId, checksumId)' +
            " SELECT id, -1 FROM Test WHERE methodName LIKE '%#usesB()'") == 1
}
// A save would drop the row without a checksum and add the one of the new A.
def record = { query(database, "SELECT testId || ' ' || checksumId FROM Dependency ORDER BY testId, checksumId") }
def earlier = record()
def a = new File(unread, 'src/main/java/p/A.java')
a.setText(a.getText('UTF-8').replace('return 1;', 'return 3;'), 'UTF-8')
2.times {
    step(unread, 0, 2, arguments)
    assert record() == earlier
    assert query(database, 'SELECT className FROM UnsavedRecord') == ['p.MethodsTest']
}
true
