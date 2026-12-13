evaluate(new File(itDirectory, 'steps.groovy'))

// URL encoders write "=" differently: the database holds %3D.
def project = new File(basedir, 'a=b')
copyDirectory(new File(itDirectory, 'samples/junit5-failsafe').toPath(), project.toPath())
def a = new File(project, 'src/main/java/p/A.java')
def b = new File(project, 'src/main/java/p/B.java')
def writeB = { int value ->
    b.setText("package p;\n\npublic class B {\n    public static int v() {\n        return $value;\n    }\n}\n", 'UTF-8')
}
writeB(1)
// By reflection, so BIT still compiles without B.
new File(project, 'src/test/java/p/BIT.java').setText('''package p;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BIT {

    @Test
    void v() throws Exception {
        assertEquals(1, Class.forName("p.B").getMethod("v").invoke(null));
    }
}
''', 'UTF-8')

// No clean: each build starts with the previous build's jar.
step(project, 0, 4, 'verify')
step(project, 0, 0, 'verify')
assertSkipped(project, 'p.BIT')
a.setText(a.getText('UTF-8').replace('return 1;', 'return 2;'), 'UTF-8')
step(project, 0, 3, 'verify')
assertSkipped(project, 'p.BIT')
writeB(2)
step(project, 1, 1, 'verify')

writeB(3)
step(project, 0, 0, 'test')
step(project, 1, 1, 'verify')

writeB(1)
step(project, 0, 1, '-Pspring-boot', 'verify')
writeB(2)
step(project, 1, 1, '-Pspring-boot', 'verify')
assert b.delete()
step(project, 1, 1, '-Pspring-boot', 'verify')
true
