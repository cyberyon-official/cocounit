Tests that reading a static field through a class that does not
declare it (C.field, declared by interface I, implemented by C) makes
the declaring class a dependency of every test that reads it, not only
of the first one, which runs the static initializer of I (upstream
Ekstazi issue #4).  I1 and I2 are two versions of I.
