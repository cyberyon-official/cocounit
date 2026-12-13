evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-failsafe')
def pom = new File(project, 'pom.xml')
// The check always reads a jar built outside target.
pom.setText(pom.getText('UTF-8').replaceFirst('<plugins>', '''<plugins>
        <plugin>
          <groupId>org.apache.maven.plugins</groupId>
          <artifactId>maven-jar-plugin</artifactId>
          <configuration>
            <outputDirectory>dist</outputDirectory>
          </configuration>
        </plugin>

        <plugin>
          <groupId>org.springframework.boot</groupId>
          <artifactId>spring-boot-maven-plugin</artifactId>
          <!-- The last line that runs on Java 8. -->
          <version>2.7.18</version>
          <configuration>
            <mainClass>p.A</mainClass>
            <outputDirectory>dist</outputDirectory>
          </configuration>
          <executions>
            <execution>
              <goals><goal>repackage</goal></goals>
            </execution>
          </executions>
        </plugin>
''').replaceFirst('<artifactId>maven-failsafe-plugin</artifactId>', '''<artifactId>maven-failsafe-plugin</artifactId>
          <configuration>
            <classesDirectory>dist/junit5-failsafe-test-1.0-SNAPSHOT.jar.original</classesDirectory>
          </configuration>'''), 'UTF-8')
def a = new File(project, 'src/main/java/p/A.java')

// No clean: on Windows, repackage cannot rename an open jar.
step(project, 0, 3, 'verify')
assert query(new File(project, 'cocounit.mv.db'), "SELECT name FROM Segment WHERE name LIKE '%.original!'") ==
        ['junit5-failsafe-test-1.0-SNAPSHOT.jar.original!']
a.setText(a.getText('UTF-8').replace('return 1;', 'return 2;'), 'UTF-8')
step(project, 0, null, 'verify')
a.setText(a.getText('UTF-8').replace('return 2;', 'return 3;'), 'UTF-8')
step(project, 0, null, 'verify')
true
