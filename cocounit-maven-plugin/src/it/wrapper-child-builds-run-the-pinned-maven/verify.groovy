evaluate(new File(itDirectory, 'steps.groovy'))

def root = new File(itDirectory).parentFile.parentFile.parentFile
def wrapper = new Properties()
new File(root, '.mvn/wrapper/maven-wrapper.properties').withInputStream { wrapper.load(it) }
def segments = new URL(wrapper.getProperty('distributionUrl')).path.split('/')
def version = segments[segments.length - 2]
def output = step(basedir, 0, null, '-v')
assert version.startsWith('3.9.'): "pinned $version"
assert output.contains('Apache Maven ' + version): output
true
