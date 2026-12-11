import pro.cyberyon.cocounit.data.RegData
import pro.cyberyon.cocounit.data.Storer

def rootDir = new File(args[0])
def holds = args.length > 1
def storer = new Storer(rootDir)
if (holds) {
    storer.hold()
}
for (int save = 0; save < 20; save++) {
    // Each save rewrites p.WriterTest's rows with the other checksum.
    def dependencies = (1..30000).collect { int i -> new RegData('file:/p/Dependency' + i + '.class', '' + save % 2) }
    storer.save('p.WriterTest', '', dependencies as Set)
}
if (holds) {
    Storer.release()
}
