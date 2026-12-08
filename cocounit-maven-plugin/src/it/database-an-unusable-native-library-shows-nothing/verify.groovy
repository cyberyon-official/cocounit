import java.nio.file.Files

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def library = nativeLibrary().toPath()
Files.deleteIfExists(library)
Files.createDirectory(library)
try {
    def output = step(project, 0, 5, ARG_LINE, 'clean', 'test')
    step(project, 0, 0, ARG_LINE, 'clean', 'test')

    assertNoWarning(output)
} finally {
    Files.delete(library)
}
