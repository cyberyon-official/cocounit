evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def database = new File(project, 'application/.cocounit/cocounit.db')
def ownFiles = "SELECT name FROM File WHERE name = 'cocounit.db' OR name LIKE 'cocounit-core%'" +
        " UNION ALL SELECT name FROM Segment WHERE name = 'cocounit.db' OR name LIKE 'cocounit-core%'"

step(project, 0, 3, '-DforkCount=3', '-DreuseForks=false', 'clean', 'test')
assert query(database, ownFiles) == []
step(project, 0, 0, '-DforkCount=3', '-DreuseForks=false', 'clean', 'test')
if (!JAVA_24_OR_LATER) {
    step(project, 0, 3, '-Dcocounit.tracking=db,jar', '-Dcocounit.forceall=true', 'clean', 'test')
    assert query(database, ownFiles) == []
}
