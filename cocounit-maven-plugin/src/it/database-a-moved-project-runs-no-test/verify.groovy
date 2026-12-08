import java.nio.file.Files

evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
def deeper = new File(basedir, 'deeper/database')
step(project, 0, 3, 'clean', 'test')

deeper.parentFile.mkdirs()
Files.move(project.toPath(), deeper.toPath())
step(deeper, 0, 0, 'clean', 'test')

assert query(new File(deeper, 'application/.cocounit/cocounit.db'),
        "SELECT name FROM Segment WHERE kind = 'ROOT' AND name IN ('file:', 'jar:file:')") == []
