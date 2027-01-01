// Shared by every verify.groovy: evaluate(new File(itDirectory, 'steps.groovy')).
// No `def` below: the caller's binding receives each closure and constant.
import java.nio.file.Files
import java.nio.file.Path
import java.util.regex.Pattern

JAVA_MAJOR = Integer.parseInt(System.getProperty('java.specification.version').replaceFirst('^1\\.', ''))

WINDOWS = System.getProperty('os.name').toLowerCase(Locale.ROOT).startsWith('windows')

TESTS_RUN_LINE = Pattern.compile('.*Tests run: (\\d+), Failures: \\d+, Errors: \\d+, Skipped: \\d+')

stepCount = 0

copyDirectory = { Path source, Path target ->
    Files.createDirectories(target.parent)
    Files.walk(source).withCloseable { paths ->
        paths.forEach { path -> Files.copy(path, target.resolve(source.relativize(path).toString())) }
    }
}

sample = { String name ->
    def target = new File(basedir, name)
    copyDirectory(new File(itDirectory, "samples/$name").toPath(), target.toPath())
    target
}

// A null `tests` checks no count.
step = { File project, int exitStatus, Integer tests, String... arguments ->
    stepCount++
    def mvn = System.getProperty('maven.home') + '/bin/mvn' +
            (WINDOWS ? '.cmd' : '')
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
    if (process.exitValue() != exitStatus || (tests != null && run != tests)) {
        def count = tests == null ? '' : ", $run tests run (expected $tests)"
        throw new AssertionError("Step $stepCount: exit status ${process.exitValue()} (expected $exitStatus)$count\n" +
                command.join(' ') + '\n' +
                lines.subList(Math.max(0, lines.size() - 150), lines.size()).join('\n'))
    }
    lines.join('\n') + '\n'
}

// `database` is a cocounit.mv.db file.
connect = { File database, String settings ->
    def url = 'jdbc:h2:file:' + database.path.replaceFirst(/\.mv\.db$/, '') + ';IFEXISTS=TRUE' + settings
    new org.h2.Driver().connect(url, new Properties())
}

query = { File database, String sql ->
    def values = []
    connect(database, ';NON_KEYWORDS=VALUE').withCloseable { connection ->
        connection.createStatement().executeQuery(sql).withCloseable { result ->
            while (result.next()) {
                values << result.getString(1)
            }
        }
    }
    values
}

