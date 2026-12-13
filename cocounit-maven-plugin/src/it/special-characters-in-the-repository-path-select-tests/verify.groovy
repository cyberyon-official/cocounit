evaluate(new File(itDirectory, 'steps.groovy'))

// This repository holds only Cocounit, its tail the rest.
def shared = new File(localRepositoryPath.toString())
def tail = '-Dmaven.repo.local.tail=' + shared
def useRepository = { String name ->
    localRepositoryPath = new File(basedir, name)
    def cocounit = 'pro/cyberyon/cocounit'
    copyDirectory(new File(shared, cocounit).toPath(), new File(localRepositoryPath, cocounit).toPath())
}
def checkSelection = { String name, String surefireVersion, int tests ->
    def project = sample(name)
    String[] arguments = [tail, '-DsurefireVersion=' + surefireVersion, 'clean', 'test']
    def withoutAgent = !WINDOWS && surefireVersion == '2.22.2' && localRepositoryPath.name.contains("'")
    step(project, 0, tests, arguments)
    step(project, 0, withoutAgent ? tests : 0, arguments)
    project.deleteDir()
}
def versions = ['3.5.2', '2.22.2']

useRepository('a b')
versions.each { checkSelection('junit5-jupiter', it, 5) }
step(sample("it's a&b=c,d"), 0, 4, tail, '-DsurefireVersion=3.5.2', 'clean', 'test')
def project = sample('argline')
def pom = new File(project, 'pom.xml')
pom.setText(pom.getText('UTF-8').replace('<properties>',
        '<properties><cocounit.xargs>dependencies.ignored.paths="a b"</cocounit.xargs>'), 'UTF-8')
versions.each { step(project, 0, 1, tail, '-DsurefireVersion=' + it, '-Dcocounit.forceall=true', 'clean', 'test') }

useRepository("it's")
// With the restore goal, select writes the argLine itself.
versions.each { checkSelection('forceall', it, 2) }

useRepository("it's a")
versions.each { checkSelection('junit5-jupiter', it, 5) }
true
