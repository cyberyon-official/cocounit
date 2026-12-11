import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def database = new File(project, 'cocounit.mv.db')
def user = System.getProperty('user.name')
database.setText('old', 'UTF-8')

// exclusive hold: Linux has no sharing modes.
if (WINDOWS) {
    def holder = FileChannel.open(database.toPath(), StandardOpenOption.READ, StandardOpenOption.WRITE,
            com.sun.nio.file.ExtendedOpenOption.NOSHARE_READ, com.sun.nio.file.ExtendedOpenOption.NOSHARE_WRITE,
            com.sun.nio.file.ExtendedOpenOption.NOSHARE_DELETE)
    try {
        def held = step(project, 0, null, 'cocounit:clean')
        assert held.contains('another program may hold it open') && !held.contains('a permission denies'): held
    } finally {
        holder.close()
    }
    assert database.exists()
}

// read denied
if (WINDOWS) {
    assert ['icacls', database.path, '/deny', user + ':(R)'].execute().waitFor() == 0
} else {
    // Root reads an unreadable file: the scenario would prove nothing.
    assert database.setReadable(false) && !database.canRead()
}
try {
    def denied = step(project, 0, null, 'cocounit:clean')
    assert denied.contains('denies the read') && denied.contains('check its permissions'): denied
    assert !denied.contains('another program'): denied
    assert database.exists()
} finally {
    if (WINDOWS) {
        assert ['icacls', database.path, '/remove:d', user].execute().waitFor() == 0
    } else {
        database.setReadable(true)
    }
}

// unlistable directory
if (WINDOWS) {
    assert ['icacls', project.path, '/deny', user + ':(RD)'].execute().waitFor() == 0
} else {
    // Root lists an unreadable directory: the scenario would prove nothing.
    assert project.setReadable(false) && project.list() == null
}
try {
    def unlisted = step(project, 0, null, 'cocounit:clean')
    def warnings = unlisted.readLines().findAll { it.contains('WARNING') && it.contains('cannot list') }
    assert warnings.size() == 1: unlisted
    assert warnings[0].contains(project.path) && warnings[0].contains('check its permissions'): unlisted
} finally {
    if (WINDOWS) {
        assert ['icacls', project.path, '/remove:d', user].execute().waitFor() == 0
    } else {
        project.setReadable(true)
    }
}
true
