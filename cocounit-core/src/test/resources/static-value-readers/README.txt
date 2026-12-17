Tests that a static value computed earlier links each test class that
reads it, even two in a row: ComputeTest initializes Holder.V from
D.v(), then FirstReaderTest and SecondReaderTest only read Holder.V,
so they reach D only through Holder's static value.  A change to D
reruns all three.  D1 and D2 are two versions of D; each also declares
Holder.
