Tests that calling a static method through a class that does not
declare it (C.m(), declared by S, with C extends B extends S) makes C
and B dependencies of the test: a static method m added to C or to B
hides S.m and changes what the call runs.  A test calling S.m()
directly does not depend on C or B.  B1/B2 and C1/C2 are two versions
of B and C, the second one declaring m.
