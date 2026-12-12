evaluate(new File(itDirectory, 'steps.groovy'))

def release = '-DcocounitVersion=2.1.0'
def option = '-Dcocounit.xargs=x.save.hasher.cache=true'
def project = sample('junit5-jupiter')
def cache = new File(project, '.cocounit/hasher-cache.txt')
step(project, 0, 5, release, 'clean', 'test')
step(project, 0, 0, release, option, 'clean', 'test')
def checksums = cache.getText('UTF-8')
assert checksums.contains('p/ATest.class'): checksums
assert cache.delete()

def output = step(project, 0, 0, option, 'clean', 'test')
assert selectionEntries(project) == ['skipped p.ATest', 'skipped p.BTest']
assert !cache.exists()
assert !output.contains('x.save.hasher.cache'): output

cache.setText(checksums, 'UTF-8')
def test = new File(project, 'src/test/java/p/ATest.java')
test.setText(test.getText('UTF-8').replace('class ATest {', 'class ATest { int added;'), 'UTF-8')
output = step(project, 0, 3, option + ',debug=true,debug.mode=FILE', 'clean', 'test')
assert selectionEntries(project) == ['affected p.ATest', 'skipped p.BTest']
assert cache.getText('UTF-8') == checksums
assert !output.contains('x.save.hasher.cache'): output
def log = new File(project, '.cocounit/debug.log').getText('UTF-8')
assert log.contains('hash.algorithm = CRC32'): log
assert !log.contains('x.save.hasher.cache'): log
true
