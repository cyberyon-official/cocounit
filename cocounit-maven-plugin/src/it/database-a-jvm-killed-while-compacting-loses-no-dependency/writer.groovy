// Killed while a save, or with `hold` the release, compacts the file: exits 42.
import pro.cyberyon.cocounit.data.RegData
import pro.cyberyon.cocounit.data.Storer

def rootDir = new File(args[0])
def holds = args.length > 1
def tempFile = new File(rootDir.parentFile, 'cocounit.mv.db.tempFile')
def haltOnCompaction = {
    Thread.startDaemon {
        while (!tempFile.exists()) {
            Thread.yield()
        }
        Runtime.getRuntime().halt(42)
    }
}
def storer = new Storer(rootDir)
if (holds) {
    storer.hold()
} else {
    haltOnCompaction()
}
for (int save = 0; save < 20; save++) {
    // Each save rewrites p.WriterTest's rows with the other checksum.
    def dependencies = (1..30000).collect { int i -> new RegData('file:/p/Dependency' + i + '.class', '' + save % 2) }
    storer.save('p.WriterTest', '', dependencies as Set)
}
if (holds) {
    // Armed only now: the halt must cut the release's compaction.
    haltOnCompaction()
    Storer.release()
}