// The file's length over a copy compacted by H2.
sizeOverCompacted = { File database ->
    def copy = new File(basedir, 'copy.mv.db')
    Files.copy(database.toPath(), copy.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    connect(copy, '').withCloseable { connection ->
        connection.createStatement().execute('SHUTDOWN COMPACT')
    }
    database.length() / copy.length()
}

assertNoWarning = { String output ->
    def testOutput = output.substring(output.indexOf('T E S T S'))
    assert !testOutput.contains('WARN'): testOutput
}

// The selection report's entries, without comments and blank lines.
selectionEntries = { File module ->
    new File(module, 'target/cocounit-selection.txt').readLines('UTF-8')
            .findAll { !it.startsWith('#') && !it.trim().isEmpty() }
}

// Plugin and static-value scenarios.
assertSkipped = { File project, String testClass ->
    def lines = new File(project, 'target/cocounit-selection.txt').readLines('UTF-8')
    assert lines.contains('skipped ' + testClass): lines
}

// Preparation scenarios: each call starts from a fresh copy.
checkRerun = { String tests, int all, String path, String before, String after, int rerun,
        String... moreOptions ->
    def project = sample('junit5-extension')
    String[] arguments = ['-Dtest=' + tests, '-Dsurefire.failIfNoSpecifiedTests=false',
            '-Dsurefire.runOrder=alphabetical'] + moreOptions.toList() + ['clean', 'test']
    def file = new File(project, path)
    step(project, 0, all, arguments)
    step(project, 0, 0, arguments)
    file.setText(file.getText('UTF-8').replace(before, after), 'UTF-8')
    step(project, 0, rerun, arguments)
    step(project, 0, 0, arguments)
    project.deleteDir()
}

checkFieldAdded = { String tests, String changed, int rerun, String... options ->
    def declaration = 'class ' + changed + ' {'
    checkRerun(tests, 2, 'src/test/java/p/' + changed + '.java', declaration, declaration + ' int added;', rerun,
            options)
}

// Static-value scenarios: runs the tests with the changed D.v().
checkOnlyUnrelatedTestIsSkipped = { File project, int tests, String... options ->
    String[] arguments = options.toList() + ['-DmainSources=src/changed/java', 'clean', 'test']
    step(project, 1, tests - 1, arguments)
    assertSkipped(project, 'p.UnrelatedTest')
}

// Shared-state scenarios: tests run from application, so lib.Cache loads from a jar.
installSharedState = {
    def project = sample('shared-state')
    step(project, 0, null, 'install', '-pl', 'library', '-am')
    project
}

editSharedState = { File application, String name, String before, String after ->
    def file = new File(application, 'src/main/java/p/' + name + '.java')
    file.setText(file.getText('UTF-8').replace(before, after), 'UTF-8')
}

// Mockito scenarios: each edit changes the bytecode, Mockito 5 needs Java 11.
checkMocksAndSelection = { String... options ->
    def project = sample('junit5-mockito')
    String[] arguments = ['-DmockitoVersion=' + (JAVA_MAJOR == 8 ? '4.11.0' : '5.23.0')] + options.toList() +
            ['clean', 'test']
    def edit = { String name, String before, String after ->
        def file = new File(project, 'src/main/java/p/' + name + '.java')
        file.setText(file.getText('UTF-8').replace(before, after), 'UTF-8')
    }
    step(project, 0, 8, arguments)
    step(project, 0, 0, arguments)
    // Mocked final class: MockTest.
    edit('Greeter', '"Hello "', '"Hello, "')
    step(project, 0, 1, arguments)
    // Mocked static method: StaticMockTest.
    edit('Clock', 'return 12;', 'return Integer.parseInt("12");')
    step(project, 0, 1, arguments)
    // Spied class: SpyTest.
    edit('Counter', 'return ++count;', 'count++;\n        return count;')
    step(project, 0, 1, arguments)
    // Not mocked: OtherTest.
    edit('Other', 'return 1;', 'return Integer.parseInt("1");')
    step(project, 0, 1, arguments)
    edit('Calculator', 'return x * 2;', 'return x + x;')
    step(project, 0, 2, arguments)
    edit('Base', 'return x + 1;', 'return Integer.sum(x, 1);')
    step(project, 0, 2, arguments)
    edit('Ticker', 'return 7;', 'return Integer.parseInt("7");')
    step(project, 0, 2, arguments)
    step(project, 0, 0, arguments)
}

// Surefire selection scenarios.
checkSelectsAffectedClasses = { String... options ->
    def project = sample('junit5-jupiter')
    String[] arguments = options.toList() + ['clean', 'test']
    def a = new File(project, 'src/main/java/p/A.java')
    def original = a.getText('UTF-8')
    def assertSelection = { String... expected -> assert selectionEntries(project) == expected.toList() }
    step(project, 0, 5, arguments)
    assertSelection()
    step(project, 0, 0, arguments)
    assertSelection('skipped p.ATest', 'skipped p.BTest')
    a.setText(original.replace('return 1;', 'return 2;'), 'UTF-8')
    step(project, 0, 3, arguments)
    assertSelection('affected p.ATest', 'skipped p.BTest')
    step(project, 0, 0, arguments)
    a.setText(original, 'UTF-8')
    step(project, 0, 3, arguments)
}

// Constant scenarios.
CHANGED_SOURCES_ONLY = '-Dmaven.compiler.useIncrementalCompilation=false'

// The compiler compares dates, in seconds on some JDKs: first ages every file.
writeSource = { File project, String path, String text ->
    ['src', 'target'].collect { new File(project, it) }.findAll { it.exists() }.each { directory ->
        directory.eachFileRecurse(groovy.io.FileType.FILES) { file ->
            assert file.setLastModified(file.lastModified() - 10000): file
        }
    }
    def source = new File(project, path)
    source.parentFile.mkdirs()
    source.setText(text, 'UTF-8')
}

// The sorted names in the one constant warning; empty without a warning.
namedConstants = { String output ->
    def lines = output.readLines().findAll { it.contains('mvn clean') && !it.contains('useIncrementalCompilation') }
    assert lines.size() <= 1: lines
    lines.collectMany { line ->
        assert line.startsWith('[WARNING]'): line
        line.findAll(Pattern.compile('\\bp\\.[\\w$]+\\.\\w+'))
    }.sort()
}

// Statistics scenarios.
STATISTICS = 'pro.cyberyon.cocounit:cocounit-maven-plugin:' + cocounitVersion + ':statistics'

git = { File project, String... arguments ->
    def command = ['git', '-c', 'user.name=test', '-c', 'user.email=test@example.com', '-c',
            'commit.gpgsign=false'] + arguments.toList()
    assert new ProcessBuilder(command).directory(project).inheritIO().start().waitFor() == 0: command
}

commit = { File project, String path ->
    git(project, 'add', '-A', path)
    git(project, 'commit', '-q', '-m', 'change')
}

statistics = { File project, String... options ->
    String[] arguments = options.toList() + [STATISTICS]
    step(project, 0, null, arguments).readLines()
            .findAll { it ==~ /\[INFO\] (\d+ [\w.]+|[\w.]+: .*)/ }
            .collect { it.substring('[INFO] '.length()) }
}
