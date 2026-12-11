"""Guards on the project's own tests (docs/testing.md): JUnit Jupiter, verify scripts ending on true."""
import re
import unittest

from _repo import assert_listed_exactly, counted_sites

# The sample projects (src/test/resources, src/it/samples) keep their own JUnit.
PROJECT_TESTS = ["cocounit-*/src/test/java/**/*.java", "cocounit-*/src/it/*.groovy", "cocounit-*/src/it/*/*.groovy"]
JUNIT4_IMPORT = re.compile(r"^import\s+(static\s+)?(org\.junit\.(?!jupiter\.|platform\.)|junit\.)", re.M)
VERIFY_SCRIPTS = ["cocounit-*/src/it/*/verify.groovy"]


def ends_on_true(text):
    lines = [line.strip() for line in text.splitlines() if line.strip()]
    return bool(lines) and lines[-1] == "true"


class ProjectTests(unittest.TestCase):
    def test_verify_scripts_end_on_true(self):
        found = counted_sites(lambda text: 0 if ends_on_true(text) else 1, VERIFY_SCRIPTS)
        assert_listed_exactly(self, found, [])

    def test_ends_on_true(self):
        for text in ("assert x\ntrue\n", "step(p, 0, 5)\r\ntrue\r\n\r\n", "true"):
            self.assertTrue(ends_on_true(text), repr(text))
        for text in ("true\nstep(p, 0, 5)\n", "x.withCloseable {\n    step(p, 0, 0)\n}\n", "assert x\n", ""):
            self.assertFalse(ends_on_true(text), repr(text))

    def test_project_tests_use_junit_jupiter(self):
        found = counted_sites(lambda text: len(JUNIT4_IMPORT.findall(text)), PROJECT_TESTS)
        assert_listed_exactly(self, found, [])

    def test_junit4_import_pattern(self):
        for line in ("import org.junit.Test;", "import static org.junit.Assert.assertEquals;",
                     "import junit.framework.TestCase;"):
            self.assertTrue(JUNIT4_IMPORT.search(line), line)
        for line in ("import org.junit.jupiter.api.Test;", "import org.junit.platform.launcher.Launcher;"):
            self.assertFalse(JUNIT4_IMPORT.search(line), line)
