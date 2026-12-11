import java.util.zip.ZipFile

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def dotCocounit = new File(project, '.cocounit')
dotCocounit.mkdirs()
new File(dotCocounit, 'cocounit.db').bytes = 'SQLite format 3\0'.getBytes('US-ASCII')
def options = ['-Dcocounit.methodselection=true', '-Dcocounit.forcefailing=true',
        '-Dcocounit.xargs=dependencies.format=PREFIX_TXT', 'clean', 'test']

def first = step(project, 0, 5, *options)
def second = step(project, 0, 0, *options)

assert !first.contains('WARNING: Cocounit'): first
assert !second.contains('WARNING: Cocounit'): second
assertNoWarning(first)
assert new File(project, 'cocounit.mv.db').exists()

def core = new File(localRepositoryPath,
        "pro/cyberyon/cocounit/cocounit-core/$cocounitVersion/cocounit-core-${cocounitVersion}.jar")
new ZipFile(core).withCloseable { jar ->
    def entries = jar.entries().toList()
    assert entries.findAll { it.name ==~ /.*\.(so|dll|dylib|jnilib)/ }*.name == []
    def driverClasses = entries.findAll {
        it.name.startsWith('pro/cyberyon/cocounit/h2/') && it.name.endsWith('.class') &&
                !it.name.contains('META-INF/versions/')
    }
    assert driverClasses
    for (entry in driverClasses) {
        new DataInputStream(jar.getInputStream(entry)).withCloseable { input ->
            input.readInt()
            input.readUnsignedShort()
            assert input.readUnsignedShort() <= 52: entry.name
        }
    }
}
true
