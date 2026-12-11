evaluate(new File(itDirectory, 'steps.groovy'))

def fingerprint = { File file ->
    [java.security.MessageDigest.getInstance('SHA-256').digest(file.bytes).encodeHex().toString(), file.length()]
}

// Dynamic select: the saving build ends compact, then nothing rewrites it.
def project = sample('database')
def tests = new File(project, 'application/src/test/java/p')
// A chunk per open and test class would pass 1.5x.
50.times { i ->
    new File(tests, "Many${i}Test.java").setText("package p;\n\nclass Many${i}Test {\n\n" +
            "    @org.junit.jupiter.api.Test\n    void positive() {\n" +
            "        org.junit.jupiter.api.Assertions.assertTrue(Shared.value() > 0);\n    }\n}\n", 'UTF-8')
}
def database = new File(project, 'application/cocounit.mv.db')
step(project, 0, 53, 'clean', 'test')
def saved = fingerprint(database)
3.times {
    step(project, 0, 0, 'clean', 'test')
    assert fingerprint(database) == saved
}

def ratio = sizeOverCompacted(database)
assert ratio <= 1.5
2.times {
    step(project, 0, 0, 'test')
    assert fingerprint(database) == saved
}
assert !new File(project, 'application/cocounit.mv.db.held').exists()

// Static select: select and restore goals.
def forceall = sample('forceall')
def forceallDatabase = new File(forceall, 'cocounit.mv.db')
step(forceall, 0, 2, 'clean', 'test')
def forceallSaved = fingerprint(forceallDatabase)
2.times {
    step(forceall, 0, 0, 'clean', 'test')
    assert fingerprint(forceallDatabase) == forceallSaved
}

// MAX_COMPACT_TIME=0: a close would compact the dead chunks away.
def makeDead = {
    def url = 'jdbc:h2:file:' + database.path.replaceFirst(/\.mv\.db$/, '') +
            ';IFEXISTS=TRUE;MAX_COMPACT_TIME=0;NON_KEYWORDS=VALUE'
    new org.h2.Driver().connect(url, new Properties()).withCloseable { connection ->
        def statement = connection.createStatement()
        int fillRate = 100
        for (int id = 1; fillRate >= 98 && id <= 1000; id++) {
            // Twice: the row ends as it was.
            2.times { statement.execute("UPDATE Test SET failing = 1 - failing WHERE id = $id".toString()) }
            statement.execute('CHECKPOINT')
            statement.executeQuery("SELECT SETTING_VALUE FROM INFORMATION_SCHEMA.SETTINGS" +
                    " WHERE SETTING_NAME = 'info.CHUNKS_FILL_RATE'").withCloseable { result ->
                result.next()
                fillRate = result.getInt(1)
            }
        }
        assert fillRate < 98
    }
}

// A dead file: compacted once, then left alone.
makeDead()
def dead = fingerprint(database)
step(project, 0, 0, 'test')
assert fingerprint(database) != dead
assert sizeOverCompacted(database) <= 1.5
def compacted = fingerprint(database)
step(project, 0, 0, 'test')
assert fingerprint(database) == compacted

// A saving build on a dead file ends compact.
makeDead()
def aTest = new File(tests, 'ATest.java')
aTest.setText(aTest.getText('UTF-8').replace('Shared.value() > 0', 'Shared.value() >= 1'), 'UTF-8')
step(project, 0, 1, 'test')
assert sizeOverCompacted(database) <= 1.5
// The release kept the save: nothing runs again.
step(project, 0, 0, 'test')
true
