// Shared by every verify.groovy: evaluate(new File(itDirectory, 'steps.groovy')).
// No `def` below: the caller's binding receives each closure and constant.
import java.nio.file.Files
import java.util.regex.Pattern

JAVA_24_OR_LATER = !System.getProperty('java.specification.version').startsWith('1.') &&
        Integer.parseInt(System.getProperty('java.specification.version')) >= 24

// Surefire already sets "-ea".
ARG_LINE = '-DargLine=' + (JAVA_24_OR_LATER ? '--enable-native-access=ALL-UNNAMED' : '-ea')

TESTS_RUN_LINE = Pattern.compile('.*Tests run: (\\d+), Failures: \\d+, Errors: \\d+, Skipped: \\d+')

stepCount = 0

sample = { String name ->
    def source = new File(itDirectory, "samples/$name").toPath()
    def target = new File(basedir, name).toPath()
    Files.walk(source).withCloseable { paths ->
        paths.forEach { path -> Files.copy(path, target.resolve(source.relativize(path).toString())) }
    }
    target.toFile()
}

step = { File project, int exitStatus, int tests, String... arguments ->
    stepCount++
    def mvn = System.getProperty('maven.home') + '/bin/mvn' +
            (System.getProperty('os.name').toLowerCase(Locale.ROOT).startsWith('windows') ? '.cmd' : '')
    def command = [mvn, '-B', '-V', '-s', itSettings, '-Dmaven.repo.local=' + localRepositoryPath,
            '-DcocounitVersion=' + cocounitVersion] + arguments.toList()
    def process = new ProcessBuilder(command).directory(project).redirectErrorStream(true).start()
    def lines = process.inputStream.readLines()
    process.waitFor()
    int run = 0
    lines.each { line ->
        def matcher = TESTS_RUN_LINE.matcher(line)
        if (matcher.matches()) {
            run += Integer.parseInt(matcher.group(1))
        }
    }
    if (process.exitValue() != exitStatus || run != tests) {
        throw new AssertionError("Step $stepCount: exit status ${process.exitValue()} (expected $exitStatus), " +
                "$run tests run (expected $tests)\n" + command.join(' ') + '\n' +
                lines.subList(Math.max(0, lines.size() - 150), lines.size()).join('\n'))
    }
    lines.join('\n') + '\n'
}

query = { File database, String sql ->
    def values = []
    new org.sqlite.JDBC().connect('jdbc:sqlite:' + database, new Properties()).withCloseable { connection ->
        connection.createStatement().executeQuery(sql).withCloseable { result ->
            while (result.next()) {
                values << result.getString(1)
            }
        }
    }
    values
}

LIBRARY_RESOURCE = org.sqlite.util.LibraryLoaderUtil.nativeLibResourcePath + '/' +
        org.sqlite.util.LibraryLoaderUtil.nativeLibName

// The copy that Cocounit keeps in the local Maven repository.
nativeLibrary = {
    new File(localRepositoryPath, 'pro/cyberyon/cocounit/cocounit-core/' + org.sqlite.SQLiteJDBCLoader.version +
            LIBRARY_RESOURCE.replace('/', '-'))
}

assertNoWarning = { String output ->
    def testOutput = output.substring(output.indexOf('T E S T S'))
    assert !testOutput.contains('WARN'): testOutput
    assert !testOutput.contains('sqlite'): testOutput
}
