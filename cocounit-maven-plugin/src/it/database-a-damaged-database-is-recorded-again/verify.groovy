import org.h2.mvstore.DataUtils
import org.h2.mvstore.MVStore

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def database = new File(project, 'cocounit.mv.db')
// A garbage collection would unlock the file, hiding the bug.
def jvmConfig = new File(project, '.mvn/jvm.config')
assert jvmConfig.parentFile.mkdir()
jvmConfig.setText('-Xms1g -Xmx1g -Xmn768m -XX:MetaspaceSize=256m', 'UTF-8')
step(project, 0, 5, 'clean', 'test')

// A compacted file has one chunk, after two header blocks.
def chunk = 8192
def middle = {
    // H2's failed read of this map leaves the file locked.
    def position = new MVStore.Builder().fileName(database.path).readOnly().open().withCloseable { store ->
        Long.parseLong(store.layoutMap.get('root.' + store.metaMap.get('name._')), 16)
    }
    [chunk + DataUtils.getPageOffset(position), DataUtils.getPageMaxLength(position)]
}
def everyPage = { [chunk, (int) (database.length() - chunk)] }
def testIndexPage = {
    connect(database, '').withCloseable { connection ->
        def statement = connection.createStatement()
        // The sample's two test classes fit the root page.
        statement.execute("INSERT INTO Test(className, methodName) SELECT 'p.Deleted' || X || 'Test', ''" +
                ' FROM SYSTEM_RANGE(1, 200)')
        statement.execute('SHUTDOWN COMPACT')
    }
    def from = connect(database, ';ACCESS_MODE_DATA=r').withCloseable { connection ->
        def session = connection.session
        def index = session.database.mainSchema.findTableOrView(session, 'TEST').indexes
                .find { it.columns*.name == ['CLASSNAME', 'METHODNAME'] }
        // An MVMap is a Map: `.rootPage` would read a key.
        chunk + DataUtils.getPageOffset(index.getMVMap().getRootPage().getChildPagePos(0))
    }
    // getPageMaxLength could also zero another tree's page.
    [from, new RandomAccessFile(database, 'r').withCloseable { it.seek(from); it.readInt() }]
}
[middle, everyPage, testIndexPage].each { damage ->
    def (from, length) = damage()
    assert from + length <= database.length()
    new RandomAccessFile(database, 'rw').withCloseable { file ->
        file.seek(from)
        file.write(new byte[length])
    }

    def damaged = step(project, 0, 5, 'clean', 'test')

    assert damaged.split('WARNING: Cocounit', -1).length == 2: damaged
    assert damaged.contains('WARNING: Cocounit cannot read'): damaged
    // Neither "in use" nor "read only" names the damage.
    assert !damaged.contains('[90020-') && !damaged.contains('[90097-'): damaged
    def next = step(project, 0, 0, 'clean', 'test')
    assert !next.contains('WARNING: Cocounit'): next
}
true
