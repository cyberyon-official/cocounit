evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def shared = new File(project, 'library/src/main/java/p/Shared.java')
def old = new File(project, 'library/src/main/java/p/Old.java')
def tests = new File(project, 'application/src/test/java/p')
def cTest = new File(tests, 'CTest.java')
def readme = new File(project, 'README.txt')
shared.setText(shared.getText('UTF-8').replace('return 1;', 'return Helper.one();') +
        '\n@Deprecated class Helper {\n    static int one() {\n        return 1;\n    }\n}\n', 'UTF-8')
old.setText('package p;\n\npublic class Old {\n    public static int value() {\n        return 1;\n    }\n}\n', 'UTF-8')
cTest.setText(new File(tests, 'ATest.java').getText('UTF-8').replace('ATest', 'CTest')
        .replace('Shared.value()', 'Old.value()'), 'UTF-8')
step(project, 0, null, 'package')
git(project, 'init', '-q', '-b', 'main')
commit(project, 'application/src/test/java/p/CTest.java')
git(project, 'add', '-A', 'library/src/main/java/p/Shared.java', 'library/src/main/java/p/Old.java')
git(project, 'commit', '-q', '-m', 'change')
git(project, 'symbolic-ref', 'refs/remotes/origin/HEAD', 'refs/heads/main')
readme.setText(readme.getText('UTF-8') + 'class itself selects\n', 'UTF-8')
commit(project, 'README.txt')
git(project, 'checkout', '-q', '-b', 'feature')
assert old.delete()
assert cTest.delete()
git(project, 'add', '-A', 'library/src/main/java/p/Old.java', 'application/src/test/java/p/CTest.java')
git(project, 'commit', '-q', '-m', 'change')
def commitClasses = statistics(project, '-Dcocounit.commit=main~1')
assert commitClasses.contains('p.Helper: p.ATest, p.BTest'): commitClasses
assert commitClasses.contains('p.Shared: p.ATest, p.BTest'): commitClasses
assert commitClasses.contains('p.Old: none'): commitClasses
def textClasses = statistics(project, '-Dcocounit.commit=main')
assert textClasses.every { !it.contains(': ') }: textClasses
def branchClasses = statistics(project, '-Dcocounit.branch=feature')
assert branchClasses.findAll { it.contains(': ') } == ['p.CTest: none', 'p.Old: none']
assert branchClasses.every { !it.contains('itself') }: branchClasses
// Only the first list, read from the database, has p.Old.
assert textClasses.count { it.endsWith(' p.Old') } == 1: textClasses
true
