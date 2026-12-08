evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def database = new File(project, '.cocounit/cocounit.db')
step(project, 0, 5, 'clean', 'test')

new RandomAccessFile(database, 'rw').withCloseable { file ->
    byte[] garbage = new byte[8192]
    Arrays.fill(garbage, (byte) 0x5A)
    file.seek(Math.max(0L, file.length().intdiv(2) - 4096))
    file.write(garbage)
}
step(project, 0, 5, 'clean', 'test')

new RandomAccessFile(database, 'rw').withCloseable { file -> file.setLength(file.length().intdiv(2)) }
step(project, 0, 5, 'clean', 'test')

new RandomAccessFile(database, 'rw').withCloseable { file -> file.setLength(0) }
step(project, 0, 5, 'clean', 'test')

def locked = null
new org.sqlite.JDBC().connect('jdbc:sqlite:' + database, new Properties()).withCloseable { connection ->
    connection.createStatement().withCloseable { statement ->
        statement.execute('BEGIN EXCLUSIVE')
        locked = step(project, 0, 5, '-Dcocounit.forcefailing=true', 'clean', 'test')
    }
}
assert locked.contains('WARNING: Cocounit'): locked
def beforeTests = locked.substring(0, locked.indexOf('T E S T S'))
assert beforeTests.split('WARNING: Cocounit', -1).length == 2: beforeTests

def unsupported = step(project, 0, 5, '-Dorg.sqlite.osinfo.architecture=none', 'clean', 'test')
assert unsupported.contains('WARNING: Cocounit'): unsupported
