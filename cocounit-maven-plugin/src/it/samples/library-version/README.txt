Tests the selection when the module "application" takes its classes
from another version of the module "library", or no longer finds them.

-DlibraryVersion and -DlibraryArtifact name the library in both
modules. -Dgreeting selects its sources: hello, or goodbye, where
Greeter changed, Same did not and Extra is gone.
-DwithoutLibrary removes the dependency from "application".

-Dtests selects the tests:
- jupiter: ServiceTest and ServiceIT use Greeter, SameTest uses Same;
- junit4: ServiceTest (JUnit 4) and ServiceThreeTest (JUnit 3) use
  Greeter;
- reflection: ExtraTest only loads Extra, by name; LoaderTest reads
  Greeter from the jar named by -DloadedJar, with its own class loader.
OtherTest never uses the library.
