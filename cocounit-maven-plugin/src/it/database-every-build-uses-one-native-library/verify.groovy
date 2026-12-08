import java.nio.file.Files

import org.sqlite.SQLiteJDBCLoader

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def library = nativeLibrary()
def directory = library.parentFile
byte[] packaged = SQLiteJDBCLoader.class.getResource(LIBRARY_RESOURCE).bytes
def older = new File(directory, '3.0.0' + LIBRARY_RESOURCE.replace('/', '-'))
Files.deleteIfExists(library.toPath())
try {
    older.setText('older', 'UTF-8')

    def output = step(project, 0, 3, '-DforkCount=3', '-DreuseForks=false', ARG_LINE, 'clean', 'test')
    def lastModified = library.lastModified()
    step(project, 0, 0, '-DforkCount=3', '-DreuseForks=false', ARG_LINE, 'clean', 'test')

    assertNoWarning(output)
    assert Arrays.equals(packaged, library.bytes): "$library is not the packaged library"
    assert library.lastModified() == lastModified
    assert directory.list().findAll { it.startsWith(SQLiteJDBCLoader.getVersion()) } == [library.name]
    assert older.getText('UTF-8') == 'older'
    assert new File(project, 'application/.cocounit').list().toList() == ['cocounit.db']
} finally {
    Files.deleteIfExists(older.toPath())
}
