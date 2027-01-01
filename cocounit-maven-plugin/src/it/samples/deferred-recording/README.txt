Test deferred recording (deferredrecording): a test class holds the save of
its own record back with a lock on its row of the held database, and a later
class checks what is saved, then releases the lock. -DtestSources selects the
test classes of a scenario: junit3, junit4 and junit5 (the next class does not
wait), killed, refused (a database error), rewritten, exit, methods and plain.
