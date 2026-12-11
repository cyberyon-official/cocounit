evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def database = new File(project, 'application/cocounit.mv.db')
def ownFiles = "SELECT name FROM File WHERE name LIKE 'cocounit.%' OR name LIKE 'cocounit-core%'" +
        " UNION ALL SELECT name FROM Segment WHERE name LIKE 'cocounit.%' OR name LIKE 'cocounit-core%'"
def driverArchives = "WITH RECURSIVE Ancestor(parentId, name) AS (SELECT Segment.parentId, Segment.name FROM Test" +
        " JOIN Dependency ON Dependency.testId = Test.id JOIN Checksum ON Checksum.id = Dependency.checksumId" +
        " JOIN File ON File.id = Checksum.fileId JOIN Segment ON Segment.id = File.segmentId" +
        " WHERE Test.className = 'p.DriverTest' UNION ALL SELECT Segment.parentId, Segment.name FROM Ancestor" +
        " JOIN Segment ON Segment.id = Ancestor.parentId) SELECT DISTINCT name FROM Ancestor WHERE name LIKE 'h2-%'"

step(project, 0, 3, '-DforkCount=3', '-DreuseForks=false', 'clean', 'test')
assert query(database, ownFiles) == []
step(project, 0, 0, '-DforkCount=3', '-DreuseForks=false', 'clean', 'test')
// Java 24 has no SecurityManager, so no file tracking.
def tracking = JAVA_MAJOR < 24 ? ['-Dcocounit.tracking=db,jar'] : []
step(project, 0, 3, *tracking, '-Dcocounit.forceall=true', 'clean', 'test')
assert query(database, ownFiles) == []
assert query(database, driverArchives) == ['h2-2.1.214.jar!']
true
