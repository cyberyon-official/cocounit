evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def database = new File(project, 'cocounit.mv.db')
def lock = new File(project, 'cocounit.lock.db')
def cocounitFiles = { project.list().findAll { it.startsWith('cocounit.') }.sort() }

def withoutDatabase = step(project, 0, null, 'clean', 'cocounit:clean')
assert !withoutDatabase.contains('Cocounit cannot') && !withoutDatabase.contains('WARNING: Cocounit'): withoutDatabase
assert cocounitFiles() == []

// A killed build's lock goes; a user's file stays.
step(project, 0, 5, 'clean', 'test')
lock.setText('', 'UTF-8')
new File(project, 'cocounit.json').setText('{}', 'UTF-8')
step(project, 0, null, 'cocounit:clean')
assert cocounitFiles() == ['cocounit.json']

// This AUTO_SERVER connection holds it as a build does.
step(project, 0, 5, 'clean', 'test')
def url = 'jdbc:h2:file:' + new File(project, 'cocounit').path + ';AUTO_SERVER=TRUE;NON_KEYWORDS=VALUE'
new org.h2.Driver().connect(url, new Properties()).withCloseable { holder ->
    def cleaned = step(project, 0, null, 'cocounit:clean')
    assert cleaned.contains('another program may hold it open'): cleaned
    assert database.exists() && lock.exists()
    holder.createStatement().executeQuery('SELECT COUNT(*) FROM Test').withCloseable { result ->
        assert result.next() && result.getInt(1) > 0
    }
    step(project, 0, 0, 'clean', 'test')
}

// Clean keeps a directory at the database path: nothing holds it.
step(project, 0, null, 'cocounit:clean')
def inside = new File(database, 'kept.txt')
assert database.mkdir() && inside.createNewFile()
def directory = step(project, 0, null, 'cocounit:clean')
assert directory.contains('no build holds it') && directory.contains('directory is at the database path'): directory
assert directory.contains('remove it by hand') && !directory.contains('check its permissions'): directory
assert !directory.contains('another program'): directory
assert inside.exists()
true
